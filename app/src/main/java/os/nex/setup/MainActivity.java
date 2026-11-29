package os.nex.setup;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final int BG1 = Color.parseColor("#05060F");
    private static final int BG2 = Color.parseColor("#160A3D");
    private static final int BLUE = Color.parseColor("#3D7BFF");
    private static final int PURPLE = Color.parseColor("#8B5CF6");
    private static final int MUTED = Color.parseColor("#A7B0C8");
    private static final int CARD = Color.parseColor("#22FFFFFF");
    private static final int GREEN = Color.parseColor("#3DDC84");

    private static final String ACTION_RESULT = "os.nex.setup.INSTALL_RESULT";

    /** Одно приложение в списке. */
    private static class AppItem {
        final String id;
        final String name;
        final String note;
        final String direct;   // прямая ссылка на APK или null
        final String fdroid;   // пакет на f-droid.org или null
        final String play;     // пакет для Aurora Store (запасной путь) или null
        final boolean devOnly;
        final boolean defaultOn;

        AppItem(String id, String name, String note, String direct, String fdroid,
                String play, boolean devOnly, boolean defaultOn) {
            this.id = id;
            this.name = name;
            this.note = note;
            this.direct = direct;
            this.fdroid = fdroid;
            this.play = play;
            this.devOnly = devOnly;
            this.defaultOn = defaultOn;
        }
    }

    private final List<AppItem> catalog = new ArrayList<>();
    private final Map<String, Boolean> checked = new LinkedHashMap<>();
    private final Map<String, TextView> statusViews = new HashMap<>();

    private int step = 0;
    private boolean dev = false;
    private volatile boolean installing = false;

    private LinearLayout content;

    // результат установки пакета
    private volatile CountDownLatch resultLatch;
    private volatile int lastStatus = -999;

    private final BroadcastReceiver installReceiver = new BroadcastReceiver() {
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
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildCatalog();
        resetChecked();
        applyWallpaperOnce();

        IntentFilter filter = new IntentFilter(ACTION_RESULT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(installReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(installReceiver, filter);
        }

        getWindow().setStatusBarColor(BG1);
        getWindow().setNavigationBarColor(BG2);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG1, BG2}));
        scroll.setFillViewport(true);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(40), dp(22), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);
        render();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(installReceiver);
        } catch (Exception ignored) {
            // уже снят
        }
        super.onDestroy();
    }

    private void buildCatalog() {
        // Для всех профилей. F-Droid и Aurora Store уже стоят в системе.
        catalog.add(new AppItem("happ", "Incy Happ", "Через Aurora Store",
                null, null, "com.happproxy", false, true));
        catalog.add(new AppItem("telegram", "Telegram", "Официальный APK",
                "https://telegram.org/dl/android/apk", null, "org.telegram.messenger", false, true));
        catalog.add(new AppItem("tiktok", "TikTok", "Через Aurora Store",
                null, null, "com.zhiliaoapp.musically", false, true));
        catalog.add(new AppItem("claude", "Claude", "Через Aurora Store",
                null, null, "com.anthropic.claude", false, true));
        catalog.add(new AppItem("chatgpt", "ChatGPT", "Через Aurora Store",
                null, null, "com.openai.chatgpt", false, true));
        // Только программист
        catalog.add(new AppItem("termux", "Termux", "Терминал, из F-Droid",
                null, "com.termux", "com.termux", true, true));
        catalog.add(new AppItem("acode", "Acode", "Редактор кода",
                null, "com.foxdebug.acode", "com.foxdebug.acode", true, true));
        catalog.add(new AppItem("shizuku", "Shizuku", "ADB-права для приложений",
                null, "moe.shizuku.privileged.api", "moe.shizuku.privileged.api", true, true));
    }

    private void resetChecked() {
        checked.clear();
        for (AppItem a : catalog) {
            if (a.devOnly && !dev) continue;
            checked.put(a.id, a.defaultOn);
        }
    }

    // ---------- Экраны ----------

    private void render() {
        content.removeAllViews();
        statusViews.clear();
        switch (step) {
            case 0: renderWelcome(); break;
            case 1: renderProfile(); break;
            case 2: renderApps(); break;
            default: renderInstall(); break;
        }
        content.setAlpha(0f);
        content.animate().alpha(1f).setDuration(280).start();
    }

    private void renderWelcome() {
        content.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.nex_logo);
        logo.setAdjustViewBounds(true);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        content.addView(logo, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(title("Добро пожаловать"));
        content.addView(body("Настроим Nex OS под тебя за минуту."));
        content.addView(spacer(28));
        content.addView(primaryButton("Начать", v -> { step = 1; render(); }));
    }

    private void renderProfile() {
        content.setGravity(Gravity.TOP);
        content.addView(title("Кто ты?"));
        content.addView(body("От выбора зависит набор приложений и настроек."));
        content.addView(spacer(22));
        content.addView(primaryButton("Обычный пользователь", v -> {
            dev = false;
            resetChecked();
            step = 2;
            render();
        }));
        content.addView(primaryButton("Программист", v -> {
            dev = true;
            resetChecked();
            step = 2;
            render();
        }));
        content.addView(secondaryButton("Пропустить (как обычный пользователь)", v -> {
            dev = false;
            resetChecked();
            startInstall();
        }));
    }

    private void renderApps() {
        content.setGravity(Gravity.TOP);
        content.addView(title("Приложения"));
        content.addView(body("Отметь, что поставить. F-Droid, Aurora Store и браузер уже в системе."));
        content.addView(spacer(16));

        for (final AppItem a : catalog) {
            if (a.devOnly && !dev) continue;

            LinearLayout card = new LinearLayout(this);
            card.setBackground(rounded(CARD, 16));
            card.setPadding(dp(10), dp(4), dp(10), dp(4));

            CheckBox cb = new CheckBox(this);
            cb.setText(a.name + "\n" + a.note);
            cb.setTextColor(Color.WHITE);
            cb.setTextSize(16);
            cb.setPadding(dp(8), dp(10), dp(8), dp(10));
            cb.setButtonTintList(ColorStateList.valueOf(BLUE));
            cb.setChecked(Boolean.TRUE.equals(checked.get(a.id)));
            cb.setOnCheckedChangeListener((button, isChecked) -> checked.put(a.id, isChecked));
            card.addView(cb);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            content.addView(card, lp);
        }

        content.addView(spacer(14));
        content.addView(primaryButton("Установить выбранное", v -> startInstall()));
    }

    private void startInstall() {
        step = 3;
        render();
        installing = true;
        new Thread(this::runInstall).start();
    }

    private void renderInstall() {
        content.setGravity(Gravity.TOP);
        content.addView(title("Установка"));
        content.addView(body("Ставлю выбранные приложения. Если появится запрос системы, подтверди."));
        content.addView(spacer(16));

        boolean any = false;
        for (AppItem a : catalog) {
            if (a.devOnly && !dev) continue;
            if (!Boolean.TRUE.equals(checked.get(a.id))) continue;
            any = true;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(rounded(CARD, 16));
            card.setPadding(dp(16), dp(14), dp(16), dp(14));

            TextView name = new TextView(this);
            name.setText(a.name);
            name.setTextColor(Color.WHITE);
            name.setTextSize(17);
            card.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView st = new TextView(this);
            st.setText("В очереди");
            st.setTextColor(MUTED);
            st.setTextSize(14);
            card.addView(st);
            statusViews.put(a.id, st);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            content.addView(card, lp);
        }
        if (!any) {
            content.addView(body("Ничего не выбрано, всё готово."));
        }
    }

    // ---------- Установка ----------

    private void runInstall() {
        final List<AppItem> viaAurora = new ArrayList<>();

        for (AppItem a : new ArrayList<>(catalog)) {
            if (a.devOnly && !dev) continue;
            if (!Boolean.TRUE.equals(checked.get(a.id))) continue;

            try {
                String url = a.direct;
                if (url == null && a.fdroid != null) {
                    setStatus(a.id, "Ищу в F-Droid…", MUTED);
                    url = resolveFdroid(a.fdroid);
                }
                if (url == null) {
                    if (a.play != null) viaAurora.add(a);
                    setStatus(a.id, "Через Aurora Store", MUTED);
                    continue;
                }
                setStatus(a.id, "Скачиваю…", MUTED);
                File apk = download(url, a.id + ".apk");
                setStatus(a.id, "Устанавливаю…", MUTED);
                boolean ok = installApk(apk);
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
                if (ok) {
                    setStatus(a.id, "Готово", GREEN);
                } else {
                    setStatus(a.id, "Не удалось", Color.parseColor("#FF6B6B"));
                    if (a.play != null) viaAurora.add(a);
                }
            } catch (Exception e) {
                setStatus(a.id, "Ошибка", Color.parseColor("#FF6B6B"));
                if (a.play != null) viaAurora.add(a);
            }
        }

        installing = false;
        runOnUiThread(() -> showInstallFinished(viaAurora));
    }

    private void showInstallFinished(List<AppItem> viaAurora) {
        if (!viaAurora.isEmpty()) {
            content.addView(spacer(8));
            content.addView(body("Эти приложения ставятся через Aurora Store, нажми Установить на каждом:"));
            content.addView(spacer(8));
            for (final AppItem a : viaAurora) {
                content.addView(secondaryButton(a.name + " в Aurora Store",
                        v -> openMarket(a.play)));
            }
        }
        if (dev) {
            content.addView(spacer(12));
            content.addView(body("Режим разработчика:"));
            content.addView(secondaryButton("О телефоне (7 тапов по номеру сборки)",
                    v -> openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS)));
            content.addView(secondaryButton("Параметры разработчика",
                    v -> openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        }
        content.addView(spacer(18));
        content.addView(primaryButton("Готово", v -> finishSetup()));
    }

    private void setStatus(final String id, final String text, final int color) {
        runOnUiThread(() -> {
            TextView tv = statusViews.get(id);
            if (tv != null) {
                tv.setText(text);
                tv.setTextColor(color);
            }
        });
    }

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

    // ---------- Завершение ----------

    private void finishSetup() {
        SharedPreferences.Editor ed = getSharedPreferences("nex_setup", MODE_PRIVATE).edit();
        ed.putBoolean("done", true);
        ed.putString("profile", dev ? "developer" : "regular");
        for (Map.Entry<String, Boolean> e : checked.entrySet()) {
            ed.putBoolean("app_" + e.getKey(), e.getValue());
        }
        ed.apply();
        completeProvisioning();
        Toast.makeText(this, "Настройка Nex OS завершена", Toast.LENGTH_LONG).show();
        finish();
    }

    /**
     * Работает только когда NexSetup стоит в образе как priv-app (режим full).
     * В обычном приложении прав нет, SecurityException глушится.
     */
    private void completeProvisioning() {
        try {
            Settings.Global.putInt(getContentResolver(), Settings.Global.DEVICE_PROVISIONED, 1);
            Settings.Secure.putInt(getContentResolver(), "user_setup_complete", 1);
            getPackageManager().setComponentEnabledSetting(
                    new ComponentName(this, "os.nex.setup.SetupHome"),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (SecurityException | ActivityNotFoundException ignored) {
            // обычная установка: прав нет, это нормально
        }
    }

    /** Ставит обои Nex OS (домашний экран и экран блокировки) один раз. */
    private void applyWallpaperOnce() {
        final SharedPreferences prefs = getSharedPreferences("nex_setup", MODE_PRIVATE);
        if (prefs.getBoolean("wallpaper_set", false)) return;
        new Thread(() -> {
            try {
                Bitmap bmp = BitmapFactory.decodeResource(getResources(), R.drawable.nex_wallpaper);
                if (bmp == null) return;
                WallpaperManager wm = WallpaperManager.getInstance(this);
                wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                prefs.edit().putBoolean("wallpaper_set", true).apply();
            } catch (Exception ignored) {
                // нет прав или не поддерживается: пропускаем
            }
        }).start();
    }

    private void openMarket(String pkg) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Открой Aurora Store и найди приложение вручную", Toast.LENGTH_LONG).show();
        }
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Экран настроек недоступен", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onBackPressed() {
        if (installing) return;
        if (step > 0) {
            step = step == 3 ? 2 : step - 1;
            render();
        } else {
            super.onBackPressed();
        }
    }

    // ---------- Мелкие помощники UI ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView title(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(30);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView body(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(16);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    private View spacer(int heightDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return v;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        return lp;
    }

    private Button primaryButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{BLUE, PURPLE});
        g.setCornerRadius(dp(16));
        b.setBackground(g);
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setOnClickListener(l);
        b.setLayoutParams(buttonParams());
        return b;
    }

    private Button secondaryButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        GradientDrawable g = rounded(CARD, 16);
        g.setStroke(dp(1), Color.parseColor("#55FFFFFF"));
        b.setBackground(g);
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setOnClickListener(l);
        b.setLayoutParams(buttonParams());
        return b;
    }
}
