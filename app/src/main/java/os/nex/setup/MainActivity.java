package os.nex.setup;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int BG = Color.parseColor("#0B0F0E");
    private static final int ACCENT = Color.parseColor("#3DDC84");
    private static final int MUTED = Color.parseColor("#9AA5A1");

    /** Одно приложение в списке установки. */
    private static class AppItem {
        final String id;
        final String name;
        final String note;
        final String url;        // null = нет прямой ссылки, ставить через Aurora Store
        final boolean mandatory; // нельзя снять галочку
        final boolean devOnly;   // только для профиля «Программист»
        final boolean defaultOn;

        AppItem(String id, String name, String note, String url,
                boolean mandatory, boolean devOnly, boolean defaultOn) {
            this.id = id;
            this.name = name;
            this.note = note;
            this.url = url;
            this.mandatory = mandatory;
            this.devOnly = devOnly;
            this.defaultOn = defaultOn;
        }
    }

    private final List<AppItem> catalog = new ArrayList<>();
    private final Map<String, Boolean> checked = new LinkedHashMap<>();

    private int step = 0;
    private boolean dev = false;

    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildCatalog();
        resetChecked(); // по умолчанию профиль «Обычный» со стандартным набором
        applyWallpaperOnce();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(48), dp(24), dp(32));
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);
        render();
    }

    private void buildCatalog() {
        // Обязательное
        catalog.add(new AppItem("fdroid", "F-Droid", "Магазин открытых приложений (обязательно)",
                "https://f-droid.org/F-Droid.apk", true, false, true));
        // Для всех профилей
        catalog.add(new AppItem("happ", "Incy Happ", "Через Aurora Store", null, false, false, true));
        catalog.add(new AppItem("telegram", "Telegram", "Официальный APK",
                "https://telegram.org/dl/android/apk", false, false, true));
        catalog.add(new AppItem("tiktok", "TikTok", "Через Aurora Store", null, false, false, true));
        catalog.add(new AppItem("claude", "Claude", "Через Aurora Store", null, false, false, true));
        catalog.add(new AppItem("chatgpt", "ChatGPT", "Через Aurora Store", null, false, false, true));
        catalog.add(new AppItem("aurora", "Aurora Store", "Магазин для приложений выше",
                "https://f-droid.org/packages/com.aurora.store/", false, false, true));
        catalog.add(new AppItem("microg", "microG", "Пуши без Google (по желанию)",
                "https://microg.org", false, false, false));
        // Только программист
        catalog.add(new AppItem("termux", "Termux", "Терминал",
                "https://f-droid.org/packages/com.termux/", false, true, true));
        catalog.add(new AppItem("acode", "Acode", "Редактор кода",
                "https://acode.app", false, true, true));
        catalog.add(new AppItem("shizuku", "Shizuku", "ADB-права для приложений",
                "https://github.com/RikkaApps/Shizuku/releases", false, true, true));
    }

    private void resetChecked() {
        checked.clear();
        for (AppItem a : catalog) {
            if (a.devOnly && !dev) continue;
            checked.put(a.id, a.mandatory || a.defaultOn);
        }
    }

    // ---------- Экраны ----------

    private void render() {
        content.removeAllViews();
        switch (step) {
            case 0: renderWelcome(); break;
            case 1: renderProfile(); break;
            case 2: renderApps(); break;
            default: renderInstall(); break;
        }
    }

    private void renderWelcome() {
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(title("Nex OS"));
        content.addView(body("Добро пожаловать. Настроим систему под тебя."));
        content.addView(spacer(32));
        content.addView(primaryButton("Начать", v -> { step = 1; render(); }));
    }

    private void renderProfile() {
        content.setGravity(Gravity.TOP);
        content.addView(title("Кто ты?"));
        content.addView(body("От выбора зависит набор приложений и настроек."));
        content.addView(spacer(24));
        content.addView(primaryButton("Обычный пользователь", v -> {
            dev = false;
            resetChecked();
            step = 2;
            render();
        }));
        content.addView(spacer(12));
        content.addView(primaryButton("Программист", v -> {
            dev = true;
            resetChecked();
            step = 2;
            render();
        }));
        content.addView(spacer(12));
        content.addView(secondaryButton("Пропустить (как обычный пользователь)", v -> {
            dev = false;
            resetChecked();
            step = 3;
            render();
        }));
    }

    private void renderApps() {
        content.setGravity(Gravity.TOP);
        content.addView(title("Приложения"));
        content.addView(body("Сними галочки с того, что не нужно. F-Droid остаётся всегда."));
        content.addView(spacer(16));

        for (final AppItem a : catalog) {
            if (a.devOnly && !dev) continue;

            CheckBox cb = new CheckBox(this);
            cb.setText(a.name + "\n" + a.note);
            cb.setTextColor(Color.WHITE);
            cb.setTextSize(16);
            cb.setPadding(dp(8), dp(10), dp(8), dp(10));
            cb.setChecked(Boolean.TRUE.equals(checked.get(a.id)));
            if (a.mandatory) {
                cb.setChecked(true);
                cb.setEnabled(false);
            }
            cb.setOnCheckedChangeListener((button, isChecked) -> checked.put(a.id, isChecked));
            content.addView(cb);
        }

        content.addView(spacer(24));
        content.addView(primaryButton("Далее", v -> { step = 3; render(); }));
    }

    private void renderInstall() {
        if (checked.isEmpty()) {
            dev = false;
            resetChecked();
        }
        content.setGravity(Gravity.TOP);
        content.addView(title("Установка"));
        content.addView(body("Открывай по очереди. Если ссылки нет, ставь через Aurora Store."));
        content.addView(spacer(16));

        for (final AppItem a : catalog) {
            if (a.devOnly && !dev) continue;
            if (!Boolean.TRUE.equals(checked.get(a.id))) continue;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));

            TextView name = new TextView(this);
            name.setText(a.name);
            name.setTextColor(Color.WHITE);
            name.setTextSize(17);
            row.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (a.url != null) {
                Button open = new Button(this);
                open.setText("Открыть");
                open.setOnClickListener(v -> openUrl(a.url));
                row.addView(open);
            } else {
                TextView hint = new TextView(this);
                hint.setText("Aurora Store");
                hint.setTextColor(MUTED);
                row.addView(hint);
            }
            content.addView(row);
        }

        if (dev) {
            content.addView(spacer(16));
            content.addView(body("Режим разработчика:"));
            content.addView(secondaryButton("О телефоне (тапни 7 раз по номеру сборки)",
                    v -> openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS)));
            content.addView(secondaryButton("Параметры разработчика",
                    v -> openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        }

        content.addView(spacer(24));
        content.addView(primaryButton("Готово", v -> finishSetup()));
    }

    // ---------- Действия ----------

    private void finishSetup() {
        if (checked.isEmpty()) {
            dev = false;
            resetChecked();
        }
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

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Нет браузера для открытия ссылки", Toast.LENGTH_SHORT).show();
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

    private TextView title(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(34);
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

    private Button primaryButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setBackgroundColor(ACCENT);
        b.setOnClickListener(l);
        return b;
    }

    private Button secondaryButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }
}
