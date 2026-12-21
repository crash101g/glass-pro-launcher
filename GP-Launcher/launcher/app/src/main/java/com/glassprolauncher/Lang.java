package com.glassprolauncher;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/**
 * Glass's own language (Settings › Language). English unless another is picked: Glass doesn't
 * follow the TV's system language. The texts are in res/values-xx/strings.xml.
 */
final class Lang {

    /** Language tag (matches a res/values-* folder) and its name in that language. English first: the default. */
    static final String[][] LANGUAGES = {
            {"en", "English"},
            {"zh-TW", "繁體中文"},
            {"zh-CN", "简体中文"},
            {"fr", "Français"},
            {"ja", "日本語"},
            {"ko", "한국어"},
            {"de", "Deutsch"},
            {"es", "Español"},
            {"pt-BR", "Português (Brasil)"},
            {"it", "Italiano"},
            {"ru", "Русский"},
    };

    private static final String PREFS = "settings", KEY = "language", DEFAULT = "en";

    static String get(Context context) {
        String tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, DEFAULT);
        for (String[] language : LANGUAGES) if (language[0].equals(tag)) return tag;
        return DEFAULT;
    }

    /** The current language's own name, for the Settings menu. */
    static String name(Context context) {
        String tag = get(context);
        for (String[] language : LANGUAGES) if (language[0].equals(tag)) return language[1];
        return LANGUAGES[0][1];
    }

    static void set(Context context, String tag) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).commit();
        SharedState.sync(context);
    }

    /** The context with Glass's language in place of the system's. */
    static Context wrap(Context base) {
        return wrap(base, get(base));
    }

    /** The context wrapped with an explicit language tag (used by :web via SharedState). */
    static Context wrap(Context base, String tag) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(tag == null || tag.isEmpty() ? DEFAULT : tag));
        return base.createConfigurationContext(config);
    }

    private Lang() {}
}
