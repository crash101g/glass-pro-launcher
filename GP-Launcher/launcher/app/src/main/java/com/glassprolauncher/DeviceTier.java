package com.glassprolauncher;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Point;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Properties;

/**
 * How capable this TV is: entry, mid or high. The spec sheet (RAM, Android version, screen, video
 * decoders, chip) only gives a first guess, because cheap boxes often report more than they can do.
 * After that, how smoothly the home screen actually draws decides (recordWindow): a TV that keeps
 * dropping frames steps down on its own; one that stays smooth is offered a step up on the phone page.
 */
final class DeviceTier {

    static final String ENTRY = "entry", MID = "mid", HIGH = "high";
    private static final String FILE = "tier.properties";

    /** Frames per measurement window, and the jank ratios that move the tier. */
    static final int WINDOW_FRAMES = 300;
    static final float BAD_RATIO = 0.10f, GOOD_RATIO = 0.02f;
    static final int BAD_WINDOWS_TO_DROP = 3, GOOD_WINDOWS_TO_SUGGEST = 10;

    /** Chips known to struggle with Glass's effects whatever RAM they come with (matched in lower case). */
    static final String[] WEAK_CHIPS = {"s905w", "s905l", "s805", "h313", "h3", "h6", "h2+", "rk3318", "rk3328", "rk3228", "rk3229"};

    /** What the TV says about itself. */
    static final class Specs {
        int sdk;
        long ramMb;
        boolean lowRam;
        /** The screen Glass draws on (the system UI size), in pixels. */
        int uiWidth, uiHeight;
        /** The panel the TV is sending its picture to right now (4K on a 4K TV even when the UI is drawn at 1080p). */
        int panelHeight;
        /** The tallest output mode the TV offers (2160 on a 4K TV even when the UI runs at 1080p). */
        int maxModeHeight;
        boolean hevc4k;
        String chip = "";

        String describe() {
            return String.format(Locale.ROOT, "Android API %d · %d MB · %dx%d%s", sdk, ramMb, uiWidth, uiHeight,
                    chip.isEmpty() ? "" : " · " + chip);
        }
    }

