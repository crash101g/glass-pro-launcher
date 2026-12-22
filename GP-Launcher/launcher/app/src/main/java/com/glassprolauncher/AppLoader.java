package com.glassprolauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds launchable apps and splits them into the dock and the grid. Runs off the main thread. */
final class AppLoader {

    /** Pseudo package of the "Original Home" tile: the TV's own home screen (Amazon's on a Fire TV, see HomeButtonService). */
    static final String ORIGINAL_HOME = "glass.original-home";

    /** Fire TV's Miracast receiver: a phone or laptop is being mirrored while its screen is open. */
    static final String CAST_SINK = "com.amazon.cast.sink";

    /** Tiles that are Glass's own shortcuts rather than installed apps (no App info page). */
    static boolean isShortcut(String pkg) {
        return ORIGINAL_HOME.equals(pkg);
    }

    /** A screen that is being cast to: nobody presses the remote, but it isn't idle. */
    static boolean isCastScreen(Context context, String pkg) {
        if (CAST_SINK.equals(pkg)) return true;
        return Arrays.asList(context.getResources().getStringArray(R.array.airplay_packages)).contains(pkg);
    }

    static final class Result {
        final List<AppInfo> dock = new ArrayList<>();
        final List<AppInfo> grid = new ArrayList<>();
    }

    static Result load(Context context) {
        PackageManager pm = context.getPackageManager();
        Map<String, ActivityInfo> activities = new LinkedHashMap<>();
        // TV (leanback) activities win over phone-style ones from the same package
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, activities);
        collect(pm, Intent.CATEGORY_LAUNCHER, activities);
        activities.remove(context.getPackageName());
        for (String pkg : context.getResources().getStringArray(R.array.hidden_packages)) activities.remove(pkg);
        Set<String> userHidden = new HashSet<>(readList(context, "hidden.txt"));
        activities.keySet().removeAll(userHidden);

        Map<String, AppInfo> apps = new LinkedHashMap<>();
        for (ActivityInfo ai : activities.values()) {
            AppInfo app = toApp(pm, ai);
            if (app != null) apps.put(app.packageName, app);
        }
        if (HomeButtonService.originalHome(context) != null) apps.put(ORIGINAL_HOME, originalHomeTile(context));
        // removed Koi Pond tile from grid
        // hidden.txt already removed installed apps above; this covers Glass's own shortcut tiles
        apps.keySet().removeAll(userHidden);
        // The user's own names and icons (tile menu › Rename / Change icon); sorting below uses the new names
        Map<String, String> names = Custom.names(context);
        apps.replaceAll((pkg, app) -> Custom.apply(context, app, names));

