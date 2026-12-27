package com.glassprolauncher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Settings pill's menus (System Settings, Language ›, Home Button ›, Screensaver ›, Hidden Apps ›, ADB Shell ›) and the
 * Shortcuts pill's list. HomeActivity draws the menu and handles its keys; this
 * class only decides what's in it and what each row does.
 */
final class SettingsMenus {

    /** What the menus need from the home screen. */
    interface Host {
        /** Shows items under the Settings pill. back: what Back / Left does (null closes); selectRow: -1 = first selectable. */
        void showSettingsMenu(List<MenuItem> items, Runnable back, int selectRow);
        void notice(CharSequence text);
        void launch(Intent intent);
        /** The grid / dock changed on disk (an app was unhidden): load them again. */
        void reloadApps();
        /** Shows items under the Shortcuts pill. */
        void showShortcutsMenu(List<MenuItem> items);
        /** Glass's own adb, for ADB Shell ›. */
        AdbShell adb();
        /** Asks GitHub for a newer Glass in the background; asked: say what came of it even if nothing new. */
        void checkForUpdate(boolean asked);
        /** Downloads and installs a newer Glass (the TV asks to confirm). */
        void installUpdate(Updater.Release update);
        /** Downloads and installs a newer release of an app followed on GitHub (the TV asks to confirm). */
        void installGitHub(GitHubApps.Sub app);
        /** Update checks were switched on or off: the Settings button's update dot may change. */
        void updateDotChanged();
        /** The open menu ignores OK for this long. */
        void holdOk(long ms);
    }

    private static final int[] SCREENSAVER_MINUTES = {0, 5, 10, 15, 30, 60, 120, 240, 480}; // hardened fork: up to 8 hours
    /** Hidden Apps ignores OK this long after opening, so the press that opened it doesn't bring its first app back. */
    private static final long HIDDEN_OK_DELAY_MS = 500;

    private final Activity activity;
    private final Host host;
    /** Loaded when Hidden Apps opens and kept while restoring, so each restore doesn't reload icons. */
    private List<AppInfo> hiddenList = new ArrayList<>();

    SettingsMenus(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
    }

    void open() {
        open(null);
    }

    /** returnTo: the submenu ("language" / "homeButton" / "screensaver" / "hidden" / "adb" / "updates") being left, so its row comes back selected. */
    private void open(String returnTo) {
        int minutes = HomeButtonService.screensaverMinutes(activity);
        List<MenuItem> items = new ArrayList<>();
        Updater.Release update = Updater.available(activity);
        if (update != null) { // always first while a newer Glass is waiting
            items.add(new MenuItem(activity.getString(R.string.menu_update_to, Updater.shown(update.version)),
                    activity.getString(R.string.menu_update_to_detail), () -> host.installUpdate(update)));
        }
        List<GitHubApps.Sub> apps = GitHubApps.updates(activity);
        for (GitHubApps.Sub app : apps) { // then apps followed on GitHub (phone page › More)
            items.add(new MenuItem(activity.getString(R.string.gh_update_to, GitHubApps.label(activity, app.pkg),
                    app.version != null ? app.version : app.tag),
                    activity.getString(R.string.gh_update_detail, app.repo), () -> host.installGitHub(app)));
        }
        if (update != null || !apps.isEmpty()) items.add(MenuItem.divider()); // one line under all the updates
        items.add(new MenuItem(activity.getString(R.string.menu_system_settings), this::openSystemSettings));
        int adbRow = items.size();
        boolean adbReady = AdbShell.isSetUp(activity);
        items.add(new MenuItem(statusDot(activity.getString(R.string.menu_adb, "●"), adbReady),
                activity.getString(adbReady ? R.string.menu_adb_detail : R.string.menu_adb_detail_missing),
                this::openAdb));
        int languageRow = items.size();
        items.add(new MenuItem(activity.getString(R.string.menu_language), Lang.name(activity), this::openLanguage));
        int homeButtonRow = items.size();
        if (HomeButtonService.originalHome(activity) != null) { // nothing to choose on a TV with no other home screen
            items.add(new MenuItem(activity.getString(R.string.menu_home_button),
                    homeName(HomeButtonService.stockHomeChosen(activity)), this::openHomeButton));
        }
        int screensaverRow = items.size();
        items.add(new MenuItem(activity.getString(R.string.menu_screensaver), screensaverSummary(minutes),
                this::openScreensaver));
        int hiddenRow = items.size();
        items.add(new MenuItem(activity.getString(R.string.menu_hidden_apps), activity.getString(
                AppLoader.readList(activity, "hidden.txt").isEmpty() ? R.string.hidden_none : R.string.hidden_some),
                this::openHiddenApps));
        int updatesRow = items.size();
        items.add(new MenuItem(activity.getString(R.string.menu_updates), activity.getString(
                Updater.enabled(activity) ? R.string.updates_daily_detail : R.string.updates_off_detail), this::openUpdates));
        int select = returnTo == null ? -1 : returnTo.equals("hidden") ? hiddenRow
                : returnTo.equals("language") ? languageRow : returnTo.equals("adb") ? adbRow
                : returnTo.equals("homeButton") ? homeButtonRow
                : returnTo.equals("updates") ? updatesRow : screensaverRow;
        host.showSettingsMenu(items, null, select);
    }

