package com.glassprolauncher;

import java.io.File;
import java.io.IOException;
import java.util.Properties;

/**
 * The phone page's settings (Advanced Settings), kept in advanced.properties in Glass's files dir
 * so both processes (home screen and the :web server) read the same thing. Every value is checked
 * on load: anything missing, unknown or out of range falls back to its default, so a damaged or
 * hand-edited file can never stop the home screen from starting.
 */
final class Advanced {

    static final String FILE = "advanced.properties";
    /** Bump when a value changes meaning; load() converts older files. */
    static final int VERSION = 1;

    static final String GLASS_BASIC = "basic", GLASS_FROST = "frost", GLASS_CLEAR = "clear";
    /** Dock size in percent: 60 to 100 in steps of 5. The old "compact" choice was 75. */
    static final int DOCK_MIN = 60, DOCK_MAX = 100, DOCK_STEP = 5, DOCK_OLD_COMPACT = 75;
    /** Clock and date size in percent: 60 to 100 in steps of 5 (the same steps as the dock). */
    static final int CLOCK_MIN = 60, CLOCK_MAX = 100;
    /** Apps in the dock, and so in each row of the app grid below it: 4 to 6. */
    static final int DOCK_APPS_MIN = 4, DOCK_APPS_MAX = 6;
    static final String HIDE_OFF = "off", HIDE_IDLE = "idle";
    /** Seconds without a key press before the idle fade; 10 is the standard. */
    static final int[] FADE_SECONDS = {5, 10, 20, 30, 60};
    static final int FADE_DEFAULT = 10;
    static final String GLOW_AUTO = "auto", GLOW_ON = "on", GLOW_OFF = "off";
    static final String QUALITY_NATIVE = "native", QUALITY_SAVER = "saver";
    static final String TIER_AUTO = "auto";

    String glass = GLASS_BASIC;
    /** Dock glow: auto = on with the default background, off with a picture or video of your own. */
    String glow = GLOW_AUTO;
    String quality = QUALITY_NATIVE;
    /** auto, or a tier the user picked (DeviceTier.ENTRY / MID / HIGH). */
    String tier = TIER_AUTO;
    /** Dock size in percent (100 = full size); smaller shows more of the background. */
    int dockSize = DOCK_MAX;
    /** Clock and date size in percent (100 = full size); smaller keeps their top-left corner where it is. */
    int clockSize = CLOCK_MAX;
    /** Apps in the dock; each row of the app grid has as many, so the columns line up. */
    int dockApps = DOCK_APPS_MIN;
    /** idle: the dock fades away after a while without a key press (the clock stays); any key brings it back. */
    String dockHide = HIDE_OFF;
    /** With the idle fade: how many seconds without a key press first. */
    int fadeSeconds = FADE_DEFAULT;
    /** With the idle fade: the clock and date fade away too (otherwise they stay). */
    boolean fadeClock;
    /** Compact: no big clock and date; the top bar folds into one small glass pill showing the time. */
    boolean compact;
    /** Compact: seconds without a key press before the buttons fold back into the time pill. */
    int foldSeconds = FADE_DEFAULT;
    /** Compact: the time pill and the buttons line up with the dock's right edge (off: the usual place). */
    boolean alignDock = true;
    /** Compact: the time pill and the buttons sit on the left (the dock's left edge, or the top left corner). */
    boolean pillLeft;
    /** When the phone page last changed something (safe mode looks at this). */
    long changedAt;

    static Advanced load(File filesDir) {
        return fromProperties(Store.readProperties(new File(filesDir, FILE)));
    }

    static Advanced fromProperties(Properties p) {
        Advanced a = new Advanced();
        a.glass = pick(p.getProperty("glass"), a.glass, GLASS_BASIC, GLASS_FROST, GLASS_CLEAR);
        a.dockSize = dockSize(p);
        a.dockHide = pick(p.getProperty("dockHide"), a.dockHide, HIDE_OFF, HIDE_IDLE);
        a.clockSize = number(p.getProperty("clockSize"), CLOCK_MAX, Advanced::validClockSize);
        a.dockApps = number(p.getProperty("dockApps"), DOCK_APPS_MIN, Advanced::validDockApps);
        a.fadeSeconds = number(p.getProperty("fadeSeconds"), FADE_DEFAULT, Advanced::validFadeSeconds);
        a.fadeClock = "on".equals(trim(p.getProperty("fadeClock")));
        a.compact = "on".equals(trim(p.getProperty("compact")));
        a.foldSeconds = number(p.getProperty("foldSeconds"), FADE_DEFAULT, Advanced::validFadeSeconds);
        a.alignDock = !"off".equals(trim(p.getProperty("alignDock")));
        a.pillLeft = "left".equals(trim(p.getProperty("pillSide")));
        a.glow = pick(p.getProperty("glow"), a.glow, GLOW_AUTO, GLOW_ON, GLOW_OFF);
        a.quality = pick(p.getProperty("quality"), a.quality, QUALITY_NATIVE, QUALITY_SAVER);
        a.tier = pick(p.getProperty("tier"), a.tier, TIER_AUTO, DeviceTier.ENTRY, DeviceTier.MID, DeviceTier.HIGH);
        try {
            a.changedAt = Math.max(0, Long.parseLong(p.getProperty("changedAt", "0").trim()));
        } catch (NumberFormatException e) {
            a.changedAt = 0;
        }
        return a;
    }

