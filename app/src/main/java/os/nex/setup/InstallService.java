package os.nex.setup;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ставит выбранные приложения в фоне, даже если экран настройки уже закрыт. */
public class InstallService extends Service {

    static final String ACTION_STATUS = "os.nex.setup.STATUS";
    static final String ACTION_RESULT = "os.nex.setup.INSTALL_RESULT";
    static final String EXTRA_IDS = "ids";

    private static final String CH_PROGRESS = "nex_progress";
    private static final String CH_TODO = "nex_todo";
    private static final int NOTIF_PROGRESS = 1;

    static volatile boolean running = false;

    private volatile CountDownLatch resultLatch;
    private volatile int lastStatus = -999;

    private final BroadcastReceiver resultReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = (Intent) intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(confirm);
                    } catch (Exception ignored) {
                        // не смогли показать подтверждение
                    }
                }
                return;
            }
            lastStatus = status;
            CountDownLatch l = resultLatch;
            if (l != null) l.countDown();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(ACTION_RESULT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(resultReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(resultReceiver, filter);
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CH_PROGRESS, "Установка приложений",
                NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CH_TODO, "Нужно установить вручную",
                NotificationManager.IMPORTANCE_DEFAULT));
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(resultReceiver);
        } catch (Exception ignored) {
            // уже снят
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = progressNotification("Устанавливаю приложения…");
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_PROGRESS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_PROGRESS, n);
        }
        if (running || intent == null) {
            return START_NOT_STICKY;
        }
        running = true;
        final String[] ids = intent.getStringArrayExtra(EXTRA_IDS);
        new Thread(() -> work(ids == null ? new String[0] : ids)).start();
        return START_NOT_STICKY;
    }

    // ---------- Работа ----------

    private void work(String[] ids) {
        List<Apps.Item> toAurora = new ArrayList<>();
        int idx = 0;
        for (String id : ids) {
            Apps.Item a = Apps.byId(id);
            if (a == null) continue;
            idx++;
            updateProgress("Устанавливаю " + a.name + " (" + idx + "/" + ids.length + ")");
            try {
                String url = a.direct;
                if (url == null && a.fdroid != null) {
                    status(a.id, "Ищу в F-Droid…", "muted");
                    url = resolveFdroid(a.fdroid);
                }
                if (url == null) {
                    if (a.play != null) toAurora.add(a);
                    status(a.id, "Через Aurora Store", "muted");
                    continue;
                }
                status(a.id, "Скачиваю…", "muted");
                File apk = download(url, a.id + ".apk");
                status(a.id, "Устанавливаю…", "muted");
                boolean ok = installApk(apk);
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
                if (ok) {
                    status(a.id, "Готово", "ok");
                } else {
                    status(a.id, "Не удалось", "err");
                    if (a.play != null) toAurora.add(a);
                }
            } catch (Exception e) {
                status(a.id, "Ошибка", "err");
                if (a.play != null) toAurora.add(a);
            }
        }

        notifyAurora(toAurora);

        String[] auroraIds = new String[toAurora.size()];
        for (int i = 0; i < auroraIds.length; i++) auroraIds[i] = toAurora.get(i).id;
        Intent done = new Intent(ACTION_STATUS).setPackage(getPackageName());
        done.putExtra("finished", true);
        done.putExtra("aurora", auroraIds);
        sendBroadcast(done);

        running = false;
        stopForeground(Service.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void status(String id, String text, String kind) {
        Intent i = new Intent(ACTION_STATUS).setPackage(getPackageName());
        i.putExtra("id", id);
        i.putExtra("text", text);
        i.putExtra("kind", kind);
        sendBroadcast(i);
    }

    // ---------- Уведомления ----------

    private Notification progressNotification(String text) {
        return new Notification.Builder(this, CH_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Nex OS")
                .setContentText(text)
                .setOngoing(true)
                .build();
    }

    private void updateProgress(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIF_PROGRESS, progressNotification(text));
    }

    /** Приложения без прямого APK: по одному уведомлению, тап открывает страницу в Aurora Store. */
    private void notifyAurora(List<Apps.Item> list) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        int n = 100;
        for (Apps.Item a : list) {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + a.play));
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(this, n, view,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification note = new Notification.Builder(this, CH_TODO)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(a.name)
                    .setContentText("Нажми, откроется Aurora Store. Там нажми «Установить»")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(n, note);
            n++;
        }
    }

    // ---------- Сеть и установка ----------

    private String httpGet(String urlStr) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    /** Ищет ссылку на актуальный APK на странице пакета f-droid.org. */
    private String resolveFdroid(String pkg) {
        try {
            String html = httpGet("https://f-droid.org/en/packages/" + pkg + "/");
            Matcher m = Pattern.compile("/repo/" + Pattern.quote(pkg)
                    + "_[0-9]+[A-Za-z0-9_.-]*?\\.apk").matcher(html);
            if (m.find()) return "https://f-droid.org" + m.group();
        } catch (Exception ignored) {
            // нет сети или нет страницы
        }
        return null;
    }

    private File download(String urlStr, String name) throws Exception {
        File out = new File(getCacheDir(), name);
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        } finally {
            c.disconnect();
        }
        return out;
    }

    private boolean installApk(File apk) throws Exception {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int id = pi.createSession(params);
        resultLatch = new CountDownLatch(1);
        lastStatus = -999;
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = s.openWrite("app.apk", 0, apk.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent intent = new Intent(ACTION_RESULT).setPackage(getPackageName());
            PendingIntent pending = PendingIntent.getBroadcast(this, id, intent,
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            s.commit(pending.getIntentSender());
        }
        resultLatch.await(240, TimeUnit.SECONDS);
        return lastStatus == PackageInstaller.STATUS_SUCCESS;
    }
}