        Result result = new Result();
        List<String> dock = readList(context, "dock.txt");
        // An empty dock.txt is a dock the user emptied on screen; only a missing file means defaults
        boolean defaults = dock.isEmpty() && !new File(context.getFilesDir(), "dock.txt").isFile();
        if (defaults) {
            dock = Arrays.asList(context.getResources().getStringArray(R.array.dock_packages));
        }
        // As many as the dock holds (phone page › Display › Apps in the dock); dock apps past that
        // (the dock was made smaller) go to the start of the grid, in dock order, rather than vanish
        int max = Advanced.load(context.getFilesDir()).dockApps;
        List<AppInfo> overflow = new ArrayList<>();
        int hiddenInDock = 0;
        for (String pkg : dock) {
            if (userHidden.contains(pkg)) hiddenInDock++; // keeps its dock.txt entry: unhiding puts it back
            AppInfo app = apps.remove(pkg);
            if (app == null) continue;
            if (result.dock.size() < max) result.dock.add(app);
            else overflow.add(app);
        }
        result.grid.addAll(apps.values());
        Collator collator = Collator.getInstance();
        result.grid.sort((a, b) -> collator.compare(a.label, b.label));
        // order.txt (written when a tile is moved on screen) pins the grid order; apps not in it
        // (newly installed) keep their alphabetical place after the ordered ones.
        List<String> saved = readList(context, "order.txt");
        // Hardened fork: no order.txt yet (fresh install or reset) = the built-in order (res/values/config.xml)
        List<String> order = saved.isEmpty() && !new File(context.getFilesDir(), "order.txt").isFile()
                ? Arrays.asList(context.getResources().getStringArray(R.array.grid_order)) : saved;
        if (!order.isEmpty()) {
            result.grid.sort((a, b) -> Integer.compare(rank(order, a), rank(order, b)));
        }
        result.grid.addAll(0, overflow);
        // Hiding a dock app opens a slot: the first grid tiles move up to fill it. Only slots freed
        // by hiding are refilled, so a dock the user left short on purpose stays short.
        int fill = Math.min(hiddenInDock, max - result.dock.size());
        while (fill-- > 0 && !result.grid.isEmpty()) result.dock.add(result.grid.remove(0));
        // The default dock names Fire TV apps; on a TV with none of them (Google TV, other Android TV)
        // a fresh install would show an empty dock, so the first real apps from the grid move up instead
        if (defaults && result.dock.isEmpty()) {
            for (int i = 0; i < result.grid.size() && result.dock.size() < max; ) {
                if (result.grid.get(i).packageName.startsWith("glass.")) i++; // Koi Pond, System Home stay put
                else result.dock.add(result.grid.remove(i));
            }
        }
        return result;
    }

    /** Hides a tile from the dock and grid (it stays installed); undo with unhide(). */
    static boolean hide(Context context, String pkg) {
        List<String> hidden = new ArrayList<>(readList(context, "hidden.txt"));
        if (!hidden.contains(pkg)) hidden.add(pkg);
        return writePackages(context, "hidden.txt", hidden);
    }

    /** Brings a hidden tile back. It returns to the grid in its alphabetical (or saved) place. */
    static boolean unhide(Context context, String pkg) {
        List<String> hidden = new ArrayList<>(readList(context, "hidden.txt"));
        hidden.remove(pkg);
        return writePackages(context, "hidden.txt", hidden);
    }

    /** The apps the user hid via hide()/hidden.txt, for a "Hidden apps" list. Runs off the main thread. */
    static List<AppInfo> loadHidden(Context context) {
        PackageManager pm = context.getPackageManager();
        Map<String, ActivityInfo> activities = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, activities);
        collect(pm, Intent.CATEGORY_LAUNCHER, activities);
        Map<String, String> names = Custom.names(context);
        List<AppInfo> out = new ArrayList<>();
        for (String pkg : readList(context, "hidden.txt")) {
            AppInfo app = null;
            if (ORIGINAL_HOME.equals(pkg)) app = originalHomeTile(context);
            // removed Koi Pond tile from dock/saved
            else {
                ActivityInfo ai = activities.get(pkg);
                if (ai != null) app = toApp(pm, ai);
            }
            if (app != null) out.add(Custom.apply(context, app, names)); // uninstalled apps are skipped but stay in the file
        }
        Collator collator = Collator.getInstance();
        out.sort((a, b) -> collator.compare(a.label, b.label));
        return out;
    }

    /** False when the file could not be written (a full disk): it keeps its old contents. */
    static boolean writePackages(Context context, String fileName, List<String> pkgs) {
        StringBuilder sb = new StringBuilder();
        for (String pkg : pkgs) sb.append(pkg).append('\n');
        try {
            Store.writeText(new File(context.getFilesDir(), fileName), sb.toString());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static int rank(List<String> order, AppInfo app) {
        int i = order.indexOf(app.packageName);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    /** Writes one package per line to a file in the app's private files dir (see readList). */
    static void writeList(Context context, String fileName, List<AppInfo> apps) {
        StringBuilder sb = new StringBuilder();
        for (AppInfo app : apps) sb.append(app.packageName).append('\n');
        try {
            Store.writeText(new File(context.getFilesDir(), fileName), sb.toString());
        } catch (Exception ignored) {
        }
    }

    /**
     * One package per line from a file in the app's private files dir. configure.sh
     * writes these over ADB: dock.txt replaces the dock from res/values/config.xml,
     * hidden.txt adds to the built-in hidden list.
     */
    static List<String> readList(Context context, String fileName) {
        List<String> pkgs = new ArrayList<>();
        File file = new File(context.getFilesDir(), fileName);
        if (!file.isFile()) {
            // Hardened fork: until the user hides or unhides anything (fresh install or reset), the hidden list
            // starts from res/values/config.xml default_hidden; unhiding one writes hidden.txt, which then wins
            if ("hidden.txt".equals(fileName)) {
                pkgs.addAll(Arrays.asList(context.getResources().getStringArray(R.array.default_hidden)));
            }
            return pkgs;
        }
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) pkgs.add(line);
            }
        } catch (Exception ignored) {
        }
        return pkgs;
    }

    private static void collect(PackageManager pm, String category, Map<String, ActivityInfo> out) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
        for (ResolveInfo ri : pm.queryIntentActivities(intent, 0)) {
            if (!out.containsKey(ri.activityInfo.packageName)) out.put(ri.activityInfo.packageName, ri.activityInfo);
        }
    }

    /** Takes part in the dock, grid order and Move like an app; HomeActivity opens it specially. */
    private static AppInfo originalHomeTile(Context context) {
        Drawable icon = context.getDrawable(R.drawable.icon_original_home);
        // Hardened fork: a full 16:9 tile reading "Amazon Home Launcher" (tools/draw_system_home.py) instead of the small icon
        Drawable banner = context.getDrawable(R.drawable.banner_original_home);
        return new AppInfo(ORIGINAL_HOME, context.getString(R.string.tile_original_home), banner, icon, sampleColor(banner), new Intent());
    }

    private static AppInfo toApp(PackageManager pm, ActivityInfo ai) {
        try {
            Intent launch = pm.getLeanbackLaunchIntentForPackage(ai.packageName);
            if (launch == null) launch = pm.getLaunchIntentForPackage(ai.packageName);
            if (launch == null) return null;
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            String label = String.valueOf(ai.loadLabel(pm));
            Drawable banner = ai.loadBanner(pm);
            if (banner == null) banner = ai.applicationInfo.loadBanner(pm);
            Drawable icon = ai.loadIcon(pm);
            int glow = sampleColor(banner != null ? banner : icon);
            return new AppInfo(ai.packageName, label, banner, icon, glow, launch);
        } catch (Exception e) {
            return null;
        }
    }

    /** Weighted mean of the colourful pixels, pushed to a bright, saturated glow colour. */
    static int sampleColor(Drawable d) {
        if (d == null) return 0xFF8E8E9E;
        Bitmap bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
        Rect old = new Rect(d.getBounds());
        d.setBounds(0, 0, 32, 18);
        d.draw(new Canvas(bmp));
        d.setBounds(old);
        double sx = 0, sy = 0, ss = 0, wsum = 0;
        float[] hsv = new float[3];
        for (int py = 0; py < 18; py++) {
            for (int px = 0; px < 32; px++) {
                int c = bmp.getPixel(px, py);
                float a = Color.alpha(c) / 255f;
                if (a < 0.5f) continue;
                Color.colorToHSV(c, hsv);
                double w = hsv[1] * hsv[2] * hsv[2] * a; // favour vivid, bright pixels
                double rad = Math.toRadians(hsv[0]);
                sx += Math.cos(rad) * w;
                sy += Math.sin(rad) * w;
                ss += hsv[1] * w;
                wsum += w;
            }
        }
        bmp.recycle();
        if (wsum < 8) return 0xFF8E8E9E; // monochrome banner: soft neutral glow
        float hue = (float) ((Math.toDegrees(Math.atan2(sy, sx)) + 360) % 360);
        float sat = (float) Math.max(0.5, Math.min(0.9, ss / wsum));
        return Color.HSVToColor(new float[] {hue, sat, 0.95f});
    }

    private AppLoader() {}
}
