package com.glassprolauncher;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.util.Properties;

/**
 * Atomic cross-process snapshot of main-process preferences read by the :web process (WebApi).
 * Replaces deprecated Context.MODE_MULTI_PROCESS: the main process writes web-state.properties
 * via Store.writeProperties() whenever one of these values changes, and :web reads it atomically.
 */
final class SharedState {

    static final String FILE = "web-state.properties";
    private static final Object LOCK = new Object();

    final String language;
    final int screensaverMinutes;
    final boolean updateChecks;
    final boolean whatsNew;
    final String updateVersion;
    final String updateNotes;
    final long updateCheckedAt;
    final long updateTriedAt;
    final long ghTriedAt;

    private SharedState(String language, int screensaverMinutes, boolean updateChecks, boolean whatsNew,
            String updateVersion, String updateNotes, long updateCheckedAt, long updateTriedAt, long ghTriedAt) {
        this.language = language;
        this.screensaverMinutes = screensaverMinutes;
        this.updateChecks = updateChecks;
        this.whatsNew = whatsNew;
        this.updateVersion = updateVersion;
        this.updateNotes = updateNotes;
        this.updateCheckedAt = updateCheckedAt;
        this.updateTriedAt = updateTriedAt;
        this.ghTriedAt = ghTriedAt;
    }

    /** Writes a fresh atomic snapshot from the main process's MODE_PRIVATE SharedPreferences. */
    static void sync(Context context) {
        if (context == null) return;
        File files = context.getFilesDir();
        if (files == null) return;
        synchronized (LOCK) {
            SharedPreferences home = context.getSharedPreferences("home", Context.MODE_PRIVATE);
            SharedPreferences settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
            Properties p = new Properties();
            p.setProperty("language", settings.getString("language", "en"));
            p.setProperty("screensaverMinutes", String.valueOf(home.getInt("screensaverMinutes", HomeButtonService.DEFAULT_SCREENSAVER_MINUTES)));
            p.setProperty("updateChecks", String.valueOf(home.getBoolean("updateChecks", true)));
            p.setProperty("whatsNew", String.valueOf(home.getBoolean("whatsNew", true)));
            String ver = home.getString("updateVersion", null);
            if (ver != null) p.setProperty("updateVersion", ver);
            String notes = home.getString("updateNotes", null);
            if (notes != null) p.setProperty("updateNotes", notes);
            p.setProperty("updateCheckedAt", String.valueOf(home.getLong("updateCheckedAt", 0)));
            p.setProperty("updateTriedAt", String.valueOf(home.getLong("updateTriedAt", 0)));
            p.setProperty("ghTriedAt", String.valueOf(home.getLong("ghTriedAt", 0)));
            try {
                Store.writeProperties(new File(files, FILE), p);
            } catch (IOException ignored) {
            }
        }
    }

    /** Reads the latest snapshot written by the main process; falls back to defaults if absent. */
    static SharedState load(File files) {
        Properties p = Store.readProperties(new File(files, FILE));
        String lang = p.getProperty("language", "en");
        boolean validLang = false;
        for (String[] l : Lang.LANGUAGES) {
            if (l[0].equals(lang)) {
                validLang = true;
                break;
            }
        }
        if (!validLang) lang = "en";
        String ver = p.getProperty("updateVersion");
        if (ver != null && ver.isEmpty()) ver = null;
        return new SharedState(
                lang,
                parseInt(p.getProperty("screensaverMinutes"), HomeButtonService.DEFAULT_SCREENSAVER_MINUTES),
                parseBool(p.getProperty("updateChecks"), true),
                parseBool(p.getProperty("whatsNew"), true),
                ver,
                p.getProperty("updateNotes", ""),
                parseLong(p.getProperty("updateCheckedAt"), 0),
                parseLong(p.getProperty("updateTriedAt"), 0),
                parseLong(p.getProperty("ghTriedAt"), 0));
    }

    private static int parseInt(String s, int fallback) {
        if (s == null) return fallback;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLong(String s, long fallback) {
        if (s == null) return fallback;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean parseBool(String s, boolean fallback) {
        if (s == null) return fallback;
        String v = s.trim();
        if ("true".equalsIgnoreCase(v)) return true;
        if ("false".equalsIgnoreCase(v)) return false;
        return fallback;
    }

    private SharedState() {
        this("en", 10, true, true, null, "", 0, 0, 0);
    }
}
