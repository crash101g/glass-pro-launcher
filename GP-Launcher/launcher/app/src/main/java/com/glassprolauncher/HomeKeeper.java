package com.glassprolauncher;

import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.HashSet;
import java.util.Set;

/**
 * Fire OS 6 (Android 7.1) stand-in for HomeButtonService. Amazon's accessibility manager there never
 * binds a third-party service (its A11yAuthorizer answers trust=false), so Home and every app exit
 * would stay on Amazon's home. Instead this watches which screen comes to the front through usage
 * events (GET_USAGE_STATS, granted over adb by setup) and moves Glass's task back on top as soon as
 * Amazon's home appears. It moves the task with AppTask.moveToFront, which Android 7.1's 5-second
 * app-switch hold after Home doesn't stop (moveTaskToFront and activity starts are held).
 * <p>
 * Started as early as Glass can run at boot: Android binds the notification listener (MediaListener)
 * before it launches the home screen, with BOOT_COMPLETED and Glass's own home screen as fallbacks.
 * Only on Android 7.1 (Fire OS 6) with usage access granted; it stands aside while the Home button service is
 * connected (a plain Android TV 7.1), and only looks while the screen is on.
 */
public class HomeKeeper extends Service {

    private static final long POLL = 250;
    /** Where the Home button service is connected there is nothing to do: just look now and then. */
    private static final long IDLE_POLL = 5_000;
    /** On start, the screens that came up this long before still count (Amazon's home at boot). */
    private static final long LOOK_BACK = 15_000;

    static final int NOTHING = 0, OPEN_GLASS = 1;

    private HandlerThread thread;
    private Handler handler;
    private UsageStatsManager usage;
    /**
     * Time stamp of the newest screen change handled. Android 7.1 lists a change a few hundred ms after its time
     * stamp, so each look starts from here rather than from the last look, or a Home press could fall between two.
     */
    private long handledUpTo;
    private long lastLaunch;
    /**
     * Until when to keep bringing Glass back while the stock home stays in front. Android 7.1 holds
     * moveTaskToFront and activity starts for 5 s after Home (stopAppSwitches); AppTask.moveToFront isn't
     * held, but if a build holds it anyway (or Glass has no task and has to be started), it still comes back after 5 s.
     */
    private long retryUntil;
    private static final long RETRY_FOR = 6_000;
    /** Started this soon after boot, Glass opens straight away instead of waiting to see Amazon's home. */
    private static final long BOOT_WINDOW = 3 * 60_000L;
    /** The last screen to come up was the stock home screen (the redirect may have been missed). */
    private boolean stockHomeOnTop;
    private String otherHomePkg;
    private final Set<String> otherHomeClasses = new HashSet<>();

    /** Wanted here: Android 7.1 (Fire OS 6) with usage access granted. */
    static boolean wanted(Context context) {
        return Build.VERSION.SDK_INT <= Build.VERSION_CODES.N_MR1 && usageAccess(context); // Android 7.1 = Fire OS 6 only
    }