    /**
     * Swaps the "●" in label for a dot Glass draws itself, green when done and red when not, so it
     * looks the same on every TV whatever emoji font (if any) it has.
     */
    private CharSequence statusDot(String label, boolean ok) {
        int size = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(ok ? 0xFF34C759 : 0xFFFF453A);
        dot.setSize(size, size);
        return inline(label, '●', dot);
    }

    /** A green (ok) or red status dot, the same as ADB Shell's. */
    static android.graphics.drawable.Drawable dot(Context context, boolean ok) {
        int size = Math.round(12 * context.getResources().getDisplayMetrics().density);
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(ok ? 0xFF34C759 : 0xFFFF453A);
        dot.setSize(size, size);
        return dot;
    }

    /** label with its status dot after it (one row on its own; see MenuItem.endIcon for a column). */
    static CharSequence withDot(Context context, String label, boolean ok) {
        return inline(label + "  ●", '●', dot(context, ok));
    }

    /** Swaps the marker character in label for a picture Glass draws (no emoji font involved). */
    private static CharSequence inline(String label, char marker, android.graphics.drawable.Drawable picture) {
        int at = label.lastIndexOf(marker);
        if (at < 0 || picture == null) return label;
        picture.setBounds(0, 0, picture.getIntrinsicWidth(), picture.getIntrinsicHeight());
        int align = android.os.Build.VERSION.SDK_INT >= 29
                ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER : android.text.style.DynamicDrawableSpan.ALIGN_BASELINE;
        android.text.SpannableString text = new android.text.SpannableString(label);
        text.setSpan(new android.text.style.ImageSpan(picture, align), at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** The Shortcuts pill:the apps added with a tile's Menu › More › Add to Shortcuts, or how to add one. */
    void openShortcuts() {
        List<MenuItem> items = new ArrayList<>();
        int before = items.size(); // no heading: the link button already says what this is
        addShortcuts(items);
        if (items.size() == before) {
            items.add(new MenuItem(activity.getString(R.string.shortcuts_empty), activity.getString(R.string.shortcuts_empty_detail), () -> {}));
        }
        host.showShortcutsMenu(items);
    }

    /**
     * The apps added with a tile's Menu › More › Add to Shortcuts (Custom.shortcuts), under their
     * own or custom name. Uninstalled ones are left out but stay listed, so reinstalling brings them back.
     */
    private void addShortcuts(List<MenuItem> items) {
        PackageManager pm = activity.getPackageManager();
        Map<String, String> names = Custom.names(activity);
        for (String pkg : Custom.shortcuts(activity)) {
            Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (intent == null) intent = pm.getLaunchIntentForPackage(pkg);
            if (intent == null) continue;
            String label = names.get(pkg);
            if (label == null) {
                try {
                    label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                } catch (PackageManager.NameNotFoundException e) {
                    continue;
                }
            }
            Intent launch = intent;
            items.add(new MenuItem(label, () -> host.launch(launch)));
        }
    }

    /**
     * Fire OS answers ACTION_SETTINGS with a stub that first sends Home and then opens Settings
     * inside the Amazon launcher, so open that Settings screen directly instead.
     */
    void openSystemSettings() {
        Intent fireSettings = new Intent().setClassName(
                "com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.MainSettingsActivity");
        try {
            activity.startActivity(fireSettings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            host.launch(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        }
    }

    // ---------------------------------------------------------------- Language ›

    /**
     * Glass Pro Launcher's languages, each in its own name (✓ on the current one), in one list that scrolls,
     * opening on the current one. Picking one redraws the home screen in it.
     */
    private void openLanguage() {
        String current = Lang.get(activity);
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(activity.getString(R.string.language_caption)));
        items.add(MenuItem.divider());
        int selected = -1;
        for (int i = 0; i < Lang.LANGUAGES.length; i++) {
            String[] language = Lang.LANGUAGES[i];
            boolean on = language[0].equals(current);
            if (on) selected = items.size();
            items.add(MenuItem.option(language[1], on, () -> {
                if (on) return;
                Lang.set(activity, language[0]);
                activity.recreate(); // every view, menu and tile name again, in the new language
            }));
        }
        host.showSettingsMenu(items, () -> open("language"), selected);
    }

    // ---------------------------------------------------------------- Home Button ›

    /** Which home screen the remote's Home button goes to (✓ on the current one). */
    private void openHomeButton() {
        boolean stock = HomeButtonService.stockHomeChosen(activity);
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(activity.getString(R.string.home_button_caption)));
        items.add(MenuItem.divider());
        int glassRow = items.size();
        items.add(MenuItem.option(homeName(false), !stock, () -> setHomeButton(false)));
        items.add(MenuItem.option(homeName(true), stock, () -> setHomeButton(true)));
        items.add(MenuItem.divider());
        items.add(MenuItem.paragraph(activity.getString(R.string.home_button_note)));
        host.showSettingsMenu(items, () -> open("homeButton"), stock ? glassRow + 1 : glassRow);
    }

    private void setHomeButton(boolean stock) {
        HomeButtonService.setStockHomeChosen(activity, stock);
        host.notice("✓  " + homeName(stock));
    }

    /** Glass, or the TV's own home screen: Amazon's as its tile calls it, another maker's by its app name. */
    private String homeName(boolean stock) {
        if (!stock) return activity.getString(R.string.app_name);
        android.content.ComponentName home = HomeButtonService.originalHome(activity);
        if (home != null && HomeButtonService.AMAZON_LAUNCHER.equals(home.getPackageName())) return "Amazon Home Launcher";
        try {
            PackageManager pm = activity.getPackageManager();
            if (home != null) return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(home.getPackageName(), 0)));
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return activity.getString(R.string.tile_original_home);
    }

    // ---------------------------------------------------------------- Updates ›

    /** Check daily or never (✓ on the current one), and a check right now. */
    private void openUpdates() {
        boolean on = Updater.enabled(activity);
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(activity.getString(R.string.menu_updates).replace("›", "").trim()));
        items.add(MenuItem.caption(activity.getString(R.string.updates_caption, Updater.shown(Updater.currentVersion(activity)))));
        int followed = GitHubApps.load(activity).size();
        if (followed > 0) items.add(MenuItem.caption(activity.getResources().getQuantityString(R.plurals.gh_caption, followed, followed)));
        items.add(MenuItem.divider());
        int daily = items.size();
        items.add(MenuItem.option(activity.getString(R.string.updates_daily), on, () -> setUpdateChecks(true)));
        items.add(MenuItem.option(activity.getString(R.string.updates_off), !on, () -> setUpdateChecks(false)));
        items.add(MenuItem.divider());
        items.add(new MenuItem(activity.getString(R.string.updates_check_now), () -> host.checkForUpdate(true)));
        host.showSettingsMenu(items, () -> open("updates"), on ? daily : daily + 1);
    }