    static Specs read(Context context) {
        Specs s = new Specs();
        s.sdk = Build.VERSION.SDK_INT;
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            s.ramMb = mi.totalMem / (1024 * 1024);
            s.lowRam = am.isLowRamDevice();
        }
        WindowManager wm = context.getSystemService(WindowManager.class);
        Display display = wm == null ? null : wm.getDefaultDisplay();
        if (display != null) {
            Point size = new Point();
            display.getRealSize(size);
            s.uiWidth = Math.max(size.x, size.y);
            s.uiHeight = Math.min(size.x, size.y);
            Display.Mode now = display.getMode();
            s.panelHeight = now == null ? s.uiHeight : Math.min(now.getPhysicalWidth(), now.getPhysicalHeight());
            for (Display.Mode mode : display.getSupportedModes()) {
                s.maxModeHeight = Math.max(s.maxModeHeight, Math.min(mode.getPhysicalWidth(), mode.getPhysicalHeight()));
            }
        }
        s.hevc4k = hevc4k();
        String chip = Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : "";
        if (chip == null || chip.isEmpty() || Build.UNKNOWN.equals(chip)) chip = Build.HARDWARE;
        s.chip = chip == null ? "" : chip;
        return s;
    }

    /** A hardware HEVC decoder that says it can do 3840x2160. */
    private static boolean hevc4k() {
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || isSoftware(info.getName())) continue;
                for (String type : info.getSupportedTypes()) {
                    if (!type.equalsIgnoreCase("video/hevc")) continue;
                    MediaCodecInfo.VideoCapabilities v = info.getCapabilitiesForType(type).getVideoCapabilities();
                    if (v != null && v.isSizeSupported(3840, 2160)) return true;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    static boolean isSoftware(String codecName) {
        String n = codecName.toLowerCase(Locale.ROOT);
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.");
    }

    /** The first guess from the spec sheet. */
    static String classify(Specs s) {
        if (s.lowRam || s.ramMb < 2560 || s.sdk < 28 || weakChip(s.chip)) return ENTRY;
        if (s.ramMb >= 3072 && s.hevc4k) return HIGH;
        return MID;
    }

    static boolean weakChip(String chip) {
        if (chip == null) return false;
        String c = chip.toLowerCase(Locale.ROOT);
        for (String weak : WEAK_CHIPS) {
            // whole-word match so "h3" doesn't catch "mt8693h3x"-style names by accident
            int at = c.indexOf(weak);
            while (at >= 0) {
                boolean startOk = at == 0 || !Character.isLetterOrDigit(c.charAt(at - 1));
                int end = at + weak.length();
                boolean endOk = end == c.length() || !Character.isLetterOrDigit(c.charAt(end));
                if (startOk && endOk) return true;
                at = c.indexOf(weak, at + 1);
            }
        }
        return false;
    }

    /**
     * The lowest specs a tier may be measured up to: smooth drawing alone can't make a 1 GB box "high".
     * Memory only sets this floor; above it, how smoothly the TV draws while in use decides.
     */
    static boolean meetsFloor(Specs s, String tier) {
        if (ENTRY.equals(tier)) return true;
        if (MID.equals(tier)) return !s.lowRam && s.ramMb >= 1536;
        return !s.lowRam && s.ramMb >= 1536 && s.sdk >= 28;
    }

    static String up(String tier) {
        return ENTRY.equals(tier) ? MID : HIGH;
    }

    static String down(String tier) {
        return HIGH.equals(tier) ? MID : ENTRY;
    }

    static int rank(String tier) {
        return ENTRY.equals(tier) ? 0 : MID.equals(tier) ? 1 : 2;
    }

    // ---------------------------------------------------------------- measured state

    /** What measuring has found so far (tier.properties, written by the home screen only). */
    static final class Measured {
        /** The measured tier, or null until measuring has moved it from the spec guess. */
        String tier;
        int badWindows, goodWindows;
        /** A step up waiting for the user's yes on the phone page, or null. */
        String suggestion;
        /** Set when measuring stepped down, until the user has seen the notice. */
        boolean droppedNotice;
        /** The share of late frames in the last measured window, in percent; -1 before the first. */
        int lastLate = -1;
        /** The tier lastLate was measured at (a warning about another level would be stale). */
        String lateTier;

        static Measured load(File filesDir) {
            Properties p = Store.readProperties(new File(filesDir, FILE));
            Measured m = new Measured();
            m.tier = valid(p.getProperty("tier"));
            m.suggestion = valid(p.getProperty("suggestion"));
            m.badWindows = parse(p.getProperty("bad"));
            m.goodWindows = parse(p.getProperty("good"));
            m.droppedNotice = "1".equals(p.getProperty("dropped"));
            m.lastLate = p.getProperty("lastLate") == null ? -1 : Math.min(100, parse(p.getProperty("lastLate")));
            m.lateTier = valid(p.getProperty("lateTier"));
            return m;
        }

        void save(File filesDir) throws IOException {
            Properties p = new Properties();
            if (tier != null) p.setProperty("tier", tier);
            if (suggestion != null) p.setProperty("suggestion", suggestion);
            p.setProperty("bad", String.valueOf(badWindows));
            p.setProperty("good", String.valueOf(goodWindows));
            if (droppedNotice) p.setProperty("dropped", "1");
            if (lastLate >= 0) p.setProperty("lastLate", String.valueOf(lastLate));
            if (lateTier != null) p.setProperty("lateTier", lateTier);
            Store.writeProperties(new File(filesDir, FILE), p);
        }

        private static String valid(String t) {
            return ENTRY.equals(t) || MID.equals(t) || HIGH.equals(t) ? t : null;
        }

        private static int parse(String v) {
            try {
                return v == null ? 0 : Math.max(0, Math.min(1000, Integer.parseInt(v.trim())));
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    /** The tier Glass works to: the user's pick, else the measured one, else the spec guess. */
    static String effective(Advanced advanced, Specs specs, Measured measured) {
        if (!Advanced.TIER_AUTO.equals(advanced.tier)) return advanced.tier;
        if (measured.tier != null) return measured.tier;
        return classify(specs);
    }

    /**
     * One window of WINDOW_FRAMES drawn frames, jankRatio of them late. Returns true if the state
     * changed (and should be saved). Pure logic, so it can be tested without a TV.
     */
    static boolean recordWindow(Measured m, Specs specs, Advanced advanced, float jankRatio) {
        boolean manual = !Advanced.TIER_AUTO.equals(advanced.tier);
        String current = m.tier != null ? m.tier : classify(specs);
        if (jankRatio > BAD_RATIO) {
            m.goodWindows = 0;
            m.badWindows++;
            if (m.badWindows >= BAD_WINDOWS_TO_DROP) {
                m.badWindows = 0;
                m.suggestion = null;
                if (!manual && !ENTRY.equals(current)) {
                    m.tier = down(current);
                    m.droppedNotice = true;
                }
            }
            return true;
        }
        if (jankRatio < GOOD_RATIO) {
            m.badWindows = 0;
            m.goodWindows++;
            if (m.goodWindows >= GOOD_WINDOWS_TO_SUGGEST) {
                m.goodWindows = 0;
                String next = up(current);
                if (!manual && !HIGH.equals(current) && meetsFloor(specs, next)) m.suggestion = next;
            }
            return true;
        }
        boolean changed = m.badWindows != 0 || m.goodWindows != 0;
        m.badWindows = 0;
        m.goodWindows = 0;
        return changed;
    }

    private DeviceTier() {}
}
