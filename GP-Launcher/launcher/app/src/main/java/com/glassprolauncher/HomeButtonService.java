package com.glassprolauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Fire OS protects its launcher, so it can't be disabled and stays the system
 * home. This service makes Glass the effective home screen instead:
 *  - the remote's Home button is consumed and opens Glass;
 *  - whenever the Amazon launcher comes to the front anyway (after boot, or when
 *    an app exits), Glass is brought straight back on top; on other TVs (Google TV, Android TV)
 *    the same is done for their stock launcher's home screen, which can't be disabled without adb either;
 *  - if that moment was missed (the service connected just after Amazon's home appeared
 *    at boot, or the screen comes on with Amazon's home still up), Glass opens then;
 *  - when Android gives up on this service (see ensureRunning), Glass switches it back on.
 *  - every key press re-arms the screensaver's idle timer (any app, not just Glass).
 * Event-driven only: it receives window changes and key events, and does
 * nothing in between.
 */
public class HomeButtonService extends AccessibilityService {

    static final String AMAZON_LAUNCHER = "com.amazon.tv.launcher";
    /** Fire OS trampoline activity that enables and launches com.amazon.tv.launcher. */
    static final String AMAZON_HOME_STARTER = "com.amazon.firehomestarter";
    private static final long RECHECK = 60_000L;
    /** A service that connects this soon after boot was racing Amazon's home to the screen. */
    private static final long BOOT_WINDOW = 3 * 60_000L;
    private static HomeButtonService running;

    /** The Home button service is connected (Fire OS 6 never connects it: HomeKeeper stands in there). */
    static boolean isRunning() {
        return running != null;
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastLaunch;
    /**
     * Some Fire TV sticks open Fire OS's Network page by themselves at boot while Wi-Fi is still
     * connecting, and with Glass taking over from Amazon's home nothing closes it again. Only in the
     * first minutes after boot, only when the user didn't open it (see bootNetworkPage), and only a
     * few times, in case Fire OS insists.
     */
    private static final long NETWORK_PAGE_WINDOW = 2 * 60_000L;
    // Generous: a busy TV just after boot can take 6 s and more to show the page a key or the Wi-Fi pill opened
    private static final long NETWORK_PAGE_KEY_GAP = 15_000L;
    private static final int NETWORK_PAGE_MAX_COVERS = 3;
    private int networkPageCovers;
    private long lastKey = -NETWORK_PAGE_KEY_GAP;
    /** When Glass last opened a screen of any kind (HomeActivity.startActivity). */
    private static volatile long lastGlassOpen = -NETWORK_PAGE_KEY_GAP;
    /** The activity on screen before the current one, to tell Fire OS Settings › Network apart. */
    private String foregroundCls;

    static void glassOpened() {
        lastGlassOpen = SystemClock.uptimeMillis();
    }
    /** Amazon's home screen was the last screen to come up (the redirect may have missed it). */
    private boolean fireHomeOnTop;
    /**
     * Connected after a repair while the screen was off: what's on screen is unknown (no window
     * change came in while the service was gone), so the next screen-on looks at it.
     */
    private boolean screenUnknown;

    private final android.content.BroadcastReceiver screenOn = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (screenUnknown) {
                screenUnknown = false;
                handler.postDelayed(HomeButtonService.this::glassIfAmazonHome, 1_000L);
            } else if (fireHomeOnTop && !visitingFireHome) {
                openGlass();
            }
        }
    };

    /** Package of the activity last brought to the front, as far as window events tell. */
    private String foreground;
    /** The koi pond is the screen in front (it runs in its own process, so window events tell). */
    private boolean pondShowing;

    /**
     * Set by the "System Home" tile: the stock home screen (Amazon's on a Fire TV) is left alone until the
     * next Home press or until another app's screen opens, so it can be browsed. The stick's remote
     * doesn't always reach the key filter, and without the second way out the visit never ended.
     * In memory only, so a restart always brings Glass back.
     */
    static volatile boolean visitingFireHome;

    /** Home screens that are only there for boot or setup, never the TV's real home. */
    private static final java.util.Set<String> NOT_A_HOME = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.android.settings", "com.android.tv.settings", "com.android.provision",
            "com.google.android.setupwizard", "com.google.android.tungsten.setupwraith"));

    /**
     * The TV's own home screen: Amazon's on a Fire TV; elsewhere the other installed home app
     * (Google TV, Android TV's launcher, a maker's own), preferring the one that came with the TV.
     * Null if there is none.
     */
    static ComponentName originalHome(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ComponentName best = null;
        boolean bestIsSystem = false;
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(home, 0)) {
            android.content.pm.ActivityInfo ai = ri.activityInfo;
            if (ai == null || ai.packageName.equals(context.getPackageName())
                    || NOT_A_HOME.contains(ai.packageName) || !ai.exported) continue;
            ComponentName c = new ComponentName(ai.packageName, ai.name);
            if (!isComponentEnabled(pm, c, ai)) continue;
            if (AMAZON_LAUNCHER.equals(ai.packageName)) return c;
            boolean system = (ai.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
            if (best == null || (system && !bestIsSystem)) {
                best = c;
                bestIsSystem = system;
            }
        }
        return best;
    }

    /** Runtime component state wins over the manifest default (Fire OS ships HomeActivity_vNext disabled). */
    private static boolean isComponentEnabled(PackageManager pm, ComponentName c, android.content.pm.ActivityInfo ai) {
        int state = pm.getComponentEnabledSetting(c);
        if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return true;
        if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                || state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                || state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED) return false;
        return ai.enabled;
    }

    /** Opens the TV's own home screen without the redirect bouncing it back. False if there is none. */
    static boolean visitOriginalHome(Context context) {
        ComponentName target = originalHome(context);
        if (target == null) return false;
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setComponent(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        visitingFireHome = true; // the redirect leaves it alone until Home or another app
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            visitingFireHome = false;
            return false;
        }
    }

    /**
     * Settings › Home Button: the owner wants Home to stay on the TV's own home screen, so nothing brings Glass
     * back by itself. False (Glass) by default, and whenever the TV has no other home screen to go to.
     */
    static boolean stockHomeChosen(Context context) {
        return context.getSharedPreferences("home", MODE_PRIVATE).getBoolean("homeButtonStock", false)
                && originalHome(context) != null;
    }

    static void setStockHomeChosen(Context context, boolean stock) {
        context.getSharedPreferences("home", MODE_PRIVATE).edit().putBoolean("homeButtonStock", stock).apply();
        visitingFireHome = false; // a visit from before the choice doesn't outlast it
    }

    /** Glass is what Android itself opens for Home (possible on some TVs, never on a Fire TV). */
    private static boolean isDefaultHome(Context context) {
        android.content.pm.ResolveInfo ri = context.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && context.getPackageName().equals(ri.activityInfo.packageName);
    }

    /** Idle minutes before the koi screensaver starts; 0 = off. Set in Glass's Settings menu. */
    /** Hardened fork: 2 hours (was 10 minutes). */
    static final int DEFAULT_SCREENSAVER_MINUTES = 120;

    static int screensaverMinutes(Context context) {
        return context.getSharedPreferences("home", MODE_PRIVATE).getInt("screensaverMinutes", DEFAULT_SCREENSAVER_MINUTES);
    }

    /** How long before the TV's own screensaver the pond starts, when that would come first. */
    static final long AHEAD_OF_TV_SAVER = 5_000;
    /** The pond never starts sooner than this, whatever the TV's own screensaver is set to. */
    static final long SOONEST_POND = 30_000;

    /**
     * Idle time before the pond starts, in ms; 0 = off. The chosen minutes, or just before the TV's own
     * screensaver (Fire TV's, Android's dream) when that is on and would start sooner: it takes over the screen
     * and the pond could never show. tvSaverAfter is that screensaver's idle time in ms (0 = off or none).
     */
    static long pondDelay(int minutes, long tvSaverAfter) {
        if (minutes <= 0) return 0;
        long chosen = minutes * 60_000L;
        if (tvSaverAfter <= 0 || tvSaverAfter - AHEAD_OF_TV_SAVER >= chosen) return chosen;
        return Math.max(SOONEST_POND, tvSaverAfter - AHEAD_OF_TV_SAVER);
    }

    static long pondDelay(Context context) {
        return pondDelay(screensaverMinutes(context), tvScreensaverAfter(context));
    }

    /**
     * After how much idle time the TV's own screensaver starts, in ms; 0 = it doesn't. Android starts its dream
     * (Fire TV's screensaver is one) when the screen would time out, if dreams are on and start on sleep;
     * Fire TV's screensaver Start Time is that time out (Never: a time out too long to matter).
     */
    static long tvScreensaverAfter(Context context) {
        ContentResolver cr = context.getContentResolver();
        try {
            if (Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 0) return 0;
            if (Settings.Secure.getInt(cr, "screensaver_activate_on_sleep", 1) == 0) return 0;
            long timeout = Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT, 0);
            return timeout > 0 && timeout < 24 * 60 * 60_000L ? timeout : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    static void setScreensaverMinutes(Context context, int minutes) {
        context.getSharedPreferences("home", MODE_PRIVATE).edit().putInt("screensaverMinutes", minutes).apply();
        SharedState.sync(context);
        if (running != null) running.armScreensaver();
    }

    /** Set when Glass was just updated and the service hadn't reconnected yet: open Glass once it has. */
    private static volatile boolean openAfterUpdate;

    /**
     * Glass was just replaced by an update. The install restarts it, and Amazon's home comes up while
     * this service is still reconnecting, so the redirect misses it: bring Glass back explicitly.
     */
    public static final class Updated extends android.content.BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
            HomeButtonService service = running;
            if (service != null) service.openGlass();
            else {
                openAfterUpdate = true;
                // Until the service is back (seconds), the app used before shows. Android 9 and older let Glass
                // open itself now; newer ones refuse a start from the background, so there it isn't tried
                if (android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.P) openNow(context);
            }
        }
    }

    /**
     * Opens Glass after an update without waiting for the service (Android 9 and older only).
     */
    private static void openNow(Context context) {
        try {
            context.startActivity(new Intent(context, HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (RuntimeException ignored) {
        }
    }

    // ---------------------------------------------------------------- self-repair

    /** How long a restarted Glass gives Android to bind the service by itself before repairing. */
    private static final long REPAIR_WAIT = 5_000L;
    private static final long REPAIR_MIN_GAP = 10 * 60_000L;
    private static long lastRepair = -REPAIR_MIN_GAP;
    private static boolean repairQueued;
    /** Set while a repair switches the service back on, so it looks at the screen once connected. */
    private static boolean repaired;

    /**
     * Brings the service back after Android has given up on it. When Glass's process is killed
     * while the service is bound, Android files the service under "crashed services" and never
     * binds it again on its own: Home stops reaching Glass until the service is switched off and on.
     * (Fire OS used to do this on every WebView update; since 1.2.2 the pond's WebView runs in its
     * own process, so that no longer happens. This stays as a safety net for other kills.)
     * Glass does that itself here, if it has been granted WRITE_SECURE_SETTINGS over adb.
     * Called whenever Glass's process comes up (the notification listener is rebound right after
     * such a kill, and Glass's home screen opening). A service the owner switched off on purpose
     * (no longer in the enabled list) is left off.
     */
    static void ensureRunning(Context context) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            if (repairQueued || running != null) return;
            repairQueued = true;
            main.postDelayed(() -> {
                repairQueued = false;
                if (running == null) repair(app, main);
            }, REPAIR_WAIT);
        });
    }

    private static void repair(Context app, Handler main) {
        if (app.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
                != PackageManager.PERMISSION_GRANTED) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastRepair < REPAIR_MIN_GAP) return; // a service that keeps crashing isn't looped
        ContentResolver cr = app.getContentResolver();
        String me = new ComponentName(app, HomeButtonService.class).flattenToString();
        String enabled = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return;
        StringBuilder others = new StringBuilder();
        boolean listed = false;
        for (String s : enabled.split(":")) {
            if (s.isEmpty()) continue;
            ComponentName c = ComponentName.unflattenFromString(s);
            if (c != null && me.equals(c.flattenToString())) {
                listed = true;
            } else {
                if (others.length() > 0) others.append(':');
                others.append(s);
            }
        }
        if (!listed) return;
        lastRepair = now;
        repaired = true;
        try {
            // Off, then on a moment later: taking it out of the list is what clears "crashed"
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, others.toString());
            main.postDelayed(() -> {
                String back = others.length() == 0 ? me : others + ":" + me;
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, back);
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            }, 1_000L);
        } catch (SecurityException e) {
            repaired = false;
        }
    }

    /** Opens Glass if Amazon's home is what's on screen now. */
    private void glassIfAmazonHome() {
        if (visitingFireHome) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        CharSequence pkg = root.getPackageName();
        root.recycle();
        if (pkg != null && (AMAZON_LAUNCHER.contentEquals(pkg) || isOtherHome(pkg, null))) openGlass();
    }

    @Override
    protected void onServiceConnected() {
        running = this;
        armScreensaver();
        registerReceiver(screenOn, new android.content.IntentFilter(Intent.ACTION_SCREEN_ON));
        android.content.IntentFilter pkgFilter = new android.content.IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pkgFilter.addDataScheme("package");
        registerReceiver(packageChanged, pkgFilter);
        // At boot this service and Amazon's home start at the same moment, and when Amazon's home
        // wins there's no later window change to redirect: open Glass now instead
        if (openAfterUpdate || SystemClock.elapsedRealtime() < BOOT_WINDOW) {
            openAfterUpdate = false;
            openGlass();
        } else if (repaired) {
            // Back after a repair: no window change announced what's on screen meanwhile. Look now
            // if the TV is on, or at the next screen-on. (Only after a repair: switching the
            // service on by hand happens in Fire OS Settings, which shares Amazon's home's package.)
            repaired = false;
            if (getSystemService(PowerManager.class).isInteractive()) {
                handler.postDelayed(this::glassIfAmazonHome, 1_500L);
            } else {
                screenUnknown = true;
            }
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        running = null;
        try {
            unregisterReceiver(screenOn);
            unregisterReceiver(packageChanged);
        } catch (IllegalArgumentException ignored) {
            // destroyed before it connected
        }
        handler.removeCallbacksAndMessages(null);
    }

    private void armScreensaver() {
        handler.removeCallbacks(idle);
        long delay = pondDelay(this);
        if (delay > 0) handler.postDelayed(idle, delay);
    }

    /** The idle time has passed: show the pond, unless something is playing or the screen is off. */
    private final Runnable idle = () -> {
        if (pondShowing) return;
        if (busy(this, foreground)) {
            handler.postDelayed(this.idle, RECHECK);
            return;
        }
        ScreensaverActivity.start(this);
    };

    /** Not a time for the pond: the screen is off, or something is playing or mirrored. Also used by HomeKeeper. */
    static boolean busy(Context context, String foreground) {
        if (!context.getSystemService(PowerManager.class).isInteractive()) return true;
        // A mirrored phone or laptop is driven from that device, with no remote keys or media session
        if (foreground != null && AppLoader.isCastScreen(context, foreground)) return true;
        if (context.getSystemService(AudioManager.class).isMusicActive()) return true; // films and music both count
        try {
            for (MediaController c : context.getSystemService(MediaSessionManager.class)
                    .getActiveSessions(new ComponentName(context, MediaListener.class))) {
                PlaybackState state = c.getPlaybackState();
                // Fire TV's YouTube leaves a session at "playing" with speed 0 after it stops: not playing
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING
                        && state.getPlaybackSpeed() != 0f) return true;
            }
        } catch (SecurityException ignored) {
            // no notification access: the audio check above has to do
        }
        return false;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        lastKey = SystemClock.uptimeMillis();
        if (event.getAction() == KeyEvent.ACTION_DOWN) armScreensaver();
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (stockHomeChosen(this)) {
            if (!isDefaultHome(this)) return false; // the TV opens its own home screen by itself
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) visitOriginalHome(this);
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            visitingFireHome = false; // Home always ends a visit to Amazon's home
            openGlass();
        }
        return true; // swallow both down and up so Fire OS never sees Home
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Only Amazon's home screen itself: Fire OS Settings (MainSettingsActivity) and the side
        // menu live in the same package, and reacting to those would bounce them back to Glass.
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        CharSequence cls = event.getClassName();
        if (pkg == null || cls == null) return;
        String beforePkg = foreground, beforeCls = foregroundCls;
        if (isActivity(pkg.toString(), cls.toString())) {
            // Which screens come up at boot, for a log from a TV where the Network page is called something else
            if (SystemClock.elapsedRealtime() < NETWORK_PAGE_WINDOW) {
                android.util.Log.i("GlassBoot", "Screen: " + pkg + "/" + cls);
            }
            foreground = pkg.toString();
            foregroundCls = cls.toString();
            screenUnknown = false;
            pondShowing = cls.toString().equals(ScreensaverActivity.class.getName());
        }
        if (bootNetworkPage(pkg.toString(), cls.toString(), beforePkg, beforeCls)) {
            networkPageCovers++;
            android.util.Log.i("GlassBoot", "Fire OS opened its Network page at boot: back to Glass ("
                    + networkPageCovers + "/" + NETWORK_PAGE_MAX_COVERS + ")");
            openGlass();
            return;
        }
        if (!AMAZON_LAUNCHER.contentEquals(pkg)) {
            // Google TV and others: their Home button and app exits land on the stock launcher too
            if (isOtherHome(pkg, cls)) {
                fireHomeOnTop = true;
                if (!visitingFireHome) openGlass();
                return;
            }
            boolean ownScreen = pkg.toString().equals(getPackageName()) && isActivity(pkg.toString(), cls.toString());
            if (ownScreen || isOtherAppsScreen(pkg.toString(), cls.toString())) {
                // Glass opened again from the stock home ends a visit too
                if (fireHomeOnTop && cls.toString().equals(HomeActivity.class.getName())) visitingFireHome = false;
                fireHomeOnTop = false;
                if (!ownScreen) visitingFireHome = false;
            }
            return;
        }
        // Fire OS Settings lives in the launcher's package: opening it also ends a visit (its
        // details pages don't, so Back from one stays on Amazon's home)
        if (cls.toString().contains("SettingsActivity")) {
            visitingFireHome = false;
            fireHomeOnTop = false;
        } else if (cls.toString().contains("HomeActivity")) {
            fireHomeOnTop = true;
            if (!visitingFireHome) openGlass();
        }
    }

    /** Fire OS's Network page, opened by Fire OS itself just after boot (see NETWORK_PAGE_WINDOW). */
    private boolean bootNetworkPage(String pkg, String cls, String beforePkg, String beforeCls) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return false;
        if (!pkg.startsWith("com.amazon.tv.settings") || !cls.endsWith("NetworkActivity")) return false;
        if (SystemClock.elapsedRealtime() > NETWORK_PAGE_WINDOW) return false;
        if (networkPageCovers >= NETWORK_PAGE_MAX_COVERS) return false;
        // Opened by the user? Glass opened something (the Wi-Fi pill) just before
        long now = SystemClock.uptimeMillis();
        if (now - lastGlassOpen < NETWORK_PAGE_KEY_GAP) return false;
        // ...or the user came from Fire OS Settings (its own pages, or the launcher's settings screen)
        if (beforePkg == null) return true;
        if (beforePkg.startsWith("com.amazon.tv.settings")) return false;
        boolean amazonPkg = AMAZON_LAUNCHER.equals(beforePkg);
        if (amazonPkg && beforeCls != null && beforeCls.contains("SettingsActivity")) return false;
        // ...or from another app, with a key pressed just before. On Glass or Amazon's home keys don't
        // count: from there the only way in is through Glass, so pressing keys at boot changes nothing.
        // Voice assistants aren't looked for at all.
        boolean fromHome = beforePkg.equals(getPackageName()) || amazonPkg || isOtherHome(beforePkg, beforeCls);
        return fromHome || now - lastKey >= NETWORK_PAGE_KEY_GAP;
    }

    /** A real activity of another app, not Glass, a system overlay or a popup window. */
    private boolean isOtherAppsScreen(String pkg, String cls) {
        if (pkg.equals(getPackageName()) || pkg.equals("com.android.systemui")
                || pkg.equals(AMAZON_HOME_STARTER)) return false;
        return isActivity(pkg, cls);
    }

    /**
     * Answers of isActivity: every window change asks one or two of these, and the same few screens
     * (Glass, Amazon's home, the apps in use) come up again and again. Bounded, oldest dropped.
     * A package's activities only change when it's updated, and then its entries are dropped too.
     */
    private static final int ACTIVITY_CACHE_SIZE = 64;
    private final java.util.Map<String, Boolean> activityCache =
            new java.util.LinkedHashMap<String, Boolean>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Boolean> eldest) {
                    return size() > ACTIVITY_CACHE_SIZE;
                }
            };

    private boolean isActivity(String pkg, String cls) {
        String key = pkg + '/' + cls;
        Boolean known = activityCache.get(key);
        if (known != null) return known;
        boolean result;
        try {
            getPackageManager().getActivityInfo(new ComponentName(pkg, cls), 0);
            result = true;
        } catch (PackageManager.NameNotFoundException e) {
            result = false;
        }
        activityCache.put(key, result);
        return result;
    }

    /** An app was installed, updated or removed: forget what its windows were. */
    private final android.content.BroadcastReceiver packageChanged = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getData() == null) return;
            String prefix = intent.getData().getSchemeSpecificPart() + '/';
            activityCache.keySet().removeIf(k -> k.startsWith(prefix));
            otherHomeKnown = false; // a launcher may have come or gone
        }
    };

    /**
     * On TVs other than Fire TV (Google TV, Android TV, a maker's own launcher): the stock home
     * screen's package and its activity class names (an alias and the activity it points to).
     * Null on a Fire TV, so Amazon's own handling above stays exactly as it was.
     */
    private String otherHomePkg;
    private final java.util.Set<String> otherHomeClasses = new java.util.HashSet<>();
    private boolean otherHomeKnown;

    private void findOtherHome() {
        if (otherHomeKnown) return;
        otherHomeKnown = true;
        otherHomePkg = null;
        otherHomeClasses.clear();
        ComponentName home = originalHome(this);
        if (home == null || AMAZON_LAUNCHER.equals(home.getPackageName())) return;
        otherHomePkg = home.getPackageName();
        otherHomeClasses.add(home.getClassName());
        try {
            android.content.pm.ActivityInfo ai = getPackageManager().getActivityInfo(home, 0);
            if (ai.targetActivity != null) otherHomeClasses.add(ai.targetActivity);
        } catch (PackageManager.NameNotFoundException ignored) {
        }
    }

    /** The stock launcher's home screen itself (not its settings or search screens), on a TV that isn't a Fire TV. */
    private boolean isOtherHome(CharSequence pkg, CharSequence cls) {
        findOtherHome();
        return otherHomePkg != null && otherHomePkg.contentEquals(pkg)
                && (cls == null || otherHomeClasses.contains(cls.toString()));
    }

    private void openGlass() {
        if (stockHomeChosen(this)) return; // Settings › Home Button
        long now = SystemClock.uptimeMillis();
        if (now - lastLaunch < 600) return; // one launch per Home press / launcher flash
        lastLaunch = now;
        startActivity(new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }

    @Override public void onInterrupt() {}
}
