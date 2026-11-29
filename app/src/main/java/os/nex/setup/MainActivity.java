package os.nex.setup;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int BG1 = Color.parseColor("#05060F");
    private static final int BG2 = Color.parseColor("#160A3D");
    private static final int BLUE = Color.parseColor("#3D7BFF");
    private static final int PURPLE = Color.parseColor("#8B5CF6");
    private static final int MUTED = Color.parseColor("#A7B0C8");
    private static final int CARD = Color.parseColor("#22FFFFFF");
    private static final int GREEN = Color.parseColor("#3DDC84");
    private static final int RED = Color.parseColor("#FF6B6B");

    private final Map<String, Boolean> checked = new LinkedHashMap<>();
    private final Map<String, TextView> statusViews = new HashMap<>();

    private int step = 0;
    private boolean dev = false;
    private boolean installFinished = false;
    private boolean receiverRegistered = false;
    private Button backgroundButton;

    private LinearLayout content;

    /** Статусы установки из фонового сервиса. */
    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent i) {
            if (i.getBooleanExtra("finished", false)) {
                String[] aurora = i.getStringArrayExtra("aurora");
                showInstallFinished(aurora == null ? new String[0] : aurora);
                return;
            }
            TextView tv = statusViews.get(i.getStringExtra("id"));
            if (tv == null) return;
            tv.setText(i.getStringExtra("text"));
            String kind = i.getStringExtra("kind");
            tv.setTextColor("ok".equals(kind) ? GREEN : "err".equals(kind) ? RED : MUTED);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Настройка выполняется один раз на устройстве
        SharedPreferences prefs = getSharedPreferences("nex_setup", MODE_PRIVATE);
        if (prefs.getBoolean("done", false)) {
            Toast.makeText(this, "Настройка Nex OS уже выполнена", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        resetChecked();
        applyWallpaperOnce();

        IntentFilter filter = new IntentFilter(InstallService.ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(statusReceiver, filter);
        }
        receiverRegistered = true;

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
        if (receiverRegistered) {
            try {
                unregisterReceiver(statusReceiver);
            } catch (Exception ignored) {
                // уже снят
            }
        }
        super.onDestroy();
    }

    private void resetChecked() {
        checked.clear();
        for (Apps.Item a : Apps.all()) {
            if (a.devOnly && !dev) continue;
            checked.put(a.id, a.defaultOn);
        }
    }

    // ---------- Экраны ----------

    private void render() {
        content.removeAllViews();
        statusViews.clear();
        backgroundButton = null;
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

        for (final Apps.Item a : Apps.all()) {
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
        content.addView(secondaryButton("Установить всё", v -> {
            for (String id : new ArrayList<>(checked.keySet())) checked.put(id, true);
            startInstall();
        }));
        content.addView(secondaryButton("Пропустить установку", v -> finishSetup()));
    }

    private void startInstall() {
        List<String> ids = new ArrayList<>();
        for (Apps.Item a : Apps.all()) {
            if (a.devOnly && !dev) continue;
            if (Boolean.TRUE.equals(checked.get(a.id))) ids.add(a.id);
        }
        if (ids.isEmpty()) {
            finishSetup();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        installFinished = false;
        step = 3;
        render();
        Intent svc = new Intent(this, InstallService.class)
                .putExtra(InstallService.EXTRA_IDS, ids.toArray(new String[0]));
        startForegroundService(svc);
    }

    private void renderInstall() {
        content.setGravity(Gravity.TOP);
        content.addView(title("Установка"));
        content.addView(body("Приложения ставятся в фоне. Можешь не ждать: жми «Продолжить», "
                + "установка дойдёт до конца сама, прогресс виден в шторке."));
        content.addView(spacer(16));

        for (Apps.Item a : Apps.all()) {
            if (a.devOnly && !dev) continue;
            if (!Boolean.TRUE.equals(checked.get(a.id))) continue;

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

        content.addView(spacer(10));
        backgroundButton = primaryButton("Продолжить", v -> finishSetup());
        content.addView(backgroundButton);
    }

    private void showInstallFinished(String[] auroraIds) {
        if (installFinished || step != 3 || content == null) return;
        installFinished = true;

        if (backgroundButton != null) {
            content.removeView(backgroundButton);
            backgroundButton = null;
        }
        if (auroraIds.length > 0) {
            content.addView(spacer(8));
            content.addView(body("Эти приложения ставятся через Aurora Store, нажми Установить на каждом:"));
            for (String id : auroraIds) {
                final Apps.Item a = Apps.byId(id);
                if (a == null || a.play == null) continue;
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
        disableSelfForever();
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
        } catch (SecurityException ignored) {
            // обычная установка: прав нет, это нормально
        }
        try {
            getPackageManager().setComponentEnabledSetting(
                    new ComponentName(this, "os.nex.setup.SetupHome"),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (SecurityException | ActivityNotFoundException ignored) {
            // нет прав: пропускаем
        }
    }

    /** Отключает вход в приложение: после настройки его больше нельзя открыть. */
    private void disableSelfForever() {
        try {
            getPackageManager().setComponentEnabledSetting(
                    new ComponentName(this, MainActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
        } catch (SecurityException ignored) {
            // нет прав: защита по флагу done в onCreate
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
        if (step == 3) return;
        if (step > 0) {
            step--;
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