    private void setUpdateChecks(boolean on) {
        Updater.setEnabled(activity, on);
        host.updateDotChanged();
        host.notice(activity.getString(on ? R.string.notice_updates_daily : R.string.notice_updates_off));
        if (on) host.checkForUpdate(false);
    }

    // ---------------------------------------------------------------- ADB Shell ›

    /** Glass's own adb: give Glass its permissions again, or run any command. */
    private void openAdb() {
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(activity.getString(R.string.adb_caption)));
        items.add(MenuItem.divider());
        if (!AdbShell.isSetUp(activity)) {
            items.add(new MenuItem(activity.getString(R.string.adb_setup_again), activity.getString(R.string.adb_setup_again_detail),
                    () -> host.adb().setUp()));
        }
        items.add(new MenuItem(activity.getString(R.string.adb_run_command), () -> host.adb().askForCommand()));
        host.showSettingsMenu(items, () -> open("adb"), -1);
    }

    // ---------------------------------------------------------------- Screensaver ›

    /** The idle time (✓ on the current one) and a preview. */
    private void openScreensaver() {
        int current = HomeButtonService.screensaverMinutes(activity);
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(activity.getString(R.string.screensaver_caption)));
        items.add(MenuItem.divider());
        // Hardened fork: which screensaver. Aerial videos and photos come from the internet, so they're opt-ins
        boolean aerial = ScreensaverActivity.aerial(activity);
        boolean photos = !aerial && ScreensaverActivity.photos(activity);
        items.add(MenuItem.option(activity.getString(R.string.screensaver_pond), !aerial && !photos,
                () -> setKind(false, false)));
        items.add(MenuItem.paragraph(activity.getString(R.string.screensaver_pond_data)));
        items.add(MenuItem.option(activity.getString(R.string.screensaver_aerial), aerial, () -> setKind(true, false)));
        items.add(MenuItem.paragraph(activity.getString(R.string.screensaver_aerial_data))); // for data caps
        items.add(MenuItem.option(activity.getString(R.string.screensaver_photos), photos, () -> setKind(false, true)));
        items.add(MenuItem.paragraph(activity.getString(R.string.screensaver_photos_data)));
        items.add(new MenuItem(activity.getString(R.string.photos_speed) + "  ›",
                speedLabel(PhotoShow.seconds(activity)), this::openPhotoSpeed));
        items.add(new MenuItem(activity.getString(R.string.photos_clock) + "  ›",
                clockLabel(PhotoShow.clock(activity)), this::openPhotoClock));
        items.add(MenuItem.divider());
        int selected = -1;
        for (int minutes : SCREENSAVER_MINUTES) {
            String label = minutes == 0 ? activity.getString(R.string.screensaver_off) : afterLabel(minutes);
            if (minutes == current) selected = items.size(); // start on the current choice
            items.add(MenuItem.option(label, minutes == current, () -> setScreensaver(minutes)));
        }
        items.add(MenuItem.divider());
        items.add(new MenuItem(inline(activity.getString(R.string.screensaver_preview), '▶',
                activity.getDrawable(R.drawable.ic_play)), () -> ScreensaverActivity.start(activity)));
        int tvSaver = tvSaverFirstMinutes(current);
        if (tvSaver > 0) {
            items.add(MenuItem.divider());
            items.add(MenuItem.paragraph(activity.getString(R.string.screensaver_tv_first, tvSaver)));
        }

        host.showSettingsMenu(items, () -> open("screensaver"), selected);
    }

    /** "After 10 minutes", "After 1 hour", "After 2 hours". */
    private String afterLabel(int minutes) {
        if (minutes == 60) return activity.getString(R.string.screensaver_after_hour);
        if (minutes > 60 && minutes % 60 == 0) return activity.getString(R.string.screensaver_after_hours, minutes / 60);
        return activity.getString(R.string.screensaver_after, minutes);
    }

    /** Screensaver › Photo speed ›: how long each photo stays up (✓ on the current one). */
    private void openPhotoSpeed() {
        String title = activity.getString(R.string.photos_speed);
        int current = PhotoShow.seconds(activity);
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(title));
        items.add(MenuItem.divider());
        int selected = -1;
        for (int s : PhotoShow.SECONDS) {
            if (s == current) selected = items.size();
            items.add(MenuItem.option(speedLabel(s), s == current, () -> {
                PhotoShow.setSeconds(activity, s);
                host.notice("✓  " + title + ": " + speedLabel(s));
            }));
        }
        host.showSettingsMenu(items, this::openScreensaver, selected);
    }

    /** "Slow · 30 seconds" */
    private String speedLabel(int seconds) {
        int name = seconds >= 30 ? R.string.photos_slow : seconds >= 20 ? R.string.photos_medium : R.string.photos_fast;
        return activity.getString(name) + " · " + activity.getString(R.string.photos_seconds, seconds);
    }

    /** Screensaver › Clock on photos ›: off, date, time or both. */
    private void openPhotoClock() {
        String title = activity.getString(R.string.photos_clock);
        String current = PhotoShow.clock(activity);
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(title));
        items.add(MenuItem.divider());
        int selected = -1;
        for (String c : PhotoShow.CLOCKS) {
            if (c.equals(current)) selected = items.size();
            items.add(MenuItem.option(clockLabel(c), c.equals(current), () -> {
                PhotoShow.setClock(activity, c);
                host.notice("✓  " + title + ": " + clockLabel(c));
            }));
        }
        host.showSettingsMenu(items, this::openScreensaver, selected);
    }

    private String clockLabel(String clock) {
        switch (clock) {
            case PhotoShow.CLOCK_DATE: return activity.getString(R.string.photos_clock_date);
            case PhotoShow.CLOCK_TIME: return activity.getString(R.string.photos_clock_time);
            case PhotoShow.CLOCK_BOTH: return activity.getString(R.string.photos_clock_both);
            default: return activity.getString(R.string.screensaver_off);
        }
    }

    /** Aerial videos, photos, or (neither) the koi pond. */
    private void setKind(boolean aerial, boolean photos) {
        ScreensaverActivity.setAerial(activity, aerial);
        ScreensaverActivity.setPhotos(activity, photos);
        host.notice("✓  " + activity.getString(aerial ? R.string.screensaver_aerial
                : photos ? R.string.screensaver_photos : R.string.screensaver_pond));
    }

    private void setScreensaver(int minutes) {
        HomeButtonService.setScreensaverMinutes(activity, minutes);
        host.notice(minutes == 0 ? activity.getString(R.string.notice_screensaver_off)
                : "✓  " + screensaverSummary(minutes));
    }

    /** "Koi pond after 10 minutes idle", or when the TV's own screensaver comes first, that it starts before it. */
    private String screensaverSummary(int minutes) {
        if (minutes == 0) return activity.getString(R.string.screensaver_off);
        int tvSaver = tvSaverFirstMinutes(minutes);
        // The two strings below name the koi pond; aerial videos and photos get the plain "After N minutes"
        if (ScreensaverActivity.aerial(activity) || ScreensaverActivity.photos(activity)) return afterLabel(tvSaver > 0 ? tvSaver : minutes);
        if (tvSaver > 0) return activity.getString(R.string.screensaver_early, tvSaver);
        return minutes >= 60 ? activity.getString(R.string.screensaver_pond) + " · " + afterLabel(minutes)
                : activity.getString(R.string.screensaver_idle, minutes);
    }

    /** The TV's own screensaver's minutes when it starts before the pond would (so the pond goes first); else 0. */
    private int tvSaverFirstMinutes(int minutes) {
        long tvSaver = HomeButtonService.tvScreensaverAfter(activity);
        if (minutes <= 0 || HomeButtonService.pondDelay(minutes, tvSaver) >= minutes * 60_000L) return 0;
        return (int) Math.max(1, Math.round(tvSaver / 60_000.0));
    }

    // ---------------------------------------------------------------- Hidden Apps ›

    /** Every tile hidden via Menu › Hide, in one list that scrolls; selecting one brings it back. */
    private void openHiddenApps() {
        hiddenList = new ArrayList<>(AppLoader.loadHidden(activity));
        showHiddenApps(-1);
        // The OK that opened the list lands on its first app: a press held a moment too long brought it back
        host.holdOk(HIDDEN_OK_DELAY_MS);
    }

    /** select: the index in hiddenList to select (-1: the first). */
    private void showHiddenApps(int select) {
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(activity.getString(R.string.hidden_caption)));
        items.add(MenuItem.divider());
        int first = items.size();
        if (hiddenList.isEmpty()) {
            // A menu needs at least one selectable row (OK on an empty selection would crash)
            items.add(new MenuItem(activity.getString(R.string.hidden_empty), () -> open("hidden")));
        } else {
            for (int i = 0; i < hiddenList.size(); i++) {
                int index = i;
                AppInfo hiddenApp = hiddenList.get(i);
                items.add(new MenuItem(hiddenApp.label, () -> unhide(hiddenApp, index)));
            }
        }
        int row = select < 0 || hiddenList.isEmpty() ? -1 : first + Math.min(select, hiddenList.size() - 1);
        host.showSettingsMenu(items, () -> open("hidden"), row);
    }

    private void unhide(AppInfo app, int index) {
        AppLoader.unhide(activity, app.packageName);
        hiddenList.remove(app);
        host.reloadApps(); // it comes back to the grid (or the dock, if it was there before)
        showHiddenApps(index); // stay in the list so several can be restored; the row is gone = confirmation
    }
}