    static boolean usageAccess(Context context) {
        AppOpsManager ops = context.getSystemService(AppOpsManager.class);
        return ops != null && ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    /** Starts the keeper where it's wanted; does nothing elsewhere or when it already runs. */
    static void start(Context context) {
        if (!wanted(context)) return;
        try {
            context.startService(new Intent(context, HomeKeeper.class));
        } catch (RuntimeException ignored) {
            // not allowed to start right now: the next trigger tries again
        }
    }

    /**
     * What to do about a screen that came to the front, given whether the stock home screen is being
     * visited on purpose (the System Home tile). visiting[0] is read and updated. Mirrors
     * HomeButtonService.onAccessibilityEvent.
     */
    static int decide(String pkg, String cls, String ownPkg, String otherHomePkg, Set<String> otherHomeClasses,
                      boolean[] visiting) {
        if (pkg == null || cls == null) return NOTHING;
        if (HomeButtonService.AMAZON_LAUNCHER.equals(pkg)) {
            // Fire OS Settings shares the launcher's package: opening it ends a visit, and is left alone
            if (cls.contains("SettingsActivity")) {
                visiting[0] = false;
                return NOTHING;
            }
            if (cls.contains("HomeActivity")) return visiting[0] ? NOTHING : OPEN_GLASS;
            return NOTHING;
        }
        if (otherHomePkg != null && otherHomePkg.equals(pkg) && otherHomeClasses.contains(cls)) {
            return visiting[0] ? NOTHING : OPEN_GLASS;
        }
        if (!pkg.equals(ownPkg) && !pkg.equals("com.android.systemui")) visiting[0] = false; // another app ends a visit
        return NOTHING;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        usage = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        thread = new HandlerThread("glass-keeper");
        thread.start();
        handler = new Handler(thread.getLooper());
        handledUpTo = System.currentTimeMillis() - LOOK_BACK;
        HomeCover.wanted = true;
        findOtherHome();
        IntentFilter screenFilter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screenFilter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, screenFilter, null, handler);
        IntentFilter packages = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addDataScheme("package");
        registerReceiver(packagesChanged, packages, null, handler);
        registerReceiver(homeKey, new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS), null, handler);
        handler.post(this::openIfBooting);
        if (getSystemService(PowerManager.class).isInteractive()) handler.post(poll);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(screen);
            unregisterReceiver(packagesChanged);
            unregisterReceiver(homeKey);
        } catch (IllegalArgumentException ignored) {
        }
        HomeCover.wanted = false;
        HomeCover.hide();
        handler.removeCallbacksAndMessages(null);
        thread.quitSafely();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (!wanted(HomeKeeper.this)) { // usage access taken away: nothing left to do
                stopSelf();
                return;
            }
            long now = System.currentTimeMillis();
            if (HomeButtonService.isRunning()) {
                handledUpTo = now; // the Home button service does the job
                handler.postDelayed(this, IDLE_POLL);
                return;
            }
            look(now);
            if (stockHomeOnTop && !HomeButtonService.visitingFireHome && SystemClock.uptimeMillis() < retryUntil) {
                openGlass(); // still not in front: try again (at most every 600 ms)
            }
            handler.postDelayed(this, POLL);
        }
    };

    /**
     * At boot the keeper starts while Amazon's home is still coming up (the notification listener is bound just
     * before Android launches it): open Glass now rather than a poll later, unless an app was already opened
     * since boot. If Amazon's home still lands on top afterwards, the poll brings Glass back again.
     */
    private void openIfBooting() {
        if (SystemClock.elapsedRealtime() >= BOOT_WINDOW || HomeButtonService.isRunning()) return;
        long now = System.currentTimeMillis();
        try {
            UsageEvents events = usage.queryEvents(now - SystemClock.elapsedRealtime(), now + 1);
            UsageEvents.Event e = new UsageEvents.Event();
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(e);
                if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND && isAppOpenedByUser(e.getPackageName())) return;
            }
        } catch (RuntimeException ignored) {
            return;
        }
        retryUntil = SystemClock.uptimeMillis() + RETRY_FOR;
        stockHomeOnTop = true;
        openGlass();
    }

    /** Not the stock home, Glass, Fire OS Settings or one of Android's own boot screens. */
    private boolean isAppOpenedByUser(String pkg) {
        return pkg != null && !pkg.equals(getPackageName()) && !pkg.equals(HomeButtonService.AMAZON_LAUNCHER)
                && !pkg.equals(otherHomePkg) && !pkg.equals("com.android.systemui")
                && !pkg.equals("com.android.tv.settings") && !pkg.equals("com.android.settings");
    }

    /** Goes through the screens that came to the front since the last one handled; acts on the newest. */
    private void look(long now) {
        UsageEvents events;
        try {
            events = usage.queryEvents(Math.max(handledUpTo + 1, now - LOOK_BACK), now + 1);
        } catch (RuntimeException e) {
            return;
        }
        if (events == null) return;
        UsageEvents.Event e = new UsageEvents.Event();
        boolean[] visiting = {HomeButtonService.visitingFireHome};
        int last = -1;
        String lastPkg = null;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            if (e.getEventType() != UsageEvents.Event.MOVE_TO_FOREGROUND || e.getTimeStamp() <= handledUpTo) continue;
            handledUpTo = e.getTimeStamp();
            last = decide(e.getPackageName(), e.getClassName(), getPackageName(), otherHomePkg, otherHomeClasses, visiting);
            stockHomeOnTop = last == OPEN_GLASS || isStockHome(e.getPackageName(), e.getClassName());
            lastPkg = e.getPackageName();
        }
        // An app came up instead of Glass (or Fire TV Settings): the Home cover mustn't stay over it
        if (lastPkg != null && !stockHomeOnTop && !lastPkg.equals(getPackageName())
                && !lastPkg.equals("com.android.systemui")) HomeCover.hide();
        HomeButtonService.visitingFireHome = visiting[0];
        if (last == OPEN_GLASS) {
            retryUntil = SystemClock.uptimeMillis() + RETRY_FOR;
            lastLaunch = 0; // a new Home press: don't wait out the previous one
            openGlass();
        }
    }

    private boolean isStockHome(String pkg, String cls) {
        if (pkg == null || cls == null) return false;
        if (HomeButtonService.AMAZON_LAUNCHER.equals(pkg)) return cls.contains("HomeActivity");
        return otherHomePkg != null && otherHomePkg.equals(pkg) && otherHomeClasses.contains(cls);
    }

    /** Brings Glass's own task to the front, or opens Glass when it has none. */
    private void openGlass() {
        long now = SystemClock.uptimeMillis();
        if (now - lastLaunch < 600) return; // one launch per Home press
        lastLaunch = now;
        ActivityManager am = getSystemService(ActivityManager.class);
        try {
            for (ActivityManager.AppTask task : am.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                ComponentName base = info.baseIntent == null ? null : info.baseIntent.getComponent();
                if (info.id >= 0 && base != null && HomeActivity.class.getName().equals(base.getClassName())) {
                    // Not am.moveTaskToFront: that is held for 5 s after Home (stopAppSwitches). Android 7.1's
                    // AppTask.moveToFront checks the app-switch hold as the system itself, so it isn't held (fixed
                    // in Android 9). 7.1 runs it without the activity manager's lock, so it's only called once
                    // Amazon's home is in front or AFTER_HOME_KEY after Home, never while the home is starting.
                    task.moveToFront();
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            // the task went away meanwhile, or moving it isn't allowed: open Glass instead
        }
        startActivity(new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            handler.removeCallbacks(poll);
            if (!Intent.ACTION_SCREEN_ON.equals(intent.getAction())) return;
            // The TV came on with the stock home still up: nothing new comes to the front, so act now
            if (stockHomeOnTop && !HomeButtonService.visitingFireHome && !HomeButtonService.isRunning()) openGlass();
            handler.post(poll);
        }
    };

    /**
     * The Home button itself. Android sends "close system dialogs" with reason "homekey" just before it opens the
     * stock home. While visiting Amazon's home (System Home tile) the usage events can't tell a Home press from
     * Amazon's home simply staying up, so this is what ends a visit, as Home does on Fire OS 8. Glass is moved
     * forward a moment later, once the stock home's own start is through (see openGlass); the poll retries.
     */
    private static final long AFTER_HOME_KEY = 150;
    private final BroadcastReceiver homeKey = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!"homekey".equals(intent.getStringExtra("reason")) || HomeButtonService.isRunning()) return;
            HomeButtonService.visitingFireHome = false;
            stockHomeOnTop = true;
            retryUntil = SystemClock.uptimeMillis() + RETRY_FOR;
            lastLaunch = 0;
            HomeCover.show(HomeKeeper.this); // Amazon's home isn't seen before Glass is back
            handler.removeCallbacks(openAfterHomeKey);
            handler.postDelayed(openAfterHomeKey, AFTER_HOME_KEY);
        }
    };
    private final Runnable openAfterHomeKey = this::openGlass;

    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            findOtherHome(); // a launcher may have come or gone
        }
    };

    /** The stock home screen on a TV that isn't a Fire TV (Amazon's is matched by name). */
    private void findOtherHome() {
        otherHomePkg = null;
        otherHomeClasses.clear();
        ComponentName home = HomeButtonService.originalHome(this);
        if (home == null || HomeButtonService.AMAZON_LAUNCHER.equals(home.getPackageName())) return;
        otherHomePkg = home.getPackageName();
        otherHomeClasses.add(home.getClassName());
        try {
            android.content.pm.ActivityInfo ai = getPackageManager().getActivityInfo(home, 0);
            if (ai.targetActivity != null) otherHomeClasses.add(ai.targetActivity);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
        }
    }
}
