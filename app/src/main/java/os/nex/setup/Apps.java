package os.nex.setup;

import java.util.ArrayList;
import java.util.List;

/** Каталог приложений, которые предлагаются при первой настройке. */
final class Apps {

    static final class Item {
        final String id;
        final String name;
        final String note;
        final String direct;   // прямая ссылка на APK или null
        final String fdroid;   // пакет на f-droid.org или null
        final String play;     // пакет для Aurora Store (запасной путь) или null
        final boolean devOnly;
        final boolean defaultOn;

        Item(String id, String name, String note, String direct, String fdroid,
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

    private static final List<Item> ALL = new ArrayList<>();

    static {
        // Для всех профилей. F-Droid, Aurora Store и браузер уже стоят в системе.
        ALL.add(new Item("happ", "Incy Happ", "Через Aurora Store",
                null, null, "com.happproxy", false, true));
        ALL.add(new Item("telegram", "Telegram", "Официальный APK",
                "https://telegram.org/dl/android/apk", null, "org.telegram.messenger", false, true));
        ALL.add(new Item("tiktok", "TikTok", "Через Aurora Store",
                null, null, "com.zhiliaoapp.musically", false, true));
        ALL.add(new Item("claude", "Claude", "Через Aurora Store",
                null, null, "com.anthropic.claude", false, true));
        ALL.add(new Item("chatgpt", "ChatGPT", "Через Aurora Store",
                null, null, "com.openai.chatgpt", false, true));
        // Только программист
        ALL.add(new Item("termux", "Termux", "Терминал, из F-Droid",
                null, "com.termux", "com.termux", true, true));
        ALL.add(new Item("acode", "Acode", "Редактор кода",
                null, "com.foxdebug.acode", "com.foxdebug.acode", true, true));
        ALL.add(new Item("shizuku", "Shizuku", "ADB-права для приложений",
                null, "moe.shizuku.privileged.api", "moe.shizuku.privileged.api", true, true));
    }

    static List<Item> all() {
        return ALL;
    }

    static Item byId(String id) {
        for (Item a : ALL) {
            if (a.id.equals(id)) return a;
        }
        return null;
    }

    private Apps() {
    }
}