    Properties toProperties() {
        Properties p = new Properties();
        p.setProperty("version", String.valueOf(VERSION));
        p.setProperty("glass", glass);
        p.setProperty("glow", glow);
        p.setProperty("quality", quality);
        p.setProperty("tier", tier);
        p.setProperty("dockSize", String.valueOf(dockSize));
        p.setProperty("dockHide", dockHide);
        p.setProperty("clockSize", String.valueOf(clockSize));
        p.setProperty("dockApps", String.valueOf(dockApps));
        p.setProperty("fadeSeconds", String.valueOf(fadeSeconds));
        p.setProperty("fadeClock", fadeClock ? "on" : "off");
        p.setProperty("compact", compact ? "on" : "off");
        p.setProperty("foldSeconds", String.valueOf(foldSeconds));
        p.setProperty("alignDock", alignDock ? "on" : "off");
        p.setProperty("pillSide", pillLeft ? "left" : "right");
        p.setProperty("changedAt", String.valueOf(changedAt));
        return p;
    }

    void save(File filesDir) throws IOException {
        Store.writeProperties(new File(filesDir, FILE), toProperties());
    }

    /** Whether the dock glow shows, given whether a background of the user's own is in use. */
    boolean glowOn(boolean customBackground) {
        if (GLOW_ON.equals(glow)) return true;
        if (GLOW_OFF.equals(glow)) return false;
        return !customBackground;
    }

    /** Frosted glass needs a background of the user's own to blur. */
    boolean frostOn(boolean customBackground) {
        return customBackground && GLASS_FROST.equals(glass);
    }

    /** Clear glass: barely-there panels, with shadows so text and the focus frame stay readable. Works on any background. */
    boolean clearOn() {
        return GLASS_CLEAR.equals(glass);
    }

    /** Whether a percent is one the phone page offers (60, 65 ... 100). */
    static boolean validDockSize(int percent) {
        return percent >= DOCK_MIN && percent <= DOCK_MAX && percent % DOCK_STEP == 0;
    }

    /** Whether a percent is one the phone page offers for the clock (60, 65 ... 100). */
    static boolean validClockSize(int percent) {
        return percent >= CLOCK_MIN && percent <= CLOCK_MAX && percent % DOCK_STEP == 0;
    }

    static boolean validFadeSeconds(int n) {
        for (int s : FADE_SECONDS) if (s == n) return true;
        return false;
    }

    static boolean validDockApps(int n) {
        return n >= DOCK_APPS_MIN && n <= DOCK_APPS_MAX;
    }

    private static int number(String v, int fallback, java.util.function.IntPredicate valid) {
        if (v == null) return fallback;
        try {
            int n = Integer.parseInt(v.trim());
            return valid.test(n) ? n : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** dockSize, or the older dock=compact/normal (from 2.2.0 test builds); anything else is full size. */
    private static int dockSize(Properties p) {
        String v = p.getProperty("dockSize");
        if (v == null) return "compact".equals(trim(p.getProperty("dock"))) ? DOCK_OLD_COMPACT : DOCK_MAX;
        try {
            int percent = Integer.parseInt(v.trim());
            return validDockSize(percent) ? percent : DOCK_MAX;
        } catch (NumberFormatException e) {
            return DOCK_MAX;
        }
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    boolean hideWhenIdle() {
        return HIDE_IDLE.equals(dockHide);
    }

    private static String pick(String value, String fallback, String... allowed) {
        if (value == null) return fallback;
        value = value.trim();
        for (String a : allowed) if (a.equals(value)) return a;
        return fallback;
    }
}
