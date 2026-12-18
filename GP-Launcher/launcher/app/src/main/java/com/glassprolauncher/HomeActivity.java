package com.glassprolauncher;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Apple TV style home screen.
 *
 * Focus is handled here, not by Android's focus search, so D-pad movement is
 * deterministic: three zones (top bar, dock, grid), Up/Down move exactly one
 * row, and the ends of a row never fall through to another zone.
 */
public class HomeActivity extends Activity {

    private static final int TOP = 0, DOCK = 1, GRID = 2;
    /** Apps in the dock and in each grid row (phone page › Display › Apps in the dock): 4 to 6. */
    private int columns = Advanced.DOCK_APPS_MIN;
    /** Cell size against the standard 4 a row: 4 / columns (see Tiles.size). */
    private float cellScale = 1f;
    /** The layout's dock geometry for 4 apps, read once: other counts are worked out from it. */
    private int bandHeight0, bandTop0, dockRowTop0, dockTitleTop0;
    private static final int PILL_MEDIA = 0, PILL_WIFI = 1, PILL_BLUETOOTH = 2, PILL_SHORTCUTS = 3, PILL_SETTINGS = 4, PILL_QR = 5;
    /** Opened by the Now Playing pill when nothing is playing. */
    private static final int NEUTRAL_GLOW = 0xFF8E8E9E;

    private View root, page, band, glow, pillRow;
    /** Compact clock: the time in one glass pill where the top bar folds away, and its update dot. */
    private View timePill, timePillDot;
    private TextView timePillClock;
    private MarqueeText islandTitle;
    /** The time pill's inside: the time, and with something playing the art and the beat (they move as one). */
    private View timePillContent;
    private ImageView islandArt;
    private IslandBars islandBars;
    private View[] pills;
    private GlassHighlight highlight;
    private View header;
    private TextClock clock, date;
    /** The clock's text size at 100%; the Clock and date setting scales it. */
    private float clockTextPx;
    /**
     * The top-bar buttons' size: half as much smaller as the clock (clock 60% -> buttons 80%), so they
     * don't outweigh a small clock yet stay easy to see and pick at 3 m. Drawn scaled about the row's
     * top-right corner, so their distance from the screen's edges doesn't change.
     */
    private float pillScale = 1f;
    private TextView dockTitle, moveHint;
    private MarqueeText mediaText;
    /** Now Playing's text width while something plays or is paused. */
    private int mediaCap;
    private ImageView wifiIcon, bluetoothIcon;
    /** The network pill's icon now: ic_wifi, ic_ethernet or ic_wifi_off (0 before the first update). */
    private int wifiIconRes;
    private ImageView mediaArt, mediaPaused;
    private MediaSessionManager sessions;
    private MediaController media;
    private LinearLayout dockRow, inputsMenu;
    private RecyclerView grid;
    private ImageView wallpaper;
    private GridAdapter adapter;

    private final List<AppInfo> dockApps = new ArrayList<>();
    private List<AppInfo> gridApps = new ArrayList<>();

    private int zone = DOCK, topIdx = 0, dockIdx = 0, gridIdx = 0;
    private String restoreGridPkg;
    private int gridScrollTarget;
    private SpringValue pageSpring;

    private GradientDrawable glowDrawable;
    private int glowColor = NEUTRAL_GLOW;
    private ValueAnimator glowAnimator;

    private boolean menuOpen;
    /** The pill whose status peek is showing (PILL_WIFI / PILL_BLUETOOTH), or -1. */
    private int peekPill = -1;
    private int menuIdx;
    /** Set by a submenu: Back / Left reopen its parent menu instead of closing. */
    private Runnable menuBack;
    private List<MenuItem> menuEntries = new ArrayList<>();
    /** Move mode (tile menu > Move): arrows move the focused tile instead of the focus. */
    private boolean moving;

    /** The Settings pill's menus (main list, Screensaver ›, Hidden Apps ›). */
    private final SettingsMenus settingsMenus = new SettingsMenus(this, new SettingsMenus.Host() {
        @Override public void showSettingsMenu(List<MenuItem> items, Runnable back, int selectRow) {
            openMenu(pills[PILL_SETTINGS], items);
            menuBack = back; // Back / Left step up to the Settings menu
            if (selectRow >= 0) {
                menuIdx = selectRow;
                updateMenuSelection();
            }
        }
        @Override public void notice(CharSequence text) { HomeActivity.this.notice(text); }
        @Override public void launch(Intent intent) { HomeActivity.this.launch(intent); }
        @Override public void reloadApps() { loadApps(); }
        @Override public void showShortcutsMenu(List<MenuItem> items) { openMenu(pills[PILL_SHORTCUTS], items); }
        @Override public AdbShell adb() { return adbShell; }
        @Override public void checkForUpdate(boolean asked) { HomeActivity.this.checkForUpdate(asked); }
        @Override public void installUpdate(Updater.Release update) { HomeActivity.this.installUpdate(update); }
        @Override public void installGitHub(GitHubApps.Sub app) { confirmGitHub(app); } // its release notes first
        @Override public void updateDotChanged() { showUpdateDot(); }
        @Override public void holdOk(long ms) { menuOkNotBefore = android.os.SystemClock.uptimeMillis() + ms; }
    });

    /** Glass's own adb (first-run setup, Settings › ADB Shell). */
    private final AdbShell adbShell = new AdbShell(this, new AdbShell.Host() {
        @Override public void notice(CharSequence text) { HomeActivity.this.notice(text); }
        @Override public void reloadApps() { loadApps(); }
    });

    /** A tile's Menu › More ›: Rename, Change Icon ›, Add to / Remove from Settings. */
    private final CustomizeMenus customizeMenus = new CustomizeMenus(this, new CustomizeMenus.Host() {
        @Override public void showTileMenu(List<MenuItem> items, Runnable back, int selectRow) {
            openMenu(focusedTileView(), items);
            menuBack = back;
            if (selectRow >= 0) {
                menuIdx = selectRow;
                updateMenuSelection();
            }
        }
        @Override public void reopenTileMenu() { tileMenu(true); }
        @Override public void notice(CharSequence text) { HomeActivity.this.notice(text); }
        @Override public void reloadApps() { loadApps(); }
        @Override public void background(Runnable work, Runnable done) {
            io.execute(() -> {
                work.run();
                main.post(done);
            });
        }
    });

    private boolean stopped = true;
    private static final float GLOW_SQUASH = 0.42f;
    /** Background picture / video, frosted glass and dock glow (Advanced Settings). */
    private Look look;
    private boolean safeModeReverted;
    private long loadedConfigStamp;
    private float density;
    private SharedPreferences prefs;
    private WifiManager wifiManager;
    private ConnectivityManager connectivity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final DecelerateInterpolator ease = new DecelerateInterpolator(1.8f);

    // ---------------------------------------------------------------- lifecycle

    /** Glass's own language (Settings › Language), English unless another was picked. */
    @Override
    protected void attachBaseContext(Context base) {
        Context wrapped = fixedLayout(Lang.wrap(base));
        // The clock's date and the A–Z order of the grid use the default locale: make it Glass's language too
        Locale.setDefault(wrapped.getResources().getConfiguration().getLocales().get(0));
        super.attachBaseContext(wrapped);
    }

    /** The screen the home view is laid out for, in dp; every screen shows it scaled to fit. */
    static final int LAYOUT_W_DP = 960, LAYOUT_H_DP = 540;

    /**
     * The home view is laid out in dp from the top for a 960 × 540 dp screen, which is what TVs report
     * (1080p and 4K at 320 dpi, 720p at 213). A TV with another density, or its Display size changed, had
     * the dock pushed off the bottom (a higher density) or everything small and high (a lower one). So the
     * density comes from the screen's own pixels: on a standard TV it is the one the TV already uses and
     * nothing changes; elsewhere the same layout shows, scaled. The system's font size still applies.
     */
    static Context fixedLayout(Context base) {
        android.util.DisplayMetrics m = base.getResources().getDisplayMetrics();
        android.content.res.Configuration c = new android.content.res.Configuration(base.getResources().getConfiguration());
        int dpi = layoutDpi(m.widthPixels, m.heightPixels);
        if (dpi <= 0 || dpi == c.densityDpi) return base;
        c.densityDpi = dpi;
        c.screenWidthDp = Math.round(m.widthPixels * 160f / dpi);
        c.screenHeightDp = Math.round(m.heightPixels * 160f / dpi);
        c.smallestScreenWidthDp = Math.min(c.screenWidthDp, c.screenHeightDp);
        return base.createConfigurationContext(c);
    }

    /** The density that fits LAYOUT_W_DP × LAYOUT_H_DP on a screen of this many pixels. */
    static int layoutDpi(int widthPx, int heightPx) {
        if (widthPx <= 0 || heightPx <= 0) return 0;
        return Math.round(160f * Math.min((float) widthPx / LAYOUT_W_DP, (float) heightPx / LAYOUT_H_DP));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Before anything reads the background: a crash loop after a phone-page change puts the defaults back
        safeModeReverted = SafeMode.onStart(getFilesDir(), System.currentTimeMillis());
        HomeButtonService.ensureRunning(this);
        AdbShell.allowListenerOnOldAndroid(this);
        HomeKeeper.start(this);
        setContentView(R.layout.activity_home);
        density = getResources().getDisplayMetrics().density;
        layoutConfig = new android.content.res.Configuration(getResources().getConfiguration());
        prefs = getSharedPreferences("focus", MODE_PRIVATE);
        wifiManager = getApplicationContext().getSystemService(WifiManager.class);
        connectivity = getSystemService(ConnectivityManager.class);

        root = findViewById(R.id.root);
        page = findViewById(R.id.page);
        band = findViewById(R.id.band);
        glow = findViewById(R.id.glow);
        highlight = findViewById(R.id.highlight);
        header = findViewById(R.id.header);
        clock = findViewById(R.id.clock);
        clockTextPx = clock.getTextSize(); // the layout's size: 100%
        dockTitle = findViewById(R.id.dockTitle);
        wifiIcon = findViewById(R.id.wifiIcon);
        bluetoothIcon = findViewById(R.id.bluetoothIcon);
        dockRow = findViewById(R.id.dockRow);
        grid = findViewById(R.id.grid);
        inputsMenu = findViewById(R.id.inputsMenu);
        wallpaper = findViewById(R.id.wallpaper);
        pillRow = findViewById(R.id.pills);
        timePill = findViewById(R.id.timePill);
        // The pill moves by its margins (in line with the dock, the corner, a wider time), so a frame on it
        // follows once it has been laid out where it now is, not where it was
        timePill.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((l != ol || t != ot || r != or || b != ob) && zone == TOP && barFolded && !menuOpen) moveHighlight();
        });
        timePillDot = findViewById(R.id.timePillDot);
        timePillClock = findViewById(R.id.timePillClock);
        timePillClock.setTypeface(Fonts.outfit(this, 400));
        timePillContent = findViewById(R.id.timePillContent);
        islandArt = findViewById(R.id.islandArt);
        islandTitle = findViewById(R.id.islandTitle);
        islandTitle.setTypeface(Fonts.outfit(this, 500));
        islandBars = findViewById(R.id.islandBars);
        islandArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(6));
            }
        });
        islandArt.setClipToOutline(true);
        pills = new View[] {findViewById(R.id.pillMedia), findViewById(R.id.pillWifi), findViewById(R.id.pillBluetooth),
                findViewById(R.id.pillShortcuts), findViewById(R.id.pillSettings), findViewById(R.id.pillQr)};
        mediaText = findViewById(R.id.mediaText);
        // The text is as wide as the song's title and artist need, up to this cap (see updateMedia)
        mediaCap = mediaText.getMaxWidth();
        mediaArt = findViewById(R.id.mediaArt);
        mediaPaused = findViewById(R.id.mediaPaused);
        moveHint = findViewById(R.id.moveHint);
        mediaArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(6));
            }
        });
        mediaArt.setClipToOutline(true);
        sessions = getSystemService(MediaSessionManager.class);

        clock.setTypeface(Fonts.outfit(this, 120));
        date = findViewById(R.id.date);
        date.setTypeface(Fonts.outfit(this, 300));
        // Weekday and date in Glass's language and that language's order ("Tuesday, 2 December", "12月2日 星期二")
        String datePattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM");
        // Chinese and Japanese run the weekday straight on ("12月2日星期三"): a space, as 繁體中文 has
        // (not inside the run of E's: "EEEE" split up shows the weekday twice, "週三 週三")
        datePattern = datePattern.replaceAll("([^\\sE,])(E+)$", "$1 $2");
        date.setFormat12Hour(datePattern);
        date.setFormat24Hour(datePattern);
        dockTitle.setTypeface(Fonts.outfit(this, 250));
        mediaText.setTypeface(Fonts.outfit(this, 400));

        glowDrawable = new GradientDrawable();
        glowDrawable.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowDrawable.setGradientRadius(480 * density);
        glowDrawable.setGradientCenter(0.5f, 0.5f);
        setGlowColors(glowColor);
        glow.setBackground(glowDrawable);
        glow.setScaleY(GLOW_SQUASH); // squash the circle into a wide ellipse behind the dock

        pageSpring = new SpringValue(240f, 0.92f, v -> {
            page.setTranslationY(-v);
            look.invalidateFrost(); // frosted panels show what's behind their new place
        });

        look = new Look(this, root, wallpaper, findViewById(R.id.videoHolder), findViewById(R.id.videoDim), glow);
        // Every glass is one material: one tint (frosted: the dark grey of basic glass, clear: black), thickest
        // on the menus (words on them), then the dock, thinnest on the small buttons
        look.addFrostPanel(band, 30, 0x40141417, 0x1FFFFFFF, 1, 0x26000000);
        look.addFrostPanel(inputsMenu, 20, 0x66141417, 0x33FFFFFF, 1, 0x59000000); // clear: a light tint, text gets a shadow
        for (View pill : pills) look.addFrostPanel(pill, 20, 0x26141417, 0x1FFFFFFF, 1, 0x1F000000);
        look.addFrostPanel(timePill, 20, 0x26141417, 0x1FFFFFFF, 1, 0x1F000000);
        highlight.setOnMoved(look::setLight); // the glass's rims catch the focus frame's light
        IntentFilter web = new IntentFilter(WebService.ACTION_STATE);
        web.addAction(WebService.ACTION_CHANGED);
        web.addAction(WebService.ACTION_DO);
        registerReceiver(webReceiver, web, WebService.PERMISSION, null); // only Glass Pro Launcher itself may send these
        startFrameMetrics();
        if (safeModeReverted) main.postDelayed(() -> notice(getString(R.string.notice_safe_mode)), 1200);

        adapter = new GridAdapter(grid);
        grid.setLayoutManager(new GridLayoutManager(this, columns));
        grid.setItemAnimator(null);
        grid.setHasFixedSize(true);
        grid.setAdapter(adapter);
        bandHeight0 = band.getLayoutParams().height;
        bandTop0 = ((ViewGroup.MarginLayoutParams) band.getLayoutParams()).topMargin;
        dockRowTop0 = ((ViewGroup.MarginLayoutParams) dockRow.getLayoutParams()).topMargin;
        dockTitleTop0 = ((ViewGroup.MarginLayoutParams) dockTitle.getLayoutParams()).topMargin;
        applyColumns(Advanced.load(getFilesDir()).dockApps, false); // before the apps first load

        // The Wi-Fi pill changes width with the network name: keep the highlight on it
        header.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> alignClock());
        clock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> alignClock()); // new minute, new width
        date.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> alignClock()); // new day, new width
        pillRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            pillRow.setPivotX(pillRow.getWidth()); // scaled about its top-right corner (see pillScale)
            pillRow.setPivotY(0);
            alignClock();
            if (zone == TOP) moveHighlight();
            updateHintBar(); // the caption under the Now Playing pill follows the pill's new left edge
        });
        // The compact dock scales about a point worked out from the layout: redo it when that moves
        View.OnLayoutChangeListener relayoutDock = (v, l, t, r, b, ol, ot, or, ob) -> layoutDock();
        page.addOnLayoutChangeListener(relayoutDock);
        dockTitle.addOnLayoutChangeListener(relayoutDock); // its margin follows the app name's first letter
        band.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { // compact clock lines up with it
            if (l != ol || r != or) main.post(() -> alignBar(false));
        });

        zone = prefs.getInt("zone", DOCK) == GRID ? GRID : DOCK;
        dockIdx = prefs.getInt("dockIdx", 0);
        topIdx = prefs.getInt("topIdx", 0);
        restoreGridPkg = prefs.getString("gridPkg", null);

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pkgFilter.addDataScheme("package");
        registerReceiver(packageReceiver, pkgFilter);

        loadApps();
        // Just installed: Glass gives itself its permissions (VPN request, then "Allow USB debugging?" on the TV)
        main.postDelayed(adbShell::setupOnFirstRun, 1500);
        handleUpdateFailed(getIntent());
    }

    @Override
    protected void onStart() {
        super.onStart();
        stopped = false;
        connectivity.registerDefaultNetworkCallback(networkCallback);
        updateWifi();
        IntentFilter bt = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        bt.addAction(BluetoothDevice.ACTION_ACL_CONNECTED); // the Bluetooth peek's dots follow devices coming and going
        bt.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        registerReceiver(bluetoothReceiver, bt);
        main.post(this::updatePeek);
        updateBluetooth();
        look.onStart();
        look.apply(false);
        applyDockStyle();
        if (dockAway) showDock(false); // back from an app: the dock is there to pick the next one
        // Back home (from an app, an install screen, a restart after an update): the focus frame straight onto
        // what has the focus, once everything is laid out, wherever it was left
        highlight.jumpNext();
        main.post(() -> {
            if (!menuOpen && !stopped) moveHighlight();
        });
        restartDockIdle();
        startMedia();
        main.removeCallbacks(markReady);
        main.postDelayed(markReady, READY_AFTER_MS);
        showTierNotice();
        if (configStamp() != loadedConfigStamp) loadApps(); // dock.txt / hidden.txt edited
        showUpdateDot();
        if (Updater.due(this)) checkForUpdate(false);
        else if (GitHubApps.due(this)) checkGitHub();
        String version = Updater.currentVersion(this), last = prefs.getString("lastVersion", null);
        if (!version.equals(last)) { // the first start after an update says so
            prefs.edit().putString("lastVersion", version).apply();
            if (last != null && ReleaseNotes.showAfterUpdate(this) && ReleaseNotes.whatsNew(this, version) != null) {
                prefs.edit().putString("whatsNewFor", version).apply(); // shown once the home screen has settled
            } else if (last != null) {
                main.postDelayed(() -> notice(getString(R.string.notice_updated_to, Updater.shown(version))), 600);
            }
        }
        main.removeCallbacks(showWhatsNew);
        if (prefs.getString("whatsNewFor", null) != null) main.postDelayed(showWhatsNew, WHATS_NEW_AFTER_MS);
    }

    // ---------------------------------------------------------------- updates (Settings › Updates)

    /** Asks GitHub in the background: quiet unless asked (Check now) or a new version turned up. */
    private void checkForUpdate(boolean asked) {
        if (asked) notice(getString(R.string.notice_update_checking));
        if (asked || GitHubApps.due(this)) checkGitHub(); // the apps followed on GitHub with it
        Context app = getApplicationContext();
        io.execute(() -> {
            Updater.Release known = Updater.available(app);
            Updater.Check result = Updater.check(app);
            main.post(() -> {
                showUpdateDot();
                Updater.Release update = Updater.available(this);
                boolean news = update != null && (known == null || !known.version.equals(update.version));
                if (result == Updater.Check.NEWER && update != null && (asked || news)) {
                    notice(getString(R.string.notice_update_available, Updater.shown(update.version)));
                } else if (asked) {
                    notice(result == Updater.Check.FAILED ? getString(R.string.notice_update_check_failed)
                            : getString(R.string.notice_update_latest, Updater.shown(Updater.currentVersion(this))));
                }
            });
        });
    }

    private void installUpdate(Updater.Release update) {
        notice(getString(R.string.notice_update_downloading, Updater.shown(update.version)));
        WebService.stop(this); // no phone mid-upload while the app is replaced
        Context app = getApplicationContext();
        io.execute(() -> {
            try {
                // Each step re-shows the notice, so it stays up for as long as the download runs
                Updater.install(app, update, percent -> main.post(() -> notice(percent < 0
                        ? getString(R.string.notice_update_downloading, Updater.shown(update.version))
                        : getString(R.string.notice_update_downloading_percent, Updater.shown(update.version), percent))));
                // the TV's confirm screen follows
            } catch (Exception e) {
                main.post(() -> notice(getString(R.string.notice_update_download_failed)));
            }
        });
    }

    // ---------------------------------------------------------------- GitHub apps (phone page › More)

    /** Asks GitHub about the followed apps in the background. A newer release says so once (and gets the Settings dot). */
    private void checkGitHub() {
        Context app = getApplicationContext();
        GitHubApps.net.execute(() -> {
            java.util.Set<String> before = new java.util.HashSet<>();
            for (GitHubApps.Sub s : GitHubApps.updates(app)) before.add(s.pkg + " " + s.tag);
            GitHubApps.checkAll(app);
            List<GitHubApps.Sub> now = GitHubApps.updates(app);
            main.post(() -> {
                showUpdateDot();
                for (GitHubApps.Sub s : now) {
                    if (before.contains(s.pkg + " " + s.tag)) continue;
                    notice(getString(R.string.notice_gh_available, GitHubApps.label(this, s.pkg), versionText(s)));
                    break; // one notice at a time: Settings lists them all
                }
            });
        });
    }

    private static String versionText(GitHubApps.Sub s) {
        return s.version != null ? s.version : s.tag;
    }

    // ---------------------------------------------------------------- release notes (the centred glass panel)

    /**
     * After Glass Pro Launcher updates: its CHANGELOG section for the new version, once, in the middle of the
     * screen. Waits for the home screen to settle (at boot, Fire OS 6's home keeper may still be bringing it to the
     * front), and for any menu, move or notice to finish. Settings › Updates turns it off.
     */
    private static final long WHATS_NEW_AFTER_MS = 3000, WHATS_NEW_RETRY_MS = 2000;
    private final Runnable showWhatsNew = new Runnable() {
        @Override public void run() {
            if (stopped) return; // onResume asks again
            String version = prefs.getString("whatsNewFor", null);
            if (version == null) return;
            if (menuOpen || moving || noticeShowing) {
                main.postDelayed(this, WHATS_NEW_RETRY_MS);
                return;
            }
            prefs.edit().remove("whatsNewFor").apply();
            String notes = ReleaseNotes.whatsNew(HomeActivity.this, version);
            if (notes == null) return;
            List<MenuItem> items = new ArrayList<>();
            items.add(MenuItem.title(getString(R.string.whats_new_title, Updater.shown(version))));
            items.add(MenuItem.paragraph(ReleaseNotes.render(HomeActivity.this, ReleaseNotes.parse(notes))));
            items.add(MenuItem.divider());
            int ok = items.size(); // focus starts on OK, so a stray press doesn't switch it off
            items.add(new MenuItem(getString(R.string.whats_new_ok), () -> {}));
            items.add(new MenuItem(getString(R.string.whats_new_never), () -> {
                ReleaseNotes.setShowAfterUpdate(HomeActivity.this, false); // back on from the phone page (More)
                notice(getString(R.string.notice_whats_new_off));
            }));
            openCentered(items, ok);
        }
    };

    /** The centred glass panel; selectRow is the row focus starts on. */
    private void openCentered(List<MenuItem> items, int selectRow) {
        centerNext = true;
        openMenu(pills[topIdx], items);
        menuIdx = selectRow;
        updateMenuSelection();
    }

    /**
     * Settings › "Update app to version": the release's notes from GitHub first, with Update and Not now (focus on
     * Not now, so a stray OK doesn't start a download).
     */
    private void confirmGitHub(GitHubApps.Sub app) {
        String name = GitHubApps.label(this, app.pkg), version = versionText(app);
        notice(getString(R.string.gh_notes_loading));
        io.execute(() -> {
            String body = GitHubApps.releaseNotes(app.repo, app.tag);
            main.post(() -> {
                if (stopped) return;
                if (noticeShowing) {
                    main.removeCallbacks(endNotice);
                    endNotice.run();
                }
                List<ReleaseNotes.Line> lines = ReleaseNotes.parse(body);
                List<MenuItem> items = new ArrayList<>();
                items.add(MenuItem.title(getString(R.string.gh_update_to, name, version)));
                items.add(MenuItem.caption(getString(R.string.gh_update_detail, app.repo)));
                items.add(MenuItem.paragraph(body == null ? getString(R.string.gh_notes_failed)
                        : lines.isEmpty() ? getString(R.string.gh_notes_none) : ReleaseNotes.render(this, lines)));
                items.add(MenuItem.divider());
                items.add(new MenuItem(getString(R.string.gh_notes_install), () -> installGitHub(app)));
                items.add(new MenuItem(getString(R.string.gh_notes_later), () -> {}));
                openCentered(items, items.size() - 1);
            });
        });
    }

    private void installGitHub(GitHubApps.Sub app) {
        String name = GitHubApps.label(this, app.pkg), version = versionText(app);
        notice(getString(R.string.notice_gh_downloading, name, version));
        Context context = getApplicationContext();
        GitHubApps.net.execute(() -> {
            try {
                // Each step re-shows the notice, so it stays up for as long as the download runs
                GitHubApps.install(context, app, percent -> main.post(() -> notice(percent < 0
                        ? getString(R.string.notice_gh_downloading, name, version)
                        : getString(R.string.notice_gh_downloading_percent, name, version, percent))));
            } catch (Exception e) {
                main.post(() -> notice(getString(R.string.notice_update_download_failed)));
            }
        });
    }

    /** The small blue dot on the Settings button while a newer Glass, or a newer release of a followed app, is waiting. */
    private void showUpdateDot() {
        boolean any = Updater.available(this) != null || !GitHubApps.updates(this).isEmpty();
        findViewById(R.id.updateDot).setVisibility(any ? View.VISIBLE : View.GONE);
        timePillDot.setVisibility(any ? View.VISIBLE : View.GONE); // compact clock, buttons folded away: on the time
    }

    /** A failed update install comes back here with why. True if the intent was that. */
    private boolean handleUpdateFailed(Intent intent) {
        String failed = intent.getStringExtra("updateFailed");
        if (failed == null) return false;
        intent.removeExtra("updateFailed");
        main.postDelayed(() -> notice(failed), 600);
        return true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopped = true;
        connectivity.unregisterNetworkCallback(networkCallback);
        unregisterReceiver(bluetoothReceiver);
        closeProfileProxies();
        stopMedia();
        look.onStop();
        main.removeCallbacks(dockIdle);
        main.removeCallbacks(foldIdle);
        // Compact clock: back home, the buttons are folded away and the focus on the dock
        // (an update's install screen, say), with no menu left hanging from a folded button and the
        // focus frame moved now: left where it was, it stayed between two buttons that had folded away
        if (compact && !barFolded) {
            main.removeCallbacks(dwellUnfold);
            if (menuOpen) {
                closeMenu();
                inputsMenu.animate().cancel();
                inputsMenu.setAlpha(0f);
                inputsMenu.setScaleX(1f);
                inputsMenu.setScaleY(1f);
                inputsMenu.setVisibility(View.GONE);
            }
            if (zone == TOP && !dockApps.isEmpty()) zone = DOCK;
            foldBar(false);
            highlight.animate().cancel();
            highlight.setAlpha(1f);
            highlight.jumpNext();
            applyFocus(false);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(showWhatsNew);
        main.removeCallbacks(okLongPress); // OK's release may never reach us now
        okHeld = false;
        okLongPressed = false;
        if (moving) finishMove(); // leaving mid-move keeps the tile where it is
        hidePeek();
        SharedPreferences.Editor e = prefs.edit()
                .putInt("zone", zone)
                .putInt("dockIdx", dockIdx)
                .putInt("topIdx", topIdx);
        if (gridIdx < gridApps.size()) e.putString("gridPkg", gridApps.get(gridIdx).packageName);
        e.apply();
        HomeCover.snapshot((android.view.ViewGroup) root, page, glow, wallpaper, findViewById(R.id.videoHolder)); // Fire OS 6: what covers Amazon's home after Home
    }

    @Override
    protected void onResume() {
        super.onResume();
        HomeCover.glassResumed();
        // Fire OS 6: HomeKeeper brings Glass back with moveToFront after Home, which never calls onNewIntent
        // (and from Glass itself, only pauses and resumes it). Only a fresh press: a stale one mustn't move it later.
        long pressed = homePressedAt;
        homePressedAt = 0;
        if (pressed != 0 && SystemClock.uptimeMillis() - pressed < 3000) focusDockStart(false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) HomeCover.glassFocused();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterReceiver(packageReceiver);
        unregisterReceiver(webReceiver);
        main.removeCallbacks(reloadApps); // a reload after shutdownNow would be rejected by io
        main.removeCallbacks(markReady);
        stopFrameMetrics();
        look.onDestroy();
        io.shutdownNow();
    }

    /** When HomeKeeper (Fire OS 6) last brought Glass back for Home (uptime): onResume then goes to the dock's first app. */
    static volatile long homePressedAt;

    /** Home pressed, from an app or already home: the focus goes to the dock's first app (or the first below it). */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (handleUpdateFailed(intent)) return;
        if (intent.getBooleanExtra("reload", false)) { // sent by configure.sh
            loadApps();
            look.apply(true);
            applyDockStyle();
            return;
        }
        homePressedAt = 0;
        focusDockStart(!stopped); // animated only while Glass is already on screen
    }

    /** Home pressed while the apps were (re)loading: onAppsLoaded puts the focus on the first app again. */
    private boolean homeStartPending;
    /** Apps being loaded: the dock may be about to change (dock.txt edited from the phone, say). */
    private int appsLoading;

    /** The focus onto the dock's first app; with an empty dock, onto the first app below it. */
    private void focusDockStart(boolean animate) {
        closeMenu();
        if (dockAway) showDock(animate);
        restartDockIdle();
        if (appsLoading > 0) homeStartPending = true;
        if (!dockApps.isEmpty()) {
            zone = DOCK;
            dockIdx = 0;
        } else if (!gridApps.isEmpty()) {
            zone = GRID;
            gridIdx = 0;
        } else { // apps not loaded yet
            homeStartPending = true;
            return;
        }
        if (!animate) highlight.jumpNext();
        applyFocus(animate);
    }

    // ---------------------------------------------------------------- apps

    private void loadApps() {
        appsLoading++;
        loadedConfigStamp = configStamp();
        Context app = Lang.wrap(getApplicationContext()); // tile names (Fire TV Home...) in Glass's language
        io.execute(() -> {
            AppLoader.Result result = AppLoader.load(app);
            main.post(() -> onAppsLoaded(result));
        });
    }

    private void onAppsLoaded(AppLoader.Result result) {
        String gridPkg = restoreGridPkg;
        if (gridPkg == null && gridIdx < gridApps.size()) gridPkg = gridApps.get(gridIdx).packageName;
        restoreGridPkg = null;

        // A dock made fuller on the phone: the first grid apps move up into the new places, once.
        // (A smaller one needs nothing here: AppLoader puts the apps past it first in the grid.)
        int applied = prefs.getInt("dockAppsApplied", Advanced.DOCK_APPS_MIN);
        // Saved even when nothing moved (a fresh install's dock is only defaults, not a file), so
        // making the dock smaller again later puts exactly these apps first in the grid
        if (columns > applied) {
            while (result.dock.size() < columns && !result.grid.isEmpty()) result.dock.add(result.grid.remove(0));
            AppLoader.writeList(this, "dock.txt", result.dock);
            AppLoader.writeList(this, "order.txt", result.grid);
            loadedConfigStamp = configStamp(); // our own write, no reload needed
        }
        if (columns != applied) prefs.edit().putInt("dockAppsApplied", columns).apply();

        dockApps.clear();
        dockApps.addAll(result.dock);
        bindDock();
        gridApps = result.grid;
        adapter.setApps(gridApps);

        dockIdx = clamp(dockIdx, 0, dockApps.size() - 1);
        int found = -1;
        for (int i = 0; gridPkg != null && i < gridApps.size(); i++) {
            if (gridApps.get(i).packageName.equals(gridPkg)) found = i;
        }
        gridIdx = clamp(found >= 0 ? found : gridIdx, 0, gridApps.size() - 1);
        if (appsLoading > 0) appsLoading--;
        if (homeStartPending && appsLoading == 0) { // Home came first: the first app, in the dock or else below it
            homeStartPending = false;
            dockIdx = 0;
            gridIdx = 0;
            zone = dockApps.isEmpty() && !gridApps.isEmpty() ? GRID : DOCK;
        }
        if (zone == GRID && gridApps.isEmpty()) zone = DOCK;
        if (zone == DOCK && dockApps.isEmpty()) zone = TOP;

        // Place the highlight only once the new tiles have real positions
        afterLayout(() -> applyFocus(false));
    }

    private void bindDock() {
        dockRow.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (AppInfo app : dockApps) {
            View cell = inflater.inflate(R.layout.item_tile, dockRow, false);
            if (cellScale != 1f) {
                Tiles.size(cell, cellScale, false);
                // An equal share of the row: the same column edges the grid below uses
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) cell.getLayoutParams();
                lp.width = Math.round(dockRow.getLayoutParams().width / (float) columns);
                cell.setLayoutParams(lp);
            }
            Tiles.bind(cell, app);
            // The big title above the dock already names the focused app; a second label under it competed
            cell.findViewById(R.id.label).setVisibility(View.GONE);
            dockRow.addView(cell);
        }
    }

    /**
     * One app install or update sends several broadcasts (REMOVED + ADDED + REPLACED, often CHANGED),
     * and Fire OS updates apps in batches: wait for the burst to settle, then reload once.
     */
    private static final long PACKAGE_SETTLE_MS = 1_000L;
    private final Runnable reloadApps = this::loadApps;
    private final Runnable refreshUpdateDot = this::showUpdateDot;

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            main.removeCallbacks(reloadApps);
            main.postDelayed(reloadApps, PACKAGE_SETTLE_MS);
            // An app followed on GitHub may now be up to date (or gone): the Settings dot follows
            main.removeCallbacks(refreshUpdateDot);
            main.postDelayed(refreshUpdateDot, PACKAGE_SETTLE_MS);
        }
    };

    // ---------------------------------------------------------------- keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (skipKey(event)) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            lastKeyAt = android.os.SystemClock.uptimeMillis();
            look.noteKey();
            restartDockIdle();
            if (dockAway) {
                showDock(true);
                // The first press only brings the dock back: nothing opens or moves by surprise
                if (handles(key)) return true;
            }
        }
        if (!handles(key)) return super.dispatchKeyEvent(event);
        if (isOk(key) && (okHeld || okLongPressed)) {
            // OK pressed on a tile: a short press opens the app on release, a long press opens its menu
            if (event.getAction() == KeyEvent.ACTION_UP) {
                main.removeCallbacks(okLongPress);
                boolean shortPress = okHeld;
                okHeld = false;
                okLongPressed = false;
                if (shortPress && !menuOpen && !moving) activate();
            }
            return true; // the held key's repeats must not pick a row in the menu it just opened
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (menuOpen) {
            menuKey(key);
            return true;
        }
        if (moving) {
            moveKey(key);
            return true;
        }
        if (barFolded && zone == TOP && key != KeyEvent.KEYCODE_DPAD_DOWN && key != KeyEvent.KEYCODE_BACK
                && key != KeyEvent.KEYCODE_MENU) {
            // On the time pill (compact clock): OK, Left or Right open the buttons now, without the rest;
            // Left lands on the first, OK and Right on the last (QR), with the pill on either side
            if (event.getRepeatCount() == 0 && key != KeyEvent.KEYCODE_DPAD_UP) {
                openBar(key == KeyEvent.KEYCODE_DPAD_LEFT ? firstPill() : pills.length - 1);
            }
            return true;
        }
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: left(); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: right(); break;
            case KeyEvent.KEYCODE_DPAD_UP: up(); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: down(); break;
            case KeyEvent.KEYCODE_BACK: back(); break;
            case KeyEvent.KEYCODE_MENU: menuKey(); break;
            default:
                if (event.getRepeatCount() != 0) break;
                if (zone == TOP) { activate(); break; } // pills act at once
                okHeld = true;
                main.postDelayed(okLongPress, ViewConfiguration.getLongPressTimeout());
                break;
        }
        return true;
    }

    /** OK is down on a tile and hasn't become a long press yet. */
    private boolean okHeld;
    /** OK was held long enough to open the tile's menu; swallow it until released. */
    private boolean okLongPressed;
    private final Runnable okLongPress = () -> {
        if (!okHeld) return;
        okHeld = false;
        okLongPressed = true;
        if (!menuOpen && !moving) menuKey();
    };

    private static boolean isOk(int key) {
        return key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_NUMPAD_ENTER || key == KeyEvent.KEYCODE_BUTTON_A;
    }

    private static boolean handles(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
                return true;
            default:
                return false;
        }
    }

    private void left() {
        if (zone == TOP && topIdx > firstPill()) topIdx--;
        else if (zone == DOCK && dockIdx > 0) dockIdx--;
        else if (zone == GRID && gridIdx % columns > 0) gridIdx--;
        else { nudge(-1, 0); return; }
        applyFocus(true);
    }

    private void right() {
        if (zone == TOP && topIdx < pills.length - 1) topIdx++;
        else if (zone == DOCK && dockIdx < dockApps.size() - 1) dockIdx++;
        else if (zone == GRID && gridIdx % columns < columns - 1 && gridIdx + 1 < gridApps.size()) gridIdx++;
        else { nudge(1, 0); return; }
        applyFocus(true);
    }

    /** A blocked arrow press bumps the focused item a little, so the press visibly registered. */
    private void nudge(int dx, int dy) {
        View v = zone == TOP ? pills[topIdx] : focusedTileView();
        v.animate().cancel();
        v.animate().translationX(dp(8) * dx).translationY(dp(8) * dy).setDuration(70)
                .withEndAction(() -> v.animate().translationX(0).translationY(0).setDuration(160).start())
                .start();
    }

    private void up() {
        if (zone == TOP) { nudge(0, -1); return; }
        if (zone == DOCK) {
            zone = TOP;
        } else if (gridIdx >= columns) {
            gridIdx -= columns;
        } else if (!dockApps.isEmpty()) {
            zone = DOCK;
            dockIdx = Math.min(gridIdx % columns, dockApps.size() - 1);
        } else {
            zone = TOP;
        }
        applyFocus(true);
    }

    private void down() {
        if (zone == TOP && !dockApps.isEmpty()) {
            zone = DOCK;
        } else if ((zone == TOP || zone == DOCK) && !gridApps.isEmpty()) {
            gridIdx = Math.min(zone == DOCK ? dockIdx : 0, gridApps.size() - 1);
            zone = GRID;
        } else if (zone == GRID && gridIdx / columns < (gridApps.size() - 1) / columns) {
            // One row down; a short last row catches the focus on its last tile
            gridIdx = Math.min(gridIdx + columns, gridApps.size() - 1);
        } else {
            nudge(0, 1);
            return;
        }
        applyFocus(true);
    }

    private void back() {
        if (zone == DOCK || dockApps.isEmpty()) return;
        zone = DOCK;
        applyFocus(true);
    }

    private void activate() {
        if (zone == TOP) {
            if (topIdx == PILL_MEDIA) openMediaApp();
            else if (topIdx == PILL_WIFI) launch(new Intent(Settings.ACTION_WIFI_SETTINGS));
            else if (topIdx == PILL_BLUETOOTH) openBluetoothSettings();
            else if (topIdx == PILL_SHORTCUTS) settingsMenus.openShortcuts();
            else if (topIdx == PILL_QR) openQrPanel();
            else settingsMenus.open();
        } else {
            AppInfo app = focusedApp();
            if (app != null && app.packageName.equals(AppLoader.ORIGINAL_HOME)) openOriginalHome();
            else if (app != null) launch(app.launchIntent);
        }
    }

    /** Menu › Hide: the tile leaves the dock/grid (the app stays installed); Settings › Hidden apps restores it. */
    private void hideFocused() {
        AppInfo app = focusedApp();
        if (app == null) return;
        AppLoader.hide(this, app.packageName);
        notice(getString(R.string.notice_hidden, app.label));
        loadApps(); // focus stays on the same position, now the next tile
    }

    /** The "Original Home" tile: the TV's own home screen (Amazon's on a Fire TV); Home comes back. */
    private void openOriginalHome() {
        if (!HomeButtonService.visitOriginalHome(this)) notice(getString(R.string.notice_original_home_missing));
    }

    /** Menu (☰): Settings opens its menu (on Now Playing it does nothing: OK opens the app), a tile gets App Info / Move / Hide / More ›. */
    private void menuKey() {
        tileMenu(false);
    }

    /** selectMore: start on More › (Back from it). */
    private void tileMenu(boolean selectMore) {
        if (zone == TOP) {
            if (topIdx == PILL_SHORTCUTS) settingsMenus.openShortcuts();
            else if (topIdx == PILL_SETTINGS) settingsMenus.open();
            else if (topIdx == PILL_QR) openQrPanel();
            return;
        }
        AppInfo app = focusedApp();
        if (app == null) return;
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(app.label)); // which app this menu is for
        if (app.packageName.equals(AppLoader.ORIGINAL_HOME)) {
            items.add(new MenuItem(getString(R.string.original_home_info), null));
        }
        items.add(MenuItem.divider());
        // Glass's own shortcut tiles aren't real apps, so they have no info page
        if (!AppLoader.isShortcut(app.packageName)) items.add(new MenuItem(getString(R.string.menu_app_info), this::openAppInfo));
        items.add(new MenuItem(getString(R.string.menu_move), this::startMove));
        items.add(new MenuItem(getString(R.string.menu_hide), this::hideFocused));
        int moreRow = items.size();
        items.add(new MenuItem(getString(R.string.menu_more), () -> customizeMenus.openMore(app)));
        openMenu(focusedTileView(), items);
        if (selectMore) {
            menuIdx = moreRow;
            updateMenuSelection();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AdbShell.VPN_REQUEST) adbShell.onVpnResult(resultCode == RESULT_OK);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == CustomizeMenus.PERMISSION_REQUEST) {
            customizeMenus.onPermissionResult(results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED);
        }
    }

    /** That app's system info page (force stop, clear cache...). */
    private void openAppInfo() {
        AppInfo app = focusedApp();
        if (app == null) return;
        launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", app.packageName, null)));
    }

    private AppInfo focusedApp() {
        if (zone == DOCK && dockIdx < dockApps.size()) return dockApps.get(dockIdx);
        if (zone == GRID && gridIdx < gridApps.size()) return gridApps.get(gridIdx);
        return null;
    }

    /** Every screen Glass opens (the Wi-Fi pill's Network page among them) is one the user asked for. */
    @Override
    public void startActivity(Intent intent, android.os.Bundle options) {
        HomeButtonService.glassOpened();
        super.startActivity(intent, options);
    }

    private void launch(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            notice(getString(R.string.notice_cant_open));
        }
    }

    // ---------------------------------------------------------------- focus visuals

    /** Where the focus was at the last applyFocus: crossing between the top bar, the dock and the apps pops the frame. */
    private int focusZoneBefore = -1;

    private void applyFocus(boolean animate) {
        boolean crossed = focusZoneBefore >= 0 && focusZoneBefore != zone; // top bar, dock, apps
        focusZoneBefore = zone;
        if (animate && crossed) highlight.pop(0.6f);
        // Compact clock: resting on the time pill opens the buttons out of it (OK, Left or Right at once)
        main.removeCallbacks(dwellUnfold);
        if (barFolded && zone == TOP) main.postDelayed(dwellUnfold, UNFOLD_DWELL_MS);
        main.post(this::updatePeek); // after this pass has placed everything the peek hangs from
        for (int i = 0; i < dockRow.getChildCount(); i++) {
            Tiles.setFocused(dockRow.getChildAt(i), zone == DOCK && i == dockIdx, animate);
        }
        adapter.setFocused(zone == GRID ? gridIdx : RecyclerView.NO_POSITION);
        // Pills don't grow on focus (growing crowded the neighbours and the right margin); the
        // highlight's bright rim marks them instead, the same as tiles
        for (int i = 0; i < pills.length; i++) {
            pills[i].setAlpha(zone == TOP && i != topIdx ? 0.6f : 1f);
        }
        boolean onMedia = zone == TOP && !barFolded && topIdx == PILL_MEDIA;
        if (onMedia && !mediaFocused) mediaText.runOnce(); // landing on Now Playing: a long name slides once
        mediaFocused = onMedia;

        // Down from the dock slides the whole page up; deeper rows scroll the grid itself.
        // While moving a tile in the dock, the page stays up too, so the first grid row (where a
        // swapped-out dock app lands) stays in view instead of the screen jumping.
        float pageTarget = 0;
        int scrollTarget = 0;
        if (zone == GRID || (moving && zone == DOCK && !gridApps.isEmpty())) {
            int row = zone == GRID ? gridIdx / columns : 0;
            if (row == 0) {
                pageTarget = band.getTop() - dp(30);
            } else {
                pageTarget = grid.getTop() - dp(20);
                scrollTarget = clamp((row - 1) * rowHeight(), 0, maxGridScroll());
            }
        }
        if (animate) pageSpring.animateTo(pageTarget); else pageSpring.snapTo(pageTarget);
        // At rest the grid is hidden (its first row would otherwise be cropped by the screen edge);
        // it fades in as the page slides up
        boolean gridShown = zone == GRID || moving;
        grid.animate().alpha(gridShown ? 1f : 0f).setDuration(animate ? 220 : 0).start();
        gridScrollTarget = scrollTarget;
        int dy = scrollTarget - gridScrollOffset();
        if (dy != 0) {
            if (animate) grid.smoothScrollBy(0, dy, ease, 420);
            else grid.scrollBy(0, dy);
        }

        updateDockSize(animate); // compact on the home view, full size over the grid
        updateDockTitle(animate);
        moveHighlight();
        updateHintBar();
    }

    private void moveHighlight() {
        float l, t, w, h;
        if (zone == TOP && barFolded) { // compact clock: the time pill, before the buttons open out of it
            float pad = dp(4);
            w = timePill.getWidth() + 2 * pad;
            h = timePill.getHeight() + 2 * pad;
            highlight.moveTo(timePill.getLeft() - pad, timePill.getTop() - pad, w, h, h / 2f);
            return;
        }
        if (zone == TOP) {
            View p = pills[topIdx];
            float s = pillScale, pad = dp(4);
            w = p.getWidth() * s + 2 * pad;
            h = p.getHeight() * s + 2 * pad;
            l = pillX(pillRow.getLeft() + p.getLeft() + p.getWidth() / 2f) - w / 2f;
            t = pillY(pillRow.getTop() + p.getTop() + p.getHeight() / 2f) - h / 2f;
            highlight.moveTo(l, t, w, h, h / 2f);
            return;
        }
        float tileW = Math.round(dp(180) * cellScale), tileH = Math.round(dp(101) * cellScale); // as Tiles.size rounds them
        if (zone == DOCK) {
            if (dockIdx >= dockRow.getChildCount()) return;
            View cell = dockRow.getChildAt(dockIdx);
            View tile = cell.findViewById(R.id.tile);
            l = dockRow.getLeft() + cell.getLeft() + tile.getLeft();
            t = dockRow.getTop() + cell.getTop() + tile.getTop();
        } else {
            // Computed from the grid geometry and the scroll target, so the highlight
            // heads straight for the final spot while the grid is still scrolling
            int col = gridIdx % columns, row = gridIdx / columns;
            l = grid.getLeft() + grid.getPaddingLeft() + col * (grid.getWidth() - grid.getPaddingLeft() - grid.getPaddingRight()) / (float) columns
                    + Math.round(dp(12) * cellScale);
            t = grid.getTop() + grid.getPaddingTop() + row * rowHeight() - gridScrollTarget + Math.round(dp(10) * cellScale);
        }
        float s = Tiles.FOCUS_SCALE, pad = dp(6);
        // The compact dock is drawn scaled: the frame follows the tile to where it shows
        float k = zone == DOCK ? dockScale : 1f;
        float cx = l + tileW / 2f, cy = t + tileH / 2f;
        if (zone == DOCK) {
            cx = dockX(cx);
            cy = dockY(cy);
        }
        w = (tileW * s + 2 * pad) * k;
        h = (tileH * s + 2 * pad) * k;
        highlight.moveTo(cx - w / 2f, cy - h / 2f, w, h, (dp(14) * cellScale * s + pad) * k);
    }

    /**
     * The dock's app name: shown only while the focus is in the dock; it fades out as the focus goes up to the
     * top bar (as under a menu) or down the page. Hidden while
     * moving (the page is scrolled up then and it would be cut off at the top), and under any menu (a top-bar
     * one reaches down to the dock's glass; an app's opens over the name).
     */
    private float dockTitleAlpha() {
        return moving || dockAway || titleUnderMenu ? 0f : zone == DOCK ? 1f : 0f;
    }

    /** A menu (or a Wi-Fi / Bluetooth peek) is open: the dock's app name has faded out under it. */
    private boolean titleUnderMenu;
    private ObjectAnimator titleFade;
    /** The name back once a menu has closed, unless the next one opens meanwhile (Settings › Language). */
    private final Runnable titleBack = () -> setTitleUnderMenu(false);

    private void setTitleUnderMenu(boolean under) {
        main.removeCallbacks(titleBack);
        if (titleUnderMenu == under) return;
        titleUnderMenu = under;
        if (titleFade != null) titleFade.cancel();
        dockTitle.animate().cancel();
        dockTitle.setTranslationX(0);
        titleFade = ObjectAnimator.ofFloat(dockTitle, View.ALPHA, dockTitle.getAlpha(), dockTitleAlpha());
        titleFade.setDuration(under ? 180 : 250); // out with the menu's pop, back as the dock comes back from idle
        titleFade.setInterpolator(ease);
        titleFade.addUpdateListener(a -> look.invalidateFrost()); // frosted glass over where it was
        titleFade.start();
    }

    private void updateDockTitle(boolean animate) {
        float alpha = dockTitleAlpha();
        if (titleFade != null) titleFade.cancel();
        glow.animate().alpha(dockAway ? 0f : zone == DOCK ? 1f : 0.5f).setDuration(animate ? 300 : 0).start();
        if (dockApps.isEmpty()) {
            dockTitle.setText("");
            return;
        }
        AppInfo app = dockApps.get(dockIdx);
        dockTitle.animate().cancel();
        if (!app.label.contentEquals(dockTitle.getText())) {
            dockTitle.setText(app.label);
            alignDockTitle();
            if (animate) {
                dockTitle.setAlpha(0f);
                dockTitle.setTranslationX(dp(10));
            }
            animateGlow(app.glowColor, animate);
        }
        if (animate) {
            dockTitle.animate().alpha(alpha).translationX(0).setDuration(260).setInterpolator(ease).start();
        } else {
            dockTitle.setAlpha(alpha);
            dockTitle.setTranslationX(0);
        }
    }

    /**
     * Puts the title's first letter on the dock's first tile edge: a font leaves a little room
     * before each letter (more for some, like "B"), which would push the title right of the tiles.
     */
    private void alignDockTitle() {
        CharSequence text = dockTitle.getText();
        int left = 0;
        if (text.length() > 0) {
            Rect ink = new Rect();
            dockTitle.getPaint().getTextBounds(text.toString(), 0, Math.min(text.length(), 1), ink);
            left = ink.left;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) dockTitle.getLayoutParams();
        int start = Math.round(dp(84)) - left;
        if (lp.getMarginStart() != start) {
            lp.setMarginStart(start);
            dockTitle.setLayoutParams(lp);
        }
    }

    private void animateGlow(int color, boolean animate) {
        if (glowAnimator != null) glowAnimator.cancel();
        if (!animate) {
            glowColor = color;
            setGlowColors(color);
            return;
        }
        glowAnimator = ValueAnimator.ofArgb(glowColor, color);
        glowAnimator.setDuration(500);
        glowAnimator.addUpdateListener(a -> {
            glowColor = (int) a.getAnimatedValue();
            setGlowColors(glowColor);
        });
        glowAnimator.start();
    }

    private void setGlowColors(int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        glowDrawable.setColors(new int[] {Color.argb(120, r, g, b), Color.argb(46, r, g, b), Color.argb(0, r, g, b)});
    }

    // ---------------------------------------------------------------- dropdown menu

    /** A small glass dropdown under (or, near the bottom, over) the given view. */
    private void openMenu(View anchor, List<MenuItem> items) {
        openMenu(anchor, items, false);
    }

    /**
     * peek: shown while focus rests on a pill (Wi-Fi, Bluetooth) and gone when it leaves; it takes no
     * keys, so the arrows and OK still act on the pill.
     */
    private void openMenu(View anchor, List<MenuItem> items, boolean peek) {
        // A button's menu: show the button (a centred panel, like What's new, belongs to none)
        if (barFolded && anchor.getParent() == pillRow && !centerNext) unfoldBar();
        // Any menu (a top-bar button's reaches down to the dock's glass; an app's opens right over the name):
        // the app name above the dock fades out from under it
        setTitleUnderMenu(true);
        menuEntries = items;
        menuOkNotBefore = 0; // a new menu takes OK at once, unless its opener says otherwise (holdOk)
        menuFrameIdx = -1; // its frame pops in with the menu, not on its own
        menuBack = null;
        boolean center = centerNext;
        centerNext = false;
        boolean refresh = menuRefresh && menuOpen && inputsMenu.getVisibility() == View.VISIBLE;
        menuRefresh = false;
        qrOpen = false; // openQrPanel sets it again for its own menu
        if (noticeShowing) { // a confirmation still on screen would sit on top of the menu
            main.removeCallbacks(endNotice);
            endNotice.run();
        }
        inputsMenu.removeAllViews();
        inputsMenu.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT; // as tall as it needs (fitMenu may cap it)
        menuOffset = 0;
        // Menus keep the layout's 220dp minimum; a status peek is only as wide as its text
        inputsMenu.setMinimumWidth(peek ? 0 : (int) dp(220));
        inputsMenu.getLayoutParams().width = ViewGroup.LayoutParams.WRAP_CONTENT;
        LayoutInflater inflater = LayoutInflater.from(this);
        menuIdx = -1;
        scrollIdx = -1;
        scrollView = null;
        scrollHint = null;
        boolean panel = false;
        for (MenuItem item : items) panel |= item.picture != null;
        // The QR panel: the code on the left and the words beside it, so the panel is wide and low, and the code
        // as big as fits between its button and the dock (QR_MIN_DP at the least), whatever the screen
        menuRows.clear();
        menuColumn = null;
        inputsMenu.setOrientation(LinearLayout.VERTICAL);
        int qrSide = 0;
        float qrRoom = 0;
        if (panel && !center) {
            inputsMenu.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            menuColumn = column;
            int[] at = new int[2], in = new int[2];
            anchor.getLocationInWindow(at);
            root.getLocationInWindow(in);
            float scale = anchor.getParent() == pillRow ? pillScale : 1f;
            float top = at[1] - in[1] + anchor.getHeight() * anchor.getScaleY() * scale + dp(12);
            qrRoom = dockTop() - dp(16) - top; // the whole panel, padding and all, fits in this
            float room = qrRoom - inputsMenu.getPaddingTop() - inputsMenu.getPaddingBottom() - dp(12);
            qrSide = (int) Math.max(dp(QR_MIN_DP), Math.min(dp(QR_DP), room));
        }
        panel |= center;
        for (int i = 0; i < items.size(); i++) {
            MenuItem item = items.get(i);
            if (item.label == null) { // divider
                View line = new View(this);
                line.setBackgroundColor(0x66FFFFFF);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) dp(1));
                lp.setMargins((int) dp(12), (int) dp(6), (int) dp(12), (int) dp(6));
                menuAdd(line, lp);
                continue;
            }
            if (item.picture != null) { // the QR code: square, sharp (no filtering), padded by its own white quiet zone
                ImageView pic = new ImageView(this);
                android.graphics.drawable.BitmapDrawable d = new android.graphics.drawable.BitmapDrawable(getResources(), item.picture);
                d.setFilterBitmap(false);
                pic.setImageDrawable(d);
                pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
                pic.setContentDescription(item.label);
                int px = item.picture.getWidth(); // whole screen pixels per module: every square the same size
                int side = Math.max(px, (qrSide > 0 ? qrSide : (int) dp(QR_DP)) / px * px);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
                lp.gravity = Gravity.CENTER_HORIZONTAL;
                lp.setMargins((int) dp(12), (int) dp(6), (int) dp(12), (int) dp(6));
                if (menuColumn != null) lp.gravity = Gravity.CENTER_VERTICAL; // QR panel: the code left of the words
                inputsMenu.addView(pic, lp);
                menuRows.add(pic);
                continue;
            }
            TextView row = (TextView) inflater.inflate(R.layout.item_input, inputsMenu, false);
            row.setTypeface(Fonts.outfit(this, item.action == null ? 300 : 400));
            if (look.clear() || look.frost()) row.setShadowLayer(dp(4), 0, dp(1), 0xB3000000); // see-through or light frosted menu: keep the words readable
            if (item.title) {
                row.setTypeface(Fonts.outfit(this, 500));
                row.setTextSize(22);
            } else if (item.paragraph) {
                row.setTextSize(15);
                row.setLineSpacing(dp(3), 1f);
                if (!panel) { // a note under a settings menu: wraps instead of stretching the menu off the screen
                    row.setSingleLine(false);
                    row.setMaxWidth((int) dp(NOTE_DP));
                    row.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    row.setPadding(row.getPaddingLeft(), (int) dp(6), row.getPaddingRight(), (int) dp(10));
                    row.setTextColor(0xB3FFFFFF);
                }
            }
            if (item.caption) {
                row.setTypeface(Fonts.outfit(this, 500));
                row.setTextSize(17);
                row.getLayoutParams().height = (int) dp(30);
            } else if (item.option) {
                // Choices share a check-mark gutter: the current one starts with "✓  ", the others are
                // indented by that width, so all the labels line up
                boolean checked = item.label.charAt(0) == '✓';
                float check = checked ? 0 : row.getPaint().measureText("✓  ");
                row.setPadding((int) (row.getPaddingLeft() + check), row.getPaddingTop(),
                        row.getPaddingRight(), row.getPaddingBottom());
            }
            if (item.detail != null) {
                SpannableStringBuilder text = new SpannableStringBuilder(item.label).append('\n');
                int start = text.length();
                text.append(item.detail);
                text.setSpan(new RelativeSizeSpan(0.95f), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setSpan(new ForegroundColorSpan(0xD9FFFFFF), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setSingleLine(false);
                row.setMaxLines(2);
                row.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                row.setPadding(row.getPaddingLeft(), (int) dp(8), row.getPaddingRight(), (int) dp(8));
                row.setText(text);
            } else {
                row.setText(item.label);
            }
            if (item.endIcon != null) {
                item.endIcon.setBounds(0, 0, item.endIcon.getIntrinsicWidth(), item.endIcon.getIntrinsicHeight());
                row.setCompoundDrawables(null, null, item.endIcon, null);
                row.setCompoundDrawablePadding((int) dp(16));
            }
            if (item.icon != null) { // a preview before the label, no wider than a 16:9 tile
                int h = (int) dp(30);
                int w = Math.min((int) dp(54), Math.max(1, h * item.icon.getIntrinsicWidth() / Math.max(1, item.icon.getIntrinsicHeight())));
                item.icon.setBounds(0, 0, w, h);
                row.setCompoundDrawables(item.icon, null, null, null);
                row.setCompoundDrawablePadding((int) dp(12));
            }
            if (panel) { // a fixed-width panel (the QR code's): long lines wrap instead of being cut off
                row.setSingleLine(false);
                row.setMaxLines(4);
                row.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                row.setMinHeight((int) dp(item.caption ? 30 : 42));
                row.setPadding(row.getPaddingLeft(), (int) dp(item.caption ? 4 : 8), row.getPaddingRight(), (int) dp(item.caption ? 4 : 8));
                if (item.paragraph) { // release notes: as many lines as fit on the screen; longer ones scroll
                    int max = Math.max(4, (int) ((root.getHeight() - dp(CENTER_CHROME_DP)) / row.getLineHeight()));
                    row.setMaxLines(Integer.MAX_VALUE);
                    int width = (int) dp(CENTER_PANEL_DP) - inputsMenu.getPaddingLeft() - inputsMenu.getPaddingRight()
                            - row.getPaddingLeft() - row.getPaddingRight();
                    CharSequence text = row.getText();
                    android.text.StaticLayout layout = android.text.StaticLayout.Builder
                            .obtain(text, 0, text.length(), row.getPaint(), Math.max(1, width))
                            .setLineSpacing(row.getLineSpacingExtra(), row.getLineSpacingMultiplier()).build();
                    if (layout.getLineCount() > max) {
                        // Up from the buttons selects the text; Up and Down then scroll it. A "↓" and a faded
                        // bottom edge say there's more
                        int textTop = row.getPaddingTop(), textBottom = row.getPaddingBottom();
                        row.setPadding(row.getPaddingLeft(), 0, row.getPaddingRight(), (int) dp(8));
                        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
                        scroll.setFocusable(false);
                        scroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                        scroll.setVerticalScrollBarEnabled(false);
                        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
                        scroll.setVerticalFadingEdgeEnabled(true);
                        scroll.setFadingEdgeLength((int) dp(48));
                        scroll.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        // The "↓" sits in its own strip under the text, so it never covers a word
                        LinearLayout box = new LinearLayout(this);
                        box.setOrientation(LinearLayout.VERTICAL);
                        box.setPadding(0, textTop, 0, 0);
                        box.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                (int) (max * row.getLineHeight() + dp(8))));
                        TextView more = new TextView(this);
                        more.setText("↓");
                        more.setTextSize(18);
                        more.setTextColor(0xCCFFFFFF);
                        more.setTypeface(Fonts.outfit(this, 500));
                        more.setGravity(Gravity.CENTER_HORIZONTAL);
                        more.setPadding(0, 0, 0, Math.max(0, textBottom - (int) dp(6)));
                        box.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        scrollIdx = i;
                        scrollView = scroll;
                        scrollHint = more;
                        menuAdd(box, null);
                        continue;
                    }
                }
            }
            if (item.action != null && menuIdx < 0) menuIdx = i; // status lines and captions aren't selectable
            menuAdd(row, null);
        }
        if (menuColumn != null) { // the words, right of the code
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) dp(QR_TEXT_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_VERTICAL;
            inputsMenu.addView(menuColumn, lp);
        }
        updateMenuSelection();

        inputsMenu.measure(panel && menuColumn == null ?View.MeasureSpec.makeMeasureSpec((int) dp(center ? CENTER_PANEL_DP : QR_PANEL_DP), View.MeasureSpec.EXACTLY)
                : View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        if (menuColumn != null) fitQrPanel(anchor, qrRoom);
        // Lock the width to the content: a divider (a plain View) would otherwise stretch the menu
        // across the whole screen in the real layout pass
        inputsMenu.getLayoutParams().width = inputsMenu.getMeasuredWidth();
        int[] a = new int[2], r = new int[2];
        anchor.getLocationInWindow(a);
        root.getLocationInWindow(r);
        float x = a[0] - r[0];
        // Under a top-bar pill the menu hangs from the pill's right edge; under a tile, its left
        float inBar = anchor.getParent() == pillRow ? pillScale : 1f; // the top bar is drawn smaller with a small clock
        // (from its left edge, with the time pill on the left)
        if (zone == TOP && !barLeft()) x += anchor.getWidth() * anchor.getScaleX() * inBar - inputsMenu.getMeasuredWidth();
        x = Math.max(dp(24), Math.min(x, root.getWidth() - inputsMenu.getMeasuredWidth() - dp(24)));
        int menuW = inputsMenu.getMeasuredWidth(), menuH = inputsMenu.getMeasuredHeight();
        float anchorX = a[0] - r[0], anchorY = a[1] - r[1];
        float inDock = anchor.getParent() == dockRow ? dockScale : inBar; // the compact dock is drawn smaller
        float anchorW = anchor.getWidth() * anchor.getScaleX() * inDock, anchorH = anchor.getHeight() * anchor.getScaleY() * inDock;
        float y = anchorY + anchorH + dp(12);
        // What's new, release notes: the home screen behind fades out, so the panel (clear glass most of all)
        // sits on the background alone instead of over the clock and the tiles
        showPage(!center);
        if (center) { // the middle of the screen
            x = (root.getWidth() - menuW) / 2f;
            y = (root.getHeight() - menuH) / 2f;
        } else if (panel) {
            // The QR panel stays under its pill, nudged up as far as it needs to fit on screen
            y = Math.max(dp(16), Math.min(y, root.getHeight() - menuH - dp(16)));
        } else if (anchor.getParent() == pillRow) {
            // A top-bar button's menu hangs under it and never reaches down over the dock (it used to move up
            // over the other buttons, and down over the tiles, which with clear glass mixed with its words):
            // what doesn't fit scrolls as the selection moves
            int room = (int) (dockTop() - dp(16) - y);
            if (menuH > room) fitMenu(Math.max(room, (int) dp(140)));
        } else if (y + menuH > root.getHeight() - dp(16)) {
            y = anchorY - menuH - dp(12);
            if (y < dp(16)) {
                // Fits neither under nor over the tile (a long tile menu on a middle row): beside it,
                // on whichever side has room, kept on screen
                float right = anchorX + anchorW + dp(4);
                x = right + menuW <= root.getWidth() - dp(24) ? right : Math.max(dp(24), anchorX - menuW + dp(8));
                y = Math.max(dp(16), Math.min(anchorY, root.getHeight() - menuH - dp(16)));
            }
        }
        inputsMenu.setX(x);
        if (refresh || (peek && peekPill == topIdx && inputsMenu.getVisibility() == View.VISIBLE)) {
            // The same peek with fresh numbers (signal, a device connecting): no fade, no flicker
            inputsMenu.animate().cancel();
            inputsMenu.setY(y);
            inputsMenu.setAlpha(1f);
        } else if (peek) { // Wi-Fi, Bluetooth: the same bounce, gentler, as focus only rests on the button
            popMenu(x, y, false, inputsMenu.getVisibility() == View.VISIBLE && inputsMenu.getAlpha() > 0.5f, true);
        } else {
            // From one menu to the next (OK has just begun closing the last one): still on screen
            popMenu(x, y, center, inputsMenu.getVisibility() == View.VISIBLE && inputsMenu.getAlpha() > 0.5f, false);
        }
        look.invalidateFrost();
        peekPill = peek ? topIdx : -1;
        if (peek) return;
        menuOpen = true;
        // One focus at a time: the item that opened the menu fades its highlight while the menu is up
        if (highlightIn != null) highlightIn.cancel(); // not back in over the menu after a quick unfold
        highlight.animate().alpha(0f).setDuration(150).start();
        updateHintBar();
    }

    /** How long focus must rest on the Wi-Fi / Bluetooth pill before its peek is looked up and shown. */
    private static final long PEEK_DWELL_MS = 500;
    /** The pill waiting out PEEK_DWELL_MS, or -1. */
    private int pendingPeek = -1;
    /** Not before this (uptime): the time pill is still opening into the buttons. */
    private long peekNotBefore;
    private final Runnable showPendingPeek = () -> {
        int pill = pendingPeek;
        pendingPeek = -1;
        if (pill != wantedPeek()) return; // focus moved on meanwhile
        long wait = peekNotBefore - android.os.SystemClock.uptimeMillis();
        if (wait > 0) { // the buttons are still popping out of the time pill (compact clock)
            pendingPeek = pill;
            main.postDelayed(this::retryPeek, wait);
            return;
        }
        if (pill == PILL_WIFI) showNetworkPeek();
        else if (pill == PILL_BLUETOOTH) showBluetoothPeek();
    };

    private void retryPeek() {
        showPendingPeek.run();
    }

    private int wantedPeek() {
        return !menuOpen && !moving && !stopped && zone == TOP && !barFolded
                && (topIdx == PILL_WIFI || topIdx == PILL_BLUETOOTH) ? topIdx : -1;
    }

    /**
     * Focus rests on the Wi-Fi or Bluetooth pill for PEEK_DWELL_MS: its status peek shows; focus
     * leaving takes it away at once. Passing over a pill looks nothing up.
     */
    private void updatePeek() {
        int want = wantedPeek();
        if (want != pendingPeek) {
            main.removeCallbacks(showPendingPeek);
            pendingPeek = -1;
        }
        if (want == peekPill) return;
        if (peekPill >= 0) hidePeek(); // the other pill's peek, or none wanted
        if (want >= 0 && pendingPeek != want) {
            pendingPeek = want;
            main.postDelayed(showPendingPeek, PEEK_DWELL_MS);
        }
    }

    private void hidePeek() {
        main.removeCallbacks(showPendingPeek);
        pendingPeek = -1;
        if (peekPill < 0) return;
        peekPill = -1;
        if (menuOpen) return;
        main.postDelayed(titleBack, TITLE_BACK_MS);
        inputsMenu.animate().alpha(0f).setDuration(120)
                .withEndAction(() -> { if (peekPill < 0 && !menuOpen) inputsMenu.setVisibility(View.GONE); }).start();
    }

    /** Fades the home screen (clock, top bar, dock, grid) out behind the centred panel, or back in. */
    private void showPage(boolean show) {
        float to = show ? 1f : 0f;
        page.animate().cancel();
        if (page.getAlpha() != to) page.animate().alpha(to).setDuration(180).setInterpolator(ease).start();
    }

    /**
     * A menu pops out of what opened it with the compact clock's bounce: from small at the button's corner (the
     * middle, for a centred panel) it swells past its size and wobbles to rest like jelly. Going from one menu to
     * the next (Settings › Language) it only gives a little wobble in place. Wi-Fi and Bluetooth (gentle): a smaller
     * swell, as they appear while the focus merely rests on the button.
     */
    private void popMenu(float x, float y, boolean center, boolean switching, boolean gentle) {
        View m = inputsMenu;
        m.animate().cancel();
        if (menuPop != null) menuPop.cancel();
        m.setY(y);
        m.setVisibility(View.VISIBLE);
        boolean fromRight = zone == TOP && !center && !barLeft(); // top-bar menus hang from the button's right edge (left, on the left)
        // The corner it grows from, from its size as laid out now: until the next layout the view still has the
        // last menu's size, and a corner placed by that made a small peek slide in sideways
        Runnable pivot = () -> {
            int w = m.getWidth() > 0 ? m.getWidth() : m.getMeasuredWidth();
            int h = m.getHeight() > 0 ? m.getHeight() : m.getMeasuredHeight();
            m.setPivotX(center ? w / 2f : fromRight ? w : 0f);
            m.setPivotY(center ? h / 2f : 0f);
        };
        pivot.run();
        float from = switching ? 0.94f : gentle ? 0.82f : center ? 0.8f : 0.55f;
        AnimatorSet set = new AnimatorSet();
        ObjectAnimator grow = ObjectAnimator.ofPropertyValuesHolder(m,
                prop(View.SCALE_X, from, 1f), prop(View.SCALE_Y, from, 1f));
        grow.setDuration(switching || gentle ? 420 : 620);
        grow.setInterpolator(JELLY);
        grow.addUpdateListener(a -> {
            pivot.run();
            look.invalidateFrost(); // frosted glass shows the background at its new size
        });
        if (switching) {
            m.setAlpha(1f);
            set.play(grow);
        } else {
            m.setAlpha(0f);
            ObjectAnimator fade = ObjectAnimator.ofFloat(m, View.ALPHA, 0f, 1f);
            fade.setDuration(140);
            set.playTogether(grow, fade);
        }
        menuPop = set;
        set.start();
    }

    private AnimatorSet menuPop;
    /** How long after a menu closes the dock's app name comes back: an action opening the next menu comes first. */
    private static final long TITLE_BACK_MS = 120;

    private void closeMenu() {
        if (!menuOpen) return;
        menuOpen = false;
        qrOpen = false;
        showPage(true);
        main.removeCallbacks(titleBack);
        if (titleUnderMenu) main.postDelayed(titleBack, TITLE_BACK_MS);
        highlight.animate().alpha(1f).setDuration(150).start();
        updateHintBar();
        if (menuPop != null) menuPop.cancel();
        // Back into its button: a quick shrink as it fades
        inputsMenu.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(140)
                .setInterpolator(new AccelerateInterpolator(1.5f))
                .setUpdateListener(anim -> look.invalidateFrost())
                .withEndAction(() -> {
                    inputsMenu.setVisibility(View.GONE);
                    inputsMenu.setScaleX(1f);
                    inputsMenu.setScaleY(1f);
                }).start();
    }

    /** Release notes too long for the panel: their row (selectable, scrolls), the text and its "↓", else -1 / null. */
    private int scrollIdx = -1;
    private android.widget.ScrollView scrollView;
    private View scrollHint;
    /** How far one Up / Down scrolls the notes, in lines. */
    private static final int SCROLL_LINES = 4;

    private boolean selectable(int i) {
        return menuEntries.get(i).action != null || i == scrollIdx;
    }

    /** Scrolls the release notes by lines (negative: up). Returns false when already at that end. */
    private boolean scrollNotes(int lines) {
        android.widget.ScrollView s = scrollView;
        if (s == null || s.getChildCount() == 0) return false;
        TextView t = (TextView) s.getChildAt(0);
        int max = Math.max(0, t.getHeight() - s.getHeight());
        int from = s.getScrollY();
        int to = Math.max(0, Math.min(max, from + lines * t.getLineHeight()));
        if (to == from) return false;
        s.smoothScrollTo(0, to);
        if (scrollHint != null) scrollHint.setVisibility(to >= max ? View.INVISIBLE : View.VISIBLE);
        return true;
    }

    /** Lines in one page of the notes, for OK on them. */
    private int notesPage() {
        TextView t = (TextView) scrollView.getChildAt(0);
        return Math.max(1, scrollView.getHeight() / Math.max(1, t.getLineHeight()) - 1);
    }

    private void menuKey(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP: // status lines (no action) are skipped
                if (menuIdx == scrollIdx && menuIdx >= 0) {
                    scrollNotes(-SCROLL_LINES);
                    break;
                }
                for (int i = menuIdx - 1; i >= 0; i--) if (selectable(i)) { menuIdx = i; break; }
                updateMenuSelection();
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (menuIdx == scrollIdx && menuIdx >= 0 && scrollNotes(SCROLL_LINES)) break; // at the end: on to the buttons
                for (int i = menuIdx + 1; i < menuEntries.size(); i++) if (selectable(i)) { menuIdx = i; break; }
                updateMenuSelection();
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (android.os.SystemClock.uptimeMillis() < menuOkNotBefore) break; // just opened (Hidden Apps)
                if (menuIdx == scrollIdx && menuIdx >= 0) { // OK on the notes: a page further down
                    scrollNotes(notesPage());
                    break;
                }
                closeMenu();
                if (menuIdx < 0) break; // a status-only menu (Wi-Fi, Bluetooth): nothing to run
                menuEntries.get(menuIdx).action.run();
                break;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (menuBack != null) {
                    menuBack.run(); // a submenu: up one level
                    break;
                }
                closeMenu();
                break;
            default: // Right, Menu close it
                closeMenu();
        }
    }

    private void updateMenuSelection() {
        boolean moved = menuIdx != menuFrameIdx && menuFrameIdx >= 0;
        menuFrameIdx = menuIdx;
        for (int i = 0; i < menuRows.size(); i++) {
            View child = menuRows.get(i);
            if (!(child instanceof TextView) && i != scrollIdx) continue; // dividers keep their own colour
            if (i != menuIdx) {
                child.setBackground(null);
                continue;
            }
            PopFrame frame = new PopFrame(getDrawable(R.drawable.menu_row_selected));
            child.setBackground(frame);
            if (moved) frame.pop(child, 0.8f);
        }
        keepSelectionInView();
    }

    /** The row the menu's frame was last drawn on (-1: a menu just opened, its frame pops with the menu). */
    private int menuFrameIdx = -1;

    /** A menu row's glass frame that pops in like the focus frame: from a little smaller, with a jelly wobble. */
    private static final class PopFrame extends android.graphics.drawable.DrawableWrapper {
        private float scale = 1f;

        PopFrame(android.graphics.drawable.Drawable d) { super(d); }

        void pop(View row, float from) {
            ValueAnimator a = ValueAnimator.ofFloat(from, 1f);
            a.setDuration(420);
            a.setInterpolator(JELLY);
            a.addUpdateListener(v -> { scale = (float) v.getAnimatedValue(); row.invalidate(); });
            a.start();
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            int save = canvas.save();
            canvas.scale(scale, scale, b.exactCenterX(), b.exactCenterY());
            super.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /** The open menu's views, one per item (in the QR panel the code sits apart from the words' column). */
    private final List<View> menuRows = new ArrayList<>();
    /** The QR panel's column of words, right of the code; null in other menus. */
    private LinearLayout menuColumn;

    /**
     * The QR panel is still taller than the room above the dock (a language with long words, a large font
     * size). First the words get a wider column, so they wrap to fewer lines, but the panel never reaches
     * over the big clock and date; then the code gets smaller, down to QR_FLOOR_DP, still a whole number of
     * pixels per square so it stays sharp; last the panel's words get smaller, down to the standard font
     * size, where every language fits.
     */
    private void fitQrPanel(View anchor, float room) {
        LinearLayout column = menuColumn;
        int[] at = new int[2], in = new int[2];
        anchor.getLocationInWindow(at);
        root.getLocationInWindow(in);
        float scale = anchor.getParent() == pillRow ? pillScale : 1f;
        float right = at[0] - in[0] + anchor.getWidth() * anchor.getScaleX() * scale; // the panel ends here
        float left = dp(24); // and may start here: right of the clock and date, when they show
        if (barLeft()) { // the time pill on the left: the panel starts at the button and may reach the right margin
            left = at[0] - in[0];
            right = root.getWidth() - dp(24);
        }
        if (header.getVisibility() == View.VISIBLE && header.getAlpha() > 0) {
            for (View v : new View[] {clock, date}) {
                android.graphics.Rect r = new android.graphics.Rect();
                if (v.getVisibility() == View.VISIBLE && v.getGlobalVisibleRect(r)) left = Math.max(left, r.right - in[0] + dp(24));
            }
        }
        float maxWidth = Math.max(0, right - left);
        for (int w = QR_TEXT_DP + 40; inputsMenu.getMeasuredHeight() > room && w <= QR_TEXT_MAX_DP; w += 40) {
            int was = column.getLayoutParams().width;
            column.getLayoutParams().width = (int) dp(w);
            remeasureMenu();
            if (inputsMenu.getMeasuredWidth() > maxWidth) { // over the clock: back to the last width that wasn't
                column.getLayoutParams().width = was;
                remeasureMenu();
                break;
            }
        }
        View code = inputsMenu.getChildAt(0);
        if (code instanceof ImageView && inputsMenu.getMeasuredHeight() > room) {
            android.graphics.drawable.Drawable d = ((ImageView) code).getDrawable();
            int px = d instanceof android.graphics.drawable.BitmapDrawable // squares in the code: one bitmap pixel each
                    ? Math.max(1, ((android.graphics.drawable.BitmapDrawable) d).getBitmap().getWidth()) : 1;
            ViewGroup.LayoutParams lp = code.getLayoutParams();
            int over = (int) Math.ceil(inputsMenu.getMeasuredHeight() - room);
            int side = Math.max((int) dp(QR_FLOOR_DP), lp.height - over) / px * px;
            lp.width = lp.height = Math.max(px, side);
            remeasureMenu();
        }
        // The words, smaller step by step, no smaller than at the standard font size
        float floor = 1f / Math.max(1f, getResources().getConfiguration().fontScale);
        List<TextView> words = new ArrayList<>();
        for (int i = 0; i < column.getChildCount(); i++) {
            if (column.getChildAt(i) instanceof TextView) words.add((TextView) column.getChildAt(i));
        }
        float[] sizes = new float[words.size()];
        for (int i = 0; i < sizes.length; i++) sizes[i] = words.get(i).getTextSize();
        for (float k = 0.95f; inputsMenu.getMeasuredHeight() > room && k >= floor - 0.001f; k -= 0.05f) {
            for (int i = 0; i < sizes.length; i++) words.get(i).setTextSize(TypedValue.COMPLEX_UNIT_PX, sizes[i] * k);
            remeasureMenu();
        }
    }

    private void remeasureMenu() {
        inputsMenu.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
    }

    private void menuAdd(View v, ViewGroup.LayoutParams lp) {
        ViewGroup into = menuColumn != null ? menuColumn : inputsMenu;
        if (lp != null) into.addView(v, lp);
        else into.addView(v);
        menuRows.add(v);
    }

    /** How far a capped menu (fitMenu) is scrolled, in pixels. */
    private int menuOffset;

    /**
     * Where the dock's glass starts, in root coordinates: as far as a top-bar menu reaches (the dock's app name
     * above it fades out while the menu is open, see setTitleUnderMenu).
     */
    private float dockTop() {
        int[] at = new int[2], r = new int[2];
        root.getLocationInWindow(r);
        band.getLocationInWindow(at);
        return at[1] - r[1];
    }

    /**
     * Caps the open menu at the given height. Every row keeps the height it measured (so the capped
     * menu doesn't squeeze them), and the rows slide inside the menu's padding, which clips them.
     */
    private void fitMenu(int height) {
        for (int i = 0; i < inputsMenu.getChildCount(); i++) {
            View c = inputsMenu.getChildAt(i);
            c.getLayoutParams().height = c.getMeasuredHeight();
        }
        inputsMenu.getLayoutParams().height = cutMidRow(height);
        inputsMenu.requestLayout();
        keepSelectionInView();
    }

    /**
     * A capped menu's height, no taller than the room given, ending through the middle of a row's first line of
     * text: cut cleanly between two rows, or between a row's name and its description, nothing said there was
     * more below. When the room doesn't reach that far into the next row, the row above is cut instead.
     */
    private int cutMidRow(int height) {
        int pad = inputsMenu.getPaddingTop() + inputsMenu.getPaddingBottom();
        int window = height - pad, minRow = (int) dp(20); // dividers and other thin lines don't count as rows
        List<int[]> rows = new ArrayList<>(); // top of each row (from the menu's content top), where to cut it
        int y = 0;
        for (int i = 0; i < inputsMenu.getChildCount(); i++) {
            View c = inputsMenu.getChildAt(i);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) c.getLayoutParams();
            int h = Math.max(0, c.getLayoutParams().height);
            if (h >= minRow) rows.add(new int[] {y + lp.topMargin, y + lp.topMargin + firstLineMiddle(c, h), h});
            y += lp.topMargin + h + lp.bottomMargin;
        }
        if (y <= window) return height; // it all fits
        int next = 0; // the first row that doesn't fit whole
        while (next < rows.size() && rows.get(next)[0] + rows.get(next)[2] <= window) next++;
        if (next >= rows.size()) return height;
        if (rows.get(next)[1] <= window) return pad + rows.get(next)[1];
        if (next < 2) return height; // only the first row above it: keep it whole
        return pad + rows.get(next - 1)[1];
    }

    /** How far down a menu row the middle of its first line of text is (half its height for anything else). */
    private static int firstLineMiddle(View row, int height) {
        if (row instanceof TextView && ((TextView) row).getLayout() != null) {
            android.text.Layout l = ((TextView) row).getLayout();
            // getTotalPaddingTop: with the text centred in a taller row, where it really starts
            return ((TextView) row).getTotalPaddingTop() + (l.getLineTop(0) + l.getLineBottom(0)) / 2;
        }
        return height / 2;
    }

    /** How far up from a menu row's bottom the middle of its last line of text is. */
    private static int lastLineMiddle(View row, int height) {
        if (row instanceof TextView && ((TextView) row).getLayout() != null) {
            android.text.Layout l = ((TextView) row).getLayout();
            int last = l.getLineCount() - 1;
            return height - (((TextView) row).getTotalPaddingTop() + (l.getLineTop(last) + l.getLineBottom(last)) / 2);
        }
        return height / 2;
    }

    /** In a capped menu, scrolls so the selected row shows whole (the first one: from the top, with what's above it). */
    private void keepSelectionInView() {
        int window = inputsMenu.getLayoutParams().height;
        if (window <= 0 || menuIdx < 0 || menuIdx >= inputsMenu.getChildCount()) return;
        window -= inputsMenu.getPaddingTop() + inputsMenu.getPaddingBottom();
        int top = 0, bottom = 0, total = 0, first = -1;
        int prevH = 0, nextH = 0, minRow = (int) dp(20); // how much of the rows either side shows (not dividers)
        for (int i = 0; i < inputsMenu.getChildCount(); i++) {
            View c = inputsMenu.getChildAt(i);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) c.getLayoutParams();
            int h = Math.max(0, c.getLayoutParams().height);
            if (i == menuIdx) {
                top = total;
                bottom = total + lp.topMargin + h + lp.bottomMargin;
            } else if (h >= minRow) {
                if (i < menuIdx) prevH = lastLineMiddle(c, h);
                else if (nextH == 0) nextH = firstLineMiddle(c, h);
            }
            if (first < 0 && i < menuEntries.size() && selectable(i)) first = i;
            total += lp.topMargin + h + lp.bottomMargin;
        }
        // The row beyond it stays in view to the middle of its nearest line of text: a sign of more that way
        int peekAbove = prevH, peekBelow = nextH;
        int offset = menuOffset;
        if (menuIdx == first) offset = 0;
        else if (top - peekAbove < offset) offset = top - peekAbove;
        else if (bottom + peekBelow > offset + window) offset = bottom + peekBelow - window;
        offset = Math.max(0, Math.min(offset, total - window));
        if (offset == menuOffset) return;
        menuOffset = offset;
        for (int i = 0; i < inputsMenu.getChildCount(); i++) {
            View c = inputsMenu.getChildAt(i);
            c.animate().translationY(-offset).setDuration(140).setInterpolator(ease).start();
        }
    }

    private View focusedTileView() {
        View cell = null;
        if (zone == DOCK && dockIdx < dockRow.getChildCount()) cell = dockRow.getChildAt(dockIdx);
        else if (zone == GRID && grid.getLayoutManager() != null) cell = grid.getLayoutManager().findViewByPosition(gridIdx);
        return cell != null ? cell : pills[topIdx]; // the whole cell, so the menu clears the app's name
    }

    // ---------------------------------------------------------------- dock size, idle fade, clear glass (Advanced Settings)

    /**
     * A smaller dock is also drawn lower, by up to MAX_DROP_DP (reached at 75%). Smaller than that it
     * drops no further, so its bottom edge stays where the 75% dock was tested: clear of the TV's overscan edge.
     */
    private static final float MAX_DROP_DP = 14f, FULL_DROP_AT = 0.75f;

    /** The dock's size on the home view, 0.6 to 1 (the phone page's Dock size). */
    private float homeDockScale = 1f;
    /** Where the dock is heading (the focus frame aims for this) and what is drawn right now. */
    private float dockScale = 1f, dockDrop = 0f, shownScale = 1f, shownDrop = 0f;
    private ValueAnimator dockAnimator;
    private boolean hideDockWhenIdle;
    /** How long without a key press before the dock fades away (the phone page's Fade after). */
    private long dockIdleMs = Advanced.FADE_DEFAULT * 1000L;
    /** The clock and date fade away with the dock (the phone page's Clock and date). */
    private boolean fadeClock;
    /** The dock has faded away; the next key brings it back. */
    private boolean dockAway;
    private final Runnable dockIdle = new Runnable() {
        @Override public void run() {
            if (!hideDockWhenIdle || stopped || dockAway || dockApps.isEmpty()) return;
            if (menuOpen || moving) {
                // A menu or the QR panel is up (often while the phone page is in use): try again later
                main.postDelayed(this, dockIdleMs);
                return;
            }
            // From the dock or the top bar; not from the app grid, where the page is scrolled up to browse
            if (zone != GRID) hideDock();
        }
    };

    /** Reads the dock size, idle fade and glass style, and applies them. */
    private void applyDockStyle() {
        Advanced adv = Advanced.load(getFilesDir());
        if (adv.dockApps != columns) applyColumns(adv.dockApps, true);
        float wanted = adv.dockSize / 100f;
        if (homeDockScale != wanted) {
            homeDockScale = wanted;
            updateDockSize(false);
            moveHighlight();
        }
        hideDockWhenIdle = adv.hideWhenIdle();
        dockIdleMs = adv.fadeSeconds * 1000L;
        if (fadeClock != adv.fadeClock) {
            fadeClock = adv.fadeClock;
            if (dockAway) header.animate().alpha(fadeClock ? 0f : 1f).setDuration(400).setInterpolator(ease).start();
        }
        if (!hideDockWhenIdle && dockAway) showDock(true);
        foldIdleMs = adv.foldSeconds * 1000L;
        alignDock = adv.alignDock;
        pillLeft = adv.pillLeft;
        setCompact(adv.compact);
        alignBar(false); // the dock size or the clock style may have changed
        restartDockIdle();

        // Clock and date size: only the time's text size changes. alignClock (run on the new layout)
        // measures the digits again, so they stay level with the top buttons and on the same left
        // edge, and the date, scaled to the time's width, follows
        float clockScale = adv.clockSize / 100f;
        float clockPx = clockTextPx * clockScale;
        if (clock.getTextSize() != clockPx) clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, clockPx);
        float bar = compact ? 1f : 1f - (1f - clockScale) / 2f; // compact: no big clock to match
        if (bar != pillScale) {
            pillScale = bar;
            pillRow.setPivotX(pillRow.getWidth());
            pillRow.setPivotY(0);
            pillRow.setScaleX(bar);
            pillRow.setScaleY(bar);
            if (zone == TOP) moveHighlight();
            updateHintBar();
        }

        // Clear glass: the panels hardly dim the background, so text and the focus frame get a shadow
        boolean clear = look.clear();
        highlight.setShaded(clear);
        highlight.setLiquid(look.glassExtras()); // mid and high: the frame is glass like the panels
        for (TextView text : new TextView[] {dockTitle, clock, date, timePillClock, islandTitle}) {
            float k = text == clock ? clockScale : text == timePillClock || text == islandTitle ? 0.5f : 1; // a smaller clock, a smaller shadow (the date is scaled as a view)
            if (clear) text.setShadowLayer(dp(6) * k, 0, dp(1) * k, 0x99000000); // drawn past the text's box: header and page don't clip children
            else text.setShadowLayer(0, 0, 0, 0);
        }
    }

    /**
     * Apps in the dock and in each grid row. The row stays as wide as 4 standard cells, so the cells
     * shrink by 4 / n and keep their shape. The glass band keeps its width and its bottom edge (where
     * the compact dock scales from, the glow sits and the grid starts below) and gets shorter by as
     * much as the tiles did; the app name above moves down with the band's top, so every gap stays.
     * reload: the dock is refilled for the new count (the first time, the apps aren't loaded yet).
     */
    private void applyColumns(int n, boolean reload) {
        columns = n;
        cellScale = (float) Advanced.DOCK_APPS_MIN / n;
        ((GridLayoutManager) grid.getLayoutManager()).setSpanCount(n);
        adapter.setCellScale(cellScale);
        grid.setAdapter(null); // drop cells of the old size, including recycled ones
        grid.getRecycledViewPool().clear();
        grid.setAdapter(adapter);

        int shorter = Math.round(dp(101) * (1f - cellScale)); // how much shorter a tile is
        ViewGroup.MarginLayoutParams b = (ViewGroup.MarginLayoutParams) band.getLayoutParams();
        b.height = bandHeight0 - shorter;
        b.topMargin = bandTop0 + shorter;
        band.setLayoutParams(b);
        // Tiles sit as far below the band's top as before: the row moves down with it, less the
        // smaller gap above a tile inside its cell
        ViewGroup.MarginLayoutParams r = (ViewGroup.MarginLayoutParams) dockRow.getLayoutParams();
        r.height = Tiles.cellHeight(getResources().getDisplayMetrics().density, cellScale);
        r.topMargin = dockRowTop0 + shorter + Math.round(dp(10) * (1f - cellScale));
        dockRow.setLayoutParams(r);
        ViewGroup.MarginLayoutParams d = (ViewGroup.MarginLayoutParams) dockTitle.getLayoutParams();
        d.topMargin = dockTitleTop0 + shorter;
        dockTitle.setLayoutParams(d);
        if (!reload) return;
        bindDock();
        loadApps(); // refills the dock (a fuller one takes the first grid apps; see onAppsLoaded)
        afterLayout(() -> {
            layoutDock();
            applyFocus(false);
        });
    }

    /** Where a point of the top bar (in its parent's coordinates) shows once the bar is scaled (pillScale). */
    private float pillX(float x) {
        return pillRow.getRight() - (pillRow.getRight() - x) * pillScale;
    }

    private float pillY(float y) {
        return pillRow.getTop() + (y - pillRow.getTop()) * pillScale;
    }

    /** Where a point of the dock (in page coordinates) shows once the dock is scaled and lowered. */
    private float dockX(float x) {
        float cx = page.getWidth() / 2f;
        return cx + (x - cx) * dockScale;
    }

    private float dockY(float y) {
        return dockY(y, dockScale, dockDrop);
    }

    private float dockY(float y, float scale, float drop) {
        float bottom = band.getBottom();
        return bottom + (y - bottom) * scale + drop;
    }

    /**
     * The compact dock is only small on the home view. Down into the grid (or carrying a tile)
     * the page slides up under the dock, so it grows back to full size there: a small dock over
     * full-size grid tiles looked out of place, and its lowered edge crowded the first row.
     */
    private void updateDockSize(boolean animate) {
        boolean small = homeDockScale < 1f && zone != GRID && !moving;
        float scale = small ? homeDockScale : 1f;
        float drop = small ? dp(MAX_DROP_DP) * Math.min(1f, (1f - scale) / (1f - FULL_DROP_AT)) : 0f;
        if (scale == dockScale && drop == dockDrop && dockAnimator == null) {
            if (shownScale != scale || shownDrop != drop) { // not drawn yet (first layout)
                shownScale = scale;
                shownDrop = drop;
                layoutDock();
            }
            return;
        }
        dockScale = scale;
        dockDrop = drop;
        if (dockAnimator != null) dockAnimator.cancel();
        dockAnimator = null;
        if (!animate) {
            shownScale = scale;
            shownDrop = drop;
            layoutDock();
            return;
        }
        float fromScale = shownScale, fromDrop = shownDrop;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(320);
        a.setInterpolator(ease);
        a.addUpdateListener(v -> {
            float f = (float) v.getAnimatedValue();
            shownScale = fromScale + (scale - fromScale) * f;
            shownDrop = fromDrop + (drop - fromDrop) * f;
            layoutDock();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator anim) {
                if (dockAnimator == anim) dockAnimator = null;
            }
        });
        dockAnimator = a;
        a.start();
    }

    /** Draws the dock (glass band, tiles, app name, glow) at its current size, scaled about the middle of its bottom edge. */
    private void layoutDock() {
        if (page.getWidth() == 0) return;
        float cx = page.getWidth() / 2f, bottom = band.getBottom();
        for (View v : new View[] {band, dockRow, dockTitle}) {
            v.setPivotX(cx - v.getLeft());
            v.setPivotY(bottom - v.getTop());
            v.setScaleX(shownScale);
            v.setScaleY(shownScale);
            v.setTranslationY(shownDrop);
        }
        // The glow is a circle squashed into an ellipse about its own centre: move that centre with the dock
        float centre = glow.getTop() + glow.getHeight() / 2f;
        glow.setScaleX(shownScale);
        glow.setScaleY(GLOW_SQUASH * shownScale);
        glow.setTranslationY(dockY(centre, shownScale, shownDrop) - centre);
        look.invalidateFrost();
    }

    private void restartDockIdle() {
        main.removeCallbacks(dockIdle);
        if (hideDockWhenIdle && !stopped) main.postDelayed(dockIdle, dockIdleMs);
        main.removeCallbacks(foldIdle);
        if (compact && !barFolded && !stopped) main.postDelayed(foldIdle, foldIdleMs);
    }

    /** The dock, its name, glow, focus frame and the top-bar buttons fade out; the clock and date too if set. */
    private void hideDock() {
        dockAway = true;
        look.setPanelsHidden(true); // no live blur while nothing frosted shows
        alignBar(true); // compact clock: the time pill slides into the corner
        hidePeek(); // a Wi-Fi / Bluetooth status peek goes with the focus frame
        mediaText.hold(); // a long song name slides when the buttons are back, not while they fade
        // The top bar as it shows now: its buttons, or folded into the time pill (compact clock), which, like
        // the big clock, goes only if the clock is set to fade too
        View bar = barFolded ? (fadeClock ? timePill : null) : pillRow;
        View time = compact ? null : fadeClock ? header : null;
        for (View v : new View[] {band, dockRow, dockTitle, highlight, glow, bar, time}) {
            if (v == null) continue;
            v.animate().cancel();
            v.animate().alpha(0f).setDuration(700).setInterpolator(ease).start();
        }
    }

    private void showDock(boolean animate) {
        dockAway = false;
        look.setPanelsHidden(false);
        alignBar(animate);
        for (View v : new View[] {band, dockRow, highlight, barFolded ? timePill : pillRow, header}) {
            v.animate().cancel();
            if (animate) v.animate().alpha(1f).setDuration(250).setInterpolator(ease).start();
            else v.setAlpha(1f);
        }
        updateDockTitle(animate); // the name and the glow come back at their usual strength
        main.postDelayed(islandBars::invalidate, 300); // the time pill's beat, if it stopped while it had faded
        mediaText.resume(); // a song that came while the dock was away: its long name slides now
    }

    // ---------------------------------------------------------------- compact clock: the top bar folds into the time

    /** Compact clock (phone page): no big clock and date; the top bar's buttons fold into a glass pill showing the time. */
    private boolean compact;
    /** The buttons are folded away and the time pill shows. */
    private boolean barFolded;
    /** How long without a key press before the buttons fold back (the phone page's Fold the buttons back after). */
    private long foldIdleMs = Advanced.FADE_DEFAULT * 1000L;
    private AnimatorSet barAnim;
    /** The focus frame coming back once the buttons have popped out of the time pill. */
    private ObjectAnimator highlightIn;
    private final Runnable foldIdle = new Runnable() {
        @Override public void run() {
            if (!compact || stopped || barFolded) return;
            if (menuOpen || moving) {
                main.postDelayed(this, foldIdleMs); // a menu or the QR panel is up: later
                return;
            }
            // Focus on a button goes down to the dock as they fold away (with no dock, it stays, on the time pill)
            if (zone == TOP && !dockApps.isEmpty()) {
                zone = DOCK;
                applyFocus(true);
            }
            foldBar(true);
            if (zone == TOP) moveHighlight();
        }
    };

    /** How long focus rests on the time pill before the buttons open out of it by themselves. */
    private static final long UNFOLD_DWELL_MS = 1000;
    private final Runnable dwellUnfold = () -> {
        // As OK: on the last button, QR, with the pill on either side (not the one used last, which could be anywhere)
        if (barFolded && zone == TOP && !menuOpen && !moving && !stopped) openBar(pills.length - 1);
    };

    /** Opens the buttons out of the time pill with focus on the given one. */
    private void openBar(int idx) {
        main.removeCallbacks(dwellUnfold);
        topIdx = Math.max(firstPill(), Math.min(idx, pills.length - 1));
        unfoldBar();
        applyFocus(true);
    }

    private void setCompact(boolean on) {
        if (on == compact) return;
        compact = on;
        header.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        timePill.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            if (zone == TOP && !dockApps.isEmpty()) { // the focus goes down to the dock, the buttons fold away
                zone = DOCK;
                applyFocus(false);
            }
            foldBar(false);
            if (zone == TOP) moveHighlight();
        } else {
            // Back to the big clock: the buttons where they belong
            main.removeCallbacks(dwellUnfold);
            if (barAnim != null) barAnim.cancel();
            barFolded = false;
            for (int i = 0; i < bar().getChildCount(); i++) {
                placeButton(bar().getChildAt(i), 0, 1f);
                bar().getChildAt(i).setTranslationY(0);
                bar().getChildAt(i).setRotation(0);
            }
            pillRow.setAlpha(dockAway ? 0f : 1f);
            timePill.setAlpha(0f);
            if (zone == TOP) moveHighlight();
        }
        restartDockIdle();
    }

    /** The top bar's place from the top right corner (as in the layout), and the time pill's while the dock is away. */
    private static final float BAR_TOP_DP = 42, BAR_END_DP = 60, CORNER_TOP_DP = 28, CORNER_END_DP = 36;
    private ValueAnimator pillSlide;
    /** Compact: line up with the dock (the phone page's Position); off, the bar stays at its usual place. */
    private boolean alignDock = true;
    /** Compact: the time pill and the buttons sit on the left (the phone page's Position), mirrored. */
    private boolean pillLeft;

    /** The time pill and its buttons are on the left: only with the compact clock (the big clock is there). */
    private boolean barLeft() {
        return compact && pillLeft;
    }

    /**
     * Compact clock: the time pill, and the buttons that open out of it, end on the dock's right edge (or
     * start on its left edge), so they line up. With the dock faded away there's nothing to line up with: a
     * pill left floating there looked lost, so it slides into the corner with the fade, and back when the dock
     * returns. Every place has the same two heights, whatever the side: in line with the dock, and the corner.
     * The big clock keeps the bar at its usual place (the clock and date sit against the left side).
     */
    private void alignBar(boolean animate) {
        if (page.getWidth() == 0 || band.getWidth() == 0) return;
        boolean left = barLeft();
        int top = Math.round(dp(BAR_TOP_DP)), side = Math.round(dp(BAR_END_DP));
        boolean lineUp = compact && alignDock;
        if (lineUp) {
            float cx = page.getWidth() / 2f;
            // as on the home view, not grown for the grid
            float dockEdge = left ? cx - (cx - band.getLeft()) * homeDockScale : cx + (band.getRight() - cx) * homeDockScale;
            side = Math.max(Math.round(dp(CORNER_END_DP)), Math.round(left ? dockEdge : page.getWidth() - dockEdge));
        }
        setTopSide(pillRow, top, side, left);
        int pillTop = top, pillSide = side;
        if (lineUp && barFolded && dockAway) { // in line with nothing: the corner
            pillTop = Math.round(dp(CORNER_TOP_DP));
            pillSide = Math.round(dp(CORNER_END_DP));
        }
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) timePill.getLayoutParams();
        if (pillSlide != null) pillSlide.cancel();
        pillSlide = null;
        boolean sideChanged = sideOf(p) != left;
        if (!sideChanged && p.topMargin == pillTop && sideMargin(p) == pillSide) return;
        if (!animate || sideChanged || timePill.getVisibility() != View.VISIBLE) {
            setTopSide(timePill, pillTop, pillSide, left);
            return;
        }
        int fromTop = p.topMargin, fromSide = sideMargin(p), toTop = pillTop, toSide = pillSide;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(dockAway ? 900 : 380); // out slowly with the fade; back briskly with the dock
        a.setInterpolator(ease);
        a.addUpdateListener(v -> {
            float f = (float) v.getAnimatedValue();
            setTopSide(timePill, Math.round(fromTop + (toTop - fromTop) * f), Math.round(fromSide + (toSide - fromSide) * f), left);
        });
        pillSlide = a;
        a.start();
    }

    private static boolean sideOf(FrameLayout.LayoutParams p) {
        return (p.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.START
                || (p.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.LEFT;
    }

    private static int sideMargin(FrameLayout.LayoutParams p) {
        return sideOf(p) ? p.getMarginStart() : p.getMarginEnd();
    }

    /** Top and left/right margin, hanging from the top left or the top right corner. */
    private static void setTopSide(View v, int top, int side, boolean left) {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v.getLayoutParams();
        int gravity = Gravity.TOP | (left ? Gravity.START : Gravity.END);
        if (p.gravity == gravity && p.topMargin == top && sideMargin(p) == side) return;
        p.gravity = gravity;
        p.topMargin = top;
        p.setMarginStart(left ? side : 0);
        p.setMarginEnd(left ? 0 : side);
        v.setLayoutParams(p);
    }

    /** The top bar's buttons, as a group. */
    private ViewGroup bar() {
        return (ViewGroup) pillRow;
    }

    private static void placeButton(View c, float x, float scale) {
        c.animate().cancel();
        c.setTranslationX(x);
        c.setScaleX(scale);
        c.setScaleY(scale);
    }

    /** How far a top-bar button's centre is from the time pill's (x, the bar's own coordinates: unscaled in compact). */
    private float toTimePill(View c) {
        // the pill's right edge is the bar's (its left edge, on the left)
        float pillCentre = barLeft() ? timePill.getWidth() / 2f : pillRow.getWidth() - timePill.getWidth() / 2f;
        return pillCentre - (c.getLeft() + c.getWidth() / 2f);
    }


    /** Past the end and back a few times, settling: a jelly wobble (ends exactly at 1). */
    private static final android.animation.TimeInterpolator JELLY =
            t -> (float) (1 - Math.exp(-5.5 * t) * Math.cos(3.5 * Math.PI * t));

    private static android.animation.PropertyValuesHolder prop(android.util.Property<View, Float> p, float... v) {
        return android.animation.PropertyValuesHolder.ofFloat(p, v);
    }

    /** Up and back down on the way: the button flies in an arc rather than a straight line. */
    private static android.animation.PropertyValuesHolder arc(float height) {
        return android.animation.PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y,
                android.animation.Keyframe.ofFloat(0f, 0f),
                android.animation.Keyframe.ofFloat(0.45f, -height),
                android.animation.Keyframe.ofFloat(1f, 0f));
    }

    private ObjectAnimator anim(View v, long delay, long duration, android.animation.TimeInterpolator how,
                                android.animation.PropertyValuesHolder... props) {
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v, props);
        a.setStartDelay(delay);
        a.setDuration(duration);
        a.setInterpolator(how);
        return a;
    }

    private void startBarAnim(List<Animator> parts) {
        barAnim = new AnimatorSet();
        barAnim.playTogether(parts);
        barAnim.start();
    }

    /**
     * The buttons are sucked into the time pill along an arc, the farthest first, shrinking as they go;
     * the pill pops up out of nothing as they land and wobbles like jelly, and the time bounces in.
     */
    private void foldBar(boolean animate) {
        barFolded = true;
        alignBar(animate); // dock away: the pill goes to the corner
        main.removeCallbacks(foldIdle);
        hidePeek();
        if (barAnim != null) barAnim.cancel();
        pillRow.animate().cancel();
        timePill.animate().cancel();
        float pillAlpha = dockAway && fadeClock ? 0f : 1f;
        timePill.setPivotX(timePill.getWidth() / 2f);
        timePill.setPivotY(timePill.getHeight() / 2f);
        timePillContent.setPivotX(timePillContent.getWidth() / 2f);
        timePillContent.setPivotY(timePillContent.getHeight() / 2f);
        if (!animate) {
            for (int i = 0; i < bar().getChildCount(); i++) {
                View c = bar().getChildAt(i);
                placeButton(c, toTimePill(c), 0.2f);
                c.setRotation(0);
                c.setTranslationY(0);
            }
            pillRow.setAlpha(0f);
            timePill.setAlpha(pillAlpha);
            timePill.setScaleX(1f);
            timePill.setScaleY(1f);
            timePillContent.setAlpha(1f);
            timePillContent.setScaleX(1f);
            timePillContent.setScaleY(1f);
            look.invalidateFrost();
            return;
        }
        List<Animator> parts = new ArrayList<>();
        long step = 40, fly = 300, last = 0;
        int k = 0;
        int n = bar().getChildCount();
        for (int j = 0; j < n; j++) { // the farthest first (from the left, or from the right with the pill on the left)
            View c = bar().getChildAt(barLeft() ? n - 1 - j : j);
            c.animate().cancel();
            if (c.getVisibility() != View.VISIBLE) continue;
            last = k++ * step;
            parts.add(anim(c, last, fly, new AccelerateInterpolator(1.8f),
                    prop(View.TRANSLATION_X, c.getTranslationX(), toTimePill(c)), arc(dp(16)),
                    prop(View.SCALE_X, c.getScaleX(), 0.2f), prop(View.SCALE_Y, c.getScaleY(), 0.2f),
                    prop(View.ROTATION, c.getRotation(), 0f)));
        }
        long landed = last + fly;
        parts.add(anim(pillRow, Math.max(0, landed - 110), 110, ease, prop(View.ALPHA, pillRow.getAlpha(), 0f)));
        // The pill: from a dot where the first button lands, wobbling to its size as the rest pour in
        timePill.setScaleX(0.2f);
        timePill.setScaleY(0.2f);
        timePill.setAlpha(0f);
        long first = fly - 60;
        parts.add(anim(timePill, first, 120, ease, prop(View.ALPHA, 0f, pillAlpha)));
        ObjectAnimator grow = anim(timePill, first, 750, JELLY, prop(View.SCALE_X, 0.2f, 1f), prop(View.SCALE_Y, 0.2f, 1f));
        grow.addUpdateListener(a -> look.invalidateFrost()); // a frosted pill shows the background at its new size
        parts.add(grow);
        // ...and a little gulp as the last one goes in
        parts.add(anim(timePill, landed, 260, new android.view.animation.CycleInterpolator(1),
                prop(View.TRANSLATION_Y, 0f, dp(3))));
        timePillContent.setAlpha(0f);
        timePillContent.setScaleX(0.4f);
        timePillContent.setScaleY(0.4f);
        parts.add(anim(timePillContent, landed - 40, 160, ease, prop(View.ALPHA, 0f, 1f)));
        parts.add(anim(timePillContent, landed - 40, 520, new OvershootInterpolator(3f),
                prop(View.SCALE_X, 0.4f, 1f), prop(View.SCALE_Y, 0.4f, 1f)));
        startBarAnim(parts);
        main.postDelayed(islandBars::invalidate, landed); // the beat, once the time pill shows again
    }

    /**
     * The pill squashes down as if taking a deep breath, then bursts like a bubble; the buttons shoot
     * out of it one by one in a high arc, the nearest first, spinning as they fly, overshoot their places
     * and wobble to their size like jelly. About a second, slower than the fold, so it can be followed.
     */
    private void unfoldBar() {
        if (!barFolded) return;
        barFolded = false;
        if (pillSlide != null) pillSlide.end(); // the pill back in line, where the buttons come out
        if (barAnim != null) barAnim.cancel();
        pillRow.animate().cancel();
        timePill.animate().cancel();
        timePill.setPivotX(timePill.getWidth() / 2f);
        timePill.setPivotY(timePill.getHeight() / 2f);
        timePill.setTranslationY(0);
        timePillContent.setPivotX(timePillContent.getWidth() / 2f);
        timePillContent.setPivotY(timePillContent.getHeight() / 2f);
        List<Animator> parts = new ArrayList<>();
        long squash = 160;
        // Breathe in: wider and flatter, the time shrinking away
        parts.add(anim(timePill, 0, squash, ease, prop(View.SCALE_X, timePill.getScaleX(), 1.18f),
                prop(View.SCALE_Y, timePill.getScaleY(), 0.74f)));
        parts.add(anim(timePillContent, 0, squash, ease, prop(View.ALPHA, timePillContent.getAlpha(), 0f),
                prop(View.SCALE_X, 1f, 0.4f), prop(View.SCALE_Y, 1f, 0.4f)));
        // Burst: the bubble swells and vanishes
        parts.add(anim(timePill, squash, 260, ease, prop(View.SCALE_X, 1.18f, 1.75f), prop(View.SCALE_Y, 0.74f, 1.75f),
                prop(View.ALPHA, timePill.getAlpha(), 0f)));
        pillRow.setAlpha(0f);
        if (!dockAway) parts.add(anim(pillRow, squash, 120, ease, prop(View.ALPHA, 0f, 1f)));
        long step = 75, fly = 620;
        int k = 0;
        int n = bar().getChildCount();
        for (int j = 0; j < n; j++) { // the nearest first (from the right, or from the left with the pill on the left)
            View c = bar().getChildAt(barLeft() ? j : n - 1 - j);
            if (c.getVisibility() != View.VISIBLE) { // Now Playing with nothing playing: in place, should it show up
                placeButton(c, 0, 1f);
                c.setTranslationY(0);
                c.setRotation(0);
                continue;
            }
            float from = toTimePill(c);
            placeButton(c, from, 0.15f);
            c.setTranslationY(0);
            float spin = barLeft() ? 200f : -200f; // rolling the way it flies
            c.setRotation(spin);
            long at = squash + k++ * step;
            parts.add(anim(c, at, fly, new OvershootInterpolator(2.6f), prop(View.TRANSLATION_X, from, 0f)));
            parts.add(anim(c, at, fly, new android.view.animation.DecelerateInterpolator(), arc(dp(34))));
            parts.add(anim(c, at, fly, new OvershootInterpolator(1.4f), prop(View.ROTATION, spin, 0f)));
            parts.add(anim(c, at, 900, JELLY, prop(View.SCALE_X, 0.15f, 1f), prop(View.SCALE_Y, 0.15f, 1f)));
        }
        startBarAnim(parts);
        // The focus frame waits for the buttons: landing on an empty spot first looked as if they had been
        // there all along. Wi-Fi / Bluetooth peeks wait too
        long settled = squash + Math.max(0, k - 1) * step + 520;
        peekNotBefore = android.os.SystemClock.uptimeMillis() + settled;
        if (highlightIn != null) highlightIn.cancel();
        highlight.animate().cancel();
        highlight.setAlpha(0f);
        highlightIn = ObjectAnimator.ofFloat(highlight, View.ALPHA, 0f, 1f);
        highlightIn.setStartDelay(settled);
        highlightIn.setDuration(200);
        highlightIn.start();
        restartDockIdle();
    }

    // ---------------------------------------------------------------- move mode

    /** The layout before the move, so Back can put everything back. */
    private List<AppInfo> moveDockBefore, moveGridBefore;
    private int moveZoneBefore, moveDockIdxBefore, moveGridIdxBefore;

    private void startMove() {
        AppInfo app = focusedApp();
        if (app == null) return;
        moving = true;
        moveDockBefore = new ArrayList<>(dockApps);
        moveGridBefore = new ArrayList<>(gridApps);
        moveZoneBefore = zone;
        moveDockIdxBefore = dockIdx;
        moveGridIdxBefore = gridIdx;
        highlight.setCarrying(true);
        highlight.pop(1.25f); // picked up: it swells, then wobbles back
        applyFocus(true); // re-anchors the page so the first grid row stays in view
    }

    private void moveKey(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: moveSideways(-1); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: moveSideways(1); break;
            case KeyEvent.KEYCODE_DPAD_UP: moveVertically(-1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: moveVertically(1); break;
            case KeyEvent.KEYCODE_BACK: cancelMove(); break;
            default: finishMove(); // OK or Menu places the tile where it is
        }
    }

    private void cancelMove() {
        dockApps.clear();
        dockApps.addAll(moveDockBefore);
        gridApps.clear();
        gridApps.addAll(moveGridBefore);
        zone = moveZoneBefore;
        dockIdx = moveDockIdxBefore;
        gridIdx = moveGridIdxBefore;
        endMove();
        showOrder();
        notice(getString(R.string.notice_move_cancelled));
    }

    /** The phone changed the apps while a tile was being moved: reloaded once it's set down (or put back). */
    private boolean reloadAfterMove;

    private void endMove() {
        moving = false;
        if (reloadAfterMove) {
            reloadAfterMove = false;
            main.post(this::loadApps); // after finishMove has saved: the TV's own move is the latest word
        }
        highlight.setCarrying(false);
        highlight.pop(0.75f); // set down
        applyFocus(true); // OK and Back both settle the page the same way (and refresh the hint bar)
    }

    // ---------------------------------------------------------------- hint bar

    /**
     * The Move instructions, with the one move that changes between dock and grid spelled out
     * where it applies (Up from the first grid row, Down from the dock).
     */
    private String moveHintText() {
        AppInfo app = focusedApp();
        String where = zone == DOCK ? getString(R.string.move_hint_down)
                : zone == GRID && gridIdx < columns ? getString(R.string.move_hint_up) : "";
        return getString(R.string.move_hint, app != null ? app.label : getString(R.string.move_hint_app), where);
    }
    private boolean noticeShowing;
    private final Runnable endNotice = () -> {
        noticeShowing = false;
        updateHintBar();
    };

    /** How the hint view is drawn: a quiet caption for key hints, a dark bar for instructions and notices. */
    private static final int HINT_CAPTION = 0, HINT_BAR = 1, HINT_NOTICE = 2;

    /**
     * One view (outside the sliding page, so always in view) for Move instructions, key hints
     * (Now Playing pill, grid) and short notices. Key hints are plain caption text so they don't
     * read as another button; instructions and notices sit on a dark bar.
     */
    private void updateHintBar() {
        if (noticeShowing) return;
        if (moving) showBar(moveHintText(), HINT_BAR);
        else showBar(null, HINT_CAPTION); // no key-hint captions (removed at the owner's request)
    }

    /** A confirmation on the dark bar, large and for 4 s (system toasts are hard to read at 3 m). */
    private void notice(CharSequence text) {
        noticeShowing = true;
        main.removeCallbacks(endNotice);
        showBar(text, HINT_NOTICE);
        main.postDelayed(endNotice, 4000);
    }

    private void showBar(CharSequence text, int style) {
        moveHint.animate().cancel();
        if (text == null) {
            if (moveHint.getVisibility() == View.VISIBLE) {
                moveHint.animate().alpha(0f).setDuration(140)
                        .withEndAction(() -> moveHint.setVisibility(View.GONE)).start();
            }
            return;
        }
        moveHint.setText(text);
        moveHint.setTypeface(Fonts.outfit(this, style == HINT_NOTICE ? 500 : 400));
        moveHint.setTextSize(style == HINT_NOTICE ? 20 : 17);
        if (style == HINT_CAPTION) {
            moveHint.setBackground(null);
            moveHint.setPadding((int) dp(4), (int) dp(4), (int) dp(4), (int) dp(4));
        } else if (look.clear()) {
            // Clear glass: the same see-through look as the menus
            GradientDrawable bar = new GradientDrawable();
            bar.setCornerRadius(dp(20));
            bar.setColor(0x59000000);
            bar.setStroke(Math.max(1, Math.round(dp(1))), 0x40FFFFFF);
            moveHint.setBackground(bar);
            moveHint.setPadding((int) dp(24), (int) dp(12), (int) dp(24), (int) dp(12));
        } else {
            moveHint.setBackgroundResource(R.drawable.menu_bg);
            moveHint.setPadding((int) dp(24), (int) dp(12), (int) dp(24), (int) dp(12));
        }
        if (look.clear()) moveHint.setShadowLayer(dp(4), 0, dp(1), 0xB3000000);
        else moveHint.setShadowLayer(0, 0, 0, 0);
        float shown = style == HINT_CAPTION ? 0.95f : 1f;
        // When the page is scrolled up (grid, or moving a tile) the bottom of the screen is empty, so
        // the bar sits there. On the home view the dock fills the bottom, so the bar hangs under the
        // top bar instead, left-aligned with the Now Playing pill it most often describes.
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) moveHint.getLayoutParams();
        // Notices up there line up with the pill row's outer edge instead (its right edge, or its left edge when
        // the compact pill sits on the left) and grow inwards, so a long one stays inside the margin.
        boolean bottom = moving || zone == GRID;
        boolean underPill = !bottom && style == HINT_CAPTION;
        boolean fromLeft = !bottom && !underPill && barLeft();
        int gravity = bottom ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                : underPill || fromLeft ? Gravity.TOP | Gravity.START : Gravity.TOP | Gravity.END;
        int left = underPill ? Math.round(pillX(pillRow.getLeft() + pills[PILL_MEDIA].getLeft()))
                : fromLeft ? pillRow.getLeft() : 0;
        int right = !bottom && !underPill && !fromLeft ? root.getWidth() - pillRow.getRight() : 0;
        int top = bottom ? 0 : (int) (dp(96) - pillRow.getHeight() * (1f - pillScale));
        if (lp.gravity != gravity || lp.leftMargin != left || lp.rightMargin != right || lp.topMargin != top) {
            lp.gravity = gravity;
            lp.topMargin = top; // as far under the buttons at any size
            lp.leftMargin = left;
            lp.rightMargin = right;
            lp.bottomMargin = bottom ? (int) dp(32) : 0;
            moveHint.setLayoutParams(lp);
        }
        if (moveHint.getVisibility() != View.VISIBLE) {
            moveHint.setAlpha(0f);
            moveHint.setVisibility(View.VISIBLE);
        }
        moveHint.animate().alpha(shown).setDuration(160).start();
    }

    private void moveSideways(int d) {
        if (zone == DOCK) {
            int to = dockIdx + d;
            if (to < 0 || to >= dockApps.size()) return;
            Collections.swap(dockApps, dockIdx, to);
            dockIdx = to;
        } else if (zone == GRID) {
            int to = gridIdx + d;
            if (to < 0 || to >= gridApps.size()) return;
            Collections.swap(gridApps, gridIdx, to);
            gridIdx = to;
        } else {
            return;
        }
        showOrder();
    }

    /** Down out of the dock drops into the grid; Up from the first grid row joins the dock (as many as it holds). */
    private void moveVertically(int d) {
        if (zone == DOCK && d > 0) {
            AppInfo app = dockApps.remove(dockIdx);
            int to = Math.min(dockIdx, gridApps.size());
            gridApps.add(to, app);
            gridIdx = to;
            dockIdx = clamp(dockIdx, 0, dockApps.size() - 1);
            zone = GRID;
        } else if (zone == GRID && d < 0 && gridIdx < columns) {
            AppInfo app = gridApps.remove(gridIdx);
            int to = Math.min(gridIdx % columns, dockApps.size());
            if (dockApps.size() >= columns) gridApps.add(gridIdx, dockApps.remove(to)); // full dock: swap places
            dockApps.add(to, app);
            dockIdx = to;
            zone = DOCK;
        } else if (zone == GRID) {
            int to = gridIdx + d * columns;
            if (to < 0 || to >= gridApps.size()) return;
            gridApps.add(to, gridApps.remove(gridIdx));
            gridIdx = to;
        } else {
            return;
        }
        showOrder();
    }

    private void showOrder() {
        bindDock();
        adapter.setApps(gridApps);
        afterLayout(() -> applyFocus(true));
    }

    private void finishMove() {
        endMove();
        AppLoader.writeList(this, "dock.txt", dockApps);
        AppLoader.writeList(this, "order.txt", gridApps);
        loadedConfigStamp = configStamp(); // our own write, no reload needed
        AppInfo app = focusedApp();
        // Name any app a full-dock swap pushed out, so it doesn't just vanish from the dock
        List<CharSequence> pushed = new ArrayList<>();
        for (AppInfo before : moveDockBefore) if (!dockApps.contains(before)) pushed.add(before.label);
        String extra = pushed.isEmpty() ? getString(R.string.placed_order_saved)
                : getString(R.string.placed_moved_to_grid, TextUtils.join(", ", pushed));
        notice(app != null ? getString(R.string.notice_placed, app.label, extra) : getString(R.string.notice_placed_no_app, extra));
    }

    // ---------------------------------------------------------------- now playing

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged =
            controllers -> main.post(this::pickMedia);

    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { updateMedia(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { updateMedia(); }
        @Override public void onSessionDestroyed() { pickMedia(); }
    };

    private ComponentName mediaListener() {
        return new ComponentName(this, MediaListener.class);
    }

    private void startMedia() {
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, mediaListener(), main);
        } catch (SecurityException e) {
            // No notification access yet: the pill just opens the music app
        }
        pickMedia();
    }

    private void stopMedia() {
        try {
            sessions.removeOnActiveSessionsChangedListener(sessionsChanged);
        } catch (SecurityException ignored) {
        }
        setMedia(null);
    }

    /** Prefers a player that is playing right now, else the most recent session. */
    private void pickMedia() {
        List<MediaController> list;
        try {
            list = sessions.getActiveSessions(mediaListener());
        } catch (SecurityException e) {
            list = new ArrayList<>();
        }
        MediaController pick = list.isEmpty() ? null : list.get(0);
        for (MediaController c : list) {
            PlaybackState s = c.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { pick = c; break; }
        }
        setMedia(pick);
    }

    /**
     * The callback goes on the controller kept here. Each look at the sessions hands back a new controller,
     * even for the same player, and a controller only holds its callback weakly: one left registered on a
     * controller that was then replaced was soon thrown away, and pausing or a new song no longer showed
     * until the home screen came back.
     */
    private void setMedia(MediaController next) {
        if (next != media) {
            if (media != null) media.unregisterCallback(mediaCallback);
            if (next != null) next.registerCallback(mediaCallback, main);
            media = next;
        }
        updateMedia();
    }

    /** " (feat. X)", " [with Y]" and the like: dropped so the title and artist fit the pill. */
    private static final Pattern FEATURING =
            Pattern.compile("\\s*[(\\[](feat\\.?|ft\\.?|featuring|with)\\s[^)\\]]*[)\\]]", Pattern.CASE_INSENSITIVE);
    private static final String SEPARATOR = " · ";

    /**
     * "[prefix]Title · Artist" within the pill's text cap. If it all fits it's shown in full;
     * otherwise the artist keeps what it needs (up to 60% of the room) and the title is cut first,
     * so who's playing stays visible and the cut never lands on the separator. The prefix
     * ("Paused · ") is never cut, so playing and paused have the same structure.
     */
    private CharSequence mediaLabel(String prefix, CharSequence title, CharSequence artist) {
        String clean = cleanTitle(title);
        TextPaint paint = mediaText.getPaint();
        // The cap, not the text's max width: setWidth() made that the last song's width
        float cap = (mediaCap > 0 ? mediaCap : dp(200)) - mediaText.getCompoundPaddingLeft()
                - mediaText.getCompoundPaddingRight() - paint.measureText(prefix);
        if (TextUtils.isEmpty(artist)) return prefix + TextUtils.ellipsize(clean, paint, cap, TextUtils.TruncateAt.END);
        float sep = paint.measureText(SEPARATOR);
        float artistWidth = paint.measureText(artist, 0, artist.length());
        if (paint.measureText(clean) + sep + artistWidth <= cap) return prefix + clean + SEPARATOR + artist;
        CharSequence a = TextUtils.ellipsize(artist, paint, Math.min(artistWidth, cap * 0.6f), TextUtils.TruncateAt.END);
        float titleRoom = cap - sep - paint.measureText(a, 0, a.length());
        CharSequence t = TextUtils.ellipsize(clean, paint, titleRoom, TextUtils.TruncateAt.END);
        return prefix + t + SEPARATOR + a;
    }

    private static String cleanTitle(CharSequence title) {
        String clean = FEATURING.matcher(title).replaceAll("").trim();
        return clean.isEmpty() ? title.toString() : clean;
    }

    /** Paused or stopped this long, Now Playing goes; playing again brings it back. */
    private static final long MEDIA_LINGER_MS = 60_000;
    /** When what's loaded stopped playing (elapsedRealtime), or 0 while it plays. */
    private long mediaStoppedAt;
    private final Runnable mediaLinger = this::updateMedia;

    /** Playing, or about to (buffering, skipping to the next song): not "stopped" for MEDIA_LINGER_MS. */
    private static boolean mediaActive(PlaybackState s) {
        if (s == null) return false;
        switch (s.getState()) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:
                return true;
            default:
                return false;
        }
    }

    private void updateMedia() {
        main.removeCallbacks(mediaLinger);
        MediaMetadata meta = media == null ? null : media.getMetadata();
        CharSequence title = meta == null ? null : meta.getText(MediaMetadata.METADATA_KEY_TITLE);
        if (TextUtils.isEmpty(title)) {
            // Nothing playing or paused: the pill steps aside, leaving the four round buttons
            mediaStoppedAt = 0;
            showMediaPill(false);
            updateIsland(null, null, null, false);
            return;
        }
        PlaybackState now = media.getPlaybackState();
        if (mediaActive(now)) {
            mediaStoppedAt = 0;
        } else {
            long clock = android.os.SystemClock.elapsedRealtime();
            if (mediaStoppedAt == 0) {
                // From when the player says it stopped (it may have stopped before Glass Pro Launcher looked)
                long said = now != null ? now.getLastPositionUpdateTime() : 0;
                mediaStoppedAt = said > 0 && said <= clock ? said : clock;
            }
            long left = mediaStoppedAt + MEDIA_LINGER_MS - clock;
            if (left <= 0) { // stopped a minute ago: gone until it plays again
                showMediaPill(false);
                updateIsland(null, null, null, false);
                return;
            }
            main.postDelayed(mediaLinger, left);
        }
        showMediaPill(true);
        boolean isPlaying = now != null && now.getState() == PlaybackState.STATE_PLAYING;
        // Paused shows as the badge on the art (below), so the text keeps its room for the title; screen
        // readers still hear it
        CharSequence by = meta.getText(MediaMetadata.METADATA_KEY_ARTIST);
        String clean = cleanTitle(title);
        String whole = TextUtils.isEmpty(by) ? clean : clean + SEPARATOR + by;
        boolean newSong = !whole.equals(mediaSong);
        mediaSong = whole;
        CharSequence label = mediaLabel("", title, by);
        mediaText.setTexts(label, whole);
        // As wide as the (shortened) title and artist, so the text ends as far in from the pill's end as the art
        // starts; a name cut short slides once to show the rest
        sizeMediaText((int) Math.ceil(mediaText.getPaint().measureText(label, 0, label.length()))
                + mediaText.getCompoundPaddingLeft() + mediaText.getCompoundPaddingRight());
        if (newSong && !(compact && barFolded)) mediaText.runOnce();
        pills[PILL_MEDIA].setContentDescription(isPlaying ? null
                : getString(R.string.media_paused) + SEPARATOR + whole);

        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (art != null) mediaArt.setImageBitmap(art);
        else mediaArt.setImageResource(R.drawable.ic_music);

        PlaybackState state = media.getPlaybackState();
        boolean playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
        // Paused: a pause badge on the art, with the art and text dimmed a little
        mediaPaused.setVisibility(playing ? View.GONE : View.VISIBLE);
        mediaArt.setAlpha(playing ? 1f : 0.5f);
        mediaText.setRestAlpha(playing ? 1f : 0.75f);
        CharSequence artist = meta.getText(MediaMetadata.METADATA_KEY_ARTIST);
        updateIsland(cleanTitle(title), artist, art, playing);
        updateHintBar();
    }

    /** The song Now Playing shows (title · artist), so a new one can be told from an update to the same one. */
    private String mediaSong;
    private ValueAnimator mediaSize;
    private int mediaSizeTo;
    /** Whether the focus was on Now Playing at the last focus change: landing on it slides a long name once. */
    private boolean mediaFocused;

    /**
     * Now Playing's text springs to its new width (a new song), as the time pill does; the buttons beside it
     * move with it. Hidden, or not laid out yet, it just takes the width.
     */
    private void sizeMediaText(int to) {
        // The player sends updates often (each second, for some): the same width carries on springing
        if (mediaSize != null && mediaSize.isRunning() && to == mediaSizeTo) return;
        if (mediaSize != null) mediaSize.cancel();
        mediaSizeTo = to;
        int from = mediaText.getWidth();
        if (from == 0 || from == to || !pills[PILL_MEDIA].isShown()) {
            mediaText.setWidth(to);
            return;
        }
        mediaSize = ValueAnimator.ofInt(from, to);
        mediaSize.setDuration(560);
        mediaSize.setInterpolator(new OvershootInterpolator(1.6f));
        mediaSize.addUpdateListener(a -> mediaText.setWidth((int) a.getAnimatedValue()));
        mediaSize.start();
    }

    // ---------------------------------------------------------------- compact clock: the Dynamic Island

    /** How long a new song's name shows in the time pill before the time comes back. */
    private static final long ISLAND_TITLE_MS = 5000;
    /** However long the name: the time is gone no longer than this. */
    private static final long ISLAND_TITLE_MAX_MS = 12_000;
    /** The song the island shows (title · artist), or null with nothing playing. */
    private String islandSong;
    /** The last song whose name the island showed. */
    private String islandNamed;
    private ValueAnimator islandSize;
    private final Runnable islandTitleOff = () -> showIslandTitle(false);

    /**
     * Compact clock with something playing: the time pill grows like the Dynamic Island, the album art before
     * the time and a little beat after it (lying down while paused). A new song shows its name in place of the
     * time for a few seconds. It grows towards the dock's middle (the pill's outer edge stays put) and never
     * changes height, so the pill keeps its place in line with the dock and in the corner.
     * Gone with Now Playing (stopped a minute, or nothing loaded).
     */
    private void updateIsland(String title, CharSequence artist, Bitmap art, boolean playing) {
        boolean on = title != null;
        String song = on ? (TextUtils.isEmpty(artist) ? title : title + SEPARATOR + artist) : null;
        boolean wasOn = islandArt.getVisibility() == View.VISIBLE;
        // Not the song whose name showed last: coming back from an app with the same song playing shows no name
        boolean newSong = on && !song.equals(islandNamed);
        islandSong = song;
        if (on) {
            if (art != null) islandArt.setImageBitmap(art);
            else islandArt.setImageResource(R.drawable.ic_music);
            islandArt.setAlpha(playing ? 1f : 0.6f);
            islandBars.setPlaying(playing);
            islandTitle.setTexts(song, song);
        }
        if (on != wasOn) {
            islandArt.setVisibility(on ? View.VISIBLE : View.GONE);
            islandBars.setVisibility(on ? View.VISIBLE : View.GONE);
            // The art and the beat sit 12 dp in from the pill's ends, as Now Playing's art and text do: centred
            timePill.setPaddingRelative((int) dp(on ? 12 : 15), 0, (int) dp(on ? 12 : 15), 0);
            if (!on) {
                main.removeCallbacks(islandTitleOff);
                islandTitle.animate().cancel();
                islandTitle.setVisibility(View.GONE);
                timePillClock.animate().cancel();
                timePillClock.setVisibility(View.VISIBLE);
                timePillClock.setAlpha(1f);
            }
            resizeIsland();
        }
        // A new song (or music starting) on the folded pill: its name, for a moment
        if (newSong && playing && compact && barFolded) {
            islandNamed = song;
            showIslandTitle(true);
        }
        else if (!on || !newSong) islandBars.invalidate(); // the beat, started again if it had stopped
    }

    private void showIslandTitle(boolean show) {
        main.removeCallbacks(islandTitleOff);
        if (show) {
            // A name too long for the pill slides once to show the rest: the time comes back after that
            long slide = islandTitle.runTime(islandTitle.getMaxWidth()) + 1000; // + a moment on the short name
            main.postDelayed(islandTitleOff, Math.min(ISLAND_TITLE_MAX_MS, Math.max(ISLAND_TITLE_MS, slide)));
            // Also when a name is already up (the next song came quickly, or the artist came a moment after the
            // title): the slide starts over for the name now showing
            islandTitle.runOnce();
        } else {
            islandTitle.stop();
        }
        boolean showing = islandTitle.getVisibility() == View.VISIBLE;
        if (show == showing) return;
        if (show) {
            islandTitle.setAlpha(0f);
            islandTitle.setVisibility(View.VISIBLE);
            timePillClock.setVisibility(View.INVISIBLE); // the title alone sets the width (a short one keeps the time's)
            resizeIsland();
            islandTitle.animate().alpha(1f).setStartDelay(180).setDuration(220).setInterpolator(ease).start();
        } else {
            // The name fades, then the pill shrinks back round the time as it returns
            islandTitle.animate().alpha(0f).setStartDelay(0).setDuration(160).setInterpolator(ease).withEndAction(() -> {
                islandTitle.setVisibility(View.GONE);
                timePillClock.setVisibility(View.VISIBLE);
                timePillClock.setAlpha(0f);
                resizeIsland();
                timePillClock.animate().alpha(1f).setStartDelay(120).setDuration(220).setInterpolator(ease).start();
            }).start();
        }
    }

    /** The pill springs to the width of what it now holds, with a little wobble, as the Dynamic Island does. */
    private void resizeIsland() {
        if (islandSize != null) islandSize.cancel();
        ViewGroup.LayoutParams lp = timePill.getLayoutParams();
        int from = timePill.getWidth();
        timePill.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(timePill.getHeight() > 0 ? timePill.getHeight() : (int) dp(40), View.MeasureSpec.EXACTLY));
        int to = timePill.getMeasuredWidth();
        if (from == 0 || from == to || timePill.getVisibility() != View.VISIBLE || timePill.getAlpha() == 0) {
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            timePill.setLayoutParams(lp);
            return;
        }
        islandSize = ValueAnimator.ofInt(from, to);
        islandSize.setDuration(560);
        islandSize.setInterpolator(new OvershootInterpolator(1.6f));
        islandSize.addUpdateListener(a -> {
            lp.width = (int) a.getAnimatedValue();
            timePill.setLayoutParams(lp);
            look.invalidateFrost(); // a frosted pill shows the background at its new size
        });
        islandSize.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (cancelled) return;
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; // a new minute's width from here on
                timePill.setLayoutParams(lp);
            }
        });
        islandSize.start();
    }

    /** Now Playing is only there while something plays or is paused; focus on it moves to Wi-Fi when it goes. */
    private void showMediaPill(boolean show) {
        View pill = pills[PILL_MEDIA];
        if ((pill.getVisibility() == View.VISIBLE) == show) return;
        pill.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show && topIdx == PILL_MEDIA) {
            topIdx = PILL_WIFI;
            applyFocus(false);
        }
        updateHintBar();
    }

    private int firstPill() {
        return pills[PILL_MEDIA].getVisibility() == View.VISIBLE ? PILL_MEDIA : PILL_WIFI;
    }

    /**
     * The remote's rewind and fast-forward keys (and skip back / forward, on remotes that have those) on the
     * home screen: previous and next song or video in what's playing or paused. Players often ignore those
     * keys from the background (Spotify does), while they all take previous and next. One step per press,
     * however long it's held. Anything else (nothing loaded, or a player without previous/next) goes on to
     * the system as before.
     */
    private boolean skipKey(KeyEvent event) {
        int key = event.getKeyCode();
        boolean next = key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD;
        if (!next && key != KeyEvent.KEYCODE_MEDIA_REWIND && key != KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD) return false;
        PlaybackState state = media == null ? null : media.getPlaybackState();
        if (state == null || media.getMetadata() == null) return false;
        if (!mediaActive(state) && state.getState() != PlaybackState.STATE_PAUSED) return false;
        long need = next ? PlaybackState.ACTION_SKIP_TO_NEXT : PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        if ((state.getActions() & need) == 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (next) media.getTransportControls().skipToNext();
            else media.getTransportControls().skipToPrevious();
        }
        return true; // its up and repeats too, so the system doesn't act on the same press
    }

    private void openMediaApp() {
        String pkg = media != null ? media.getPackageName() : null;
        if (pkg == null) {
            notice(getString(R.string.media_nothing));
            return;
        }
        PackageManager pm = getPackageManager();
        Intent open = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (open == null) open = pm.getLaunchIntentForPackage(pkg);
        if (open == null) {
            notice(getString(R.string.notice_cant_open_app));
            return;
        }
        launch(open);
    }

    // ---------------------------------------------------------------- clock, wifi, wallpaper

    /**
     * Moves the clock so the tops of its digits are level with the top of the pills on the right,
     * and its left edge is as far from the screen's edge as the last pill is from the right one
     * (the date under it, as wide as the time). Measured from the font, so it holds whatever
     * the digits' size.
     */
    private void alignClock() {
        Rect digits = new Rect();
        clock.getPaint().getTextBounds("0123456789", 0, 10, digits);
        float digitsTop = header.getTop() + clock.getTop() + clock.getBaseline() + digits.top;
        header.setTranslationY(pillRow.getTop() - digitsTop);
        // Left edge from what the time shows now: a "1" starts further in than a "0"
        CharSequence time = clock.getText();
        Rect ink = new Rect();
        clock.getPaint().getTextBounds(time.toString(), 0, time.length(), ink);
        float rightGap = ((View) pillRow.getParent()).getWidth() - pillRow.getRight();
        float inkLeft = header.getLeft() + clock.getLeft() + clock.getPaddingLeft() + ink.left;
        header.setTranslationX(rightGap - inkLeft);
        // The date exactly as wide as the time, in every language: drawn at its layout size and
        // scaled from its first letter (a scale, not a new text size, so nothing lays out again
        // and a long date is never cut off), with that letter on the time's left edge
        CharSequence day = date.getText();
        Rect dateInk = new Rect();
        date.getPaint().getTextBounds(day.toString(), 0, day.length(), dateInk);
        if (dateInk.width() <= 0 || ink.width() <= 0) return;
        float scale = (float) ink.width() / dateInk.width();
        float inkStart = date.getPaddingLeft() + dateInk.left;
        date.setPivotX(inkStart);
        date.setPivotY(0);
        date.setScaleX(scale);
        date.setScaleY(scale);
        float timeLeft = clock.getLeft() + clock.getPaddingLeft() + ink.left;
        date.setTranslationX(timeLeft - (date.getLeft() + inkStart));
    }

    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { main.post(HomeActivity.this::updateWifi); }
        @Override public void onLost(Network n) { main.post(HomeActivity.this::updateWifi); }
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) { main.post(HomeActivity.this::updateWifi); }
    };

    private void updateWifi() {
        Network network = connectivity.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        String text;
        int icon = R.drawable.ic_wifi; // Wi-Fi and any other connection keep the Wi-Fi fan
        if (caps == null) {
            text = getString(R.string.net_offline);
            icon = R.drawable.ic_wifi_off;
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            text = getString(R.string.net_ethernet);
            icon = R.drawable.ic_ethernet;
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            WifiInfo info = wifiManager.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid == null || ssid.equals(WifiManager.UNKNOWN_SSID) || ssid.isEmpty()) {
                text = getString(R.string.net_wifi); // name hidden: location permission or location mode is off
            } else {
                text = ssid.startsWith("\"") && ssid.endsWith("\"") ? ssid.substring(1, ssid.length() - 1) : ssid;
            }
        } else {
            text = getString(R.string.net_connected);
        }
        pills[PILL_WIFI].setContentDescription(text); // icon only: the name is still there for TalkBack
        if (icon != wifiIconRes) {
            wifiIconRes = icon;
            wifiIcon.setImageResource(icon);
        }
        if (peekPill == PILL_WIFI) showNetworkPeek();
    }

    /**
     * Network pill, focus resting on it: a status-only peek. Wi-Fi: its name with a green dot, under it the standard,
     * band and signal. Ethernet: a green dot and the port's link speed when the TV reports it.
     * Offline: a red dot. Nothing in it can be selected; OK on the pill still opens the Wi-Fi settings.
     */
    private void showNetworkPeek() {
        List<MenuItem> items = new ArrayList<>();
        Network network = connectivity.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        if (caps == null) {
            items.add(new MenuItem(SettingsMenus.withDot(this, getString(R.string.net_offline), false), null));
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            items.add(new MenuItem(SettingsMenus.withDot(this, getString(R.string.net_ethernet), true),
                    ethernetSpeed(network), null));
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            WifiInfo info = wifiManager.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid == null || ssid.equals(WifiManager.UNKNOWN_SSID) || ssid.isEmpty()) {
                // Name hidden (no location permission, or the TV's location service is off): no peek
                if (peekPill == PILL_WIFI) hidePeek();
                return;
            }
            String name = ssid.startsWith("\"") && ssid.endsWith("\"") ? ssid.substring(1, ssid.length() - 1) : ssid;
            items.add(new MenuItem(SettingsMenus.withDot(this, name, true), wifiDetail(info), null));
        } else {
            items.add(new MenuItem(SettingsMenus.withDot(this, getString(R.string.net_connected), true), null));
        }
        openMenu(pills[PILL_WIFI], items, true);
    }

    /** "5 GHz | Wi-Fi 6 | Signal 66%": whichever of the three the TV reports (null if none). */
    private String wifiDetail(WifiInfo info) {
        if (info == null) return null;
        int freq = info.getFrequency();
        List<String> parts = new ArrayList<>();
        String band = wifiBand(freq);
        if (band != null) parts.add(band);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            String standard = wifiStandard(info.getWifiStandard(), freq);
            if (standard != null) parts.add(standard);
        }
        int rssi = info.getRssi();
        if (rssi < 0 && rssi > -127) { // -127 = no reading
            parts.add(getString(R.string.net_signal, Math.max(0, Math.min(100, 2 * (rssi + 100)))));
        }
        return parts.isEmpty() ? null : TextUtils.join(" | ", parts);
    }

    /** WifiInfo.getWifiStandard() (API 30) as its Wi-Fi Alliance name; Wi-Fi 6 on 6 GHz is Wi-Fi 6E. */
    private static String wifiStandard(int standard, int freq) {
        switch (standard) {
            case 1: // WIFI_STANDARD_LEGACY: 802.11a on 5 GHz, b/g on 2.4 GHz
                return freq >= 4900 && freq < 5925 ? "802.11a" : "802.11b/g";
            case 4: return "Wi-Fi 4"; // 802.11n
            case 5: return "Wi-Fi 5"; // 802.11ac
            case 6: return freq >= 5925 && freq <= 7125 ? "Wi-Fi 6E" : "Wi-Fi 6"; // 802.11ax
            case 7: return "WiGig"; // 802.11ad, 60 GHz
            case 8: return "Wi-Fi 7"; // 802.11be (API 33)
            default: return null; // unknown
        }
    }

    private static String wifiBand(int freq) {
        if (freq >= 2400 && freq < 2500) return "2.4 GHz";
        if (freq >= 4900 && freq < 5925) return "5 GHz";
        if (freq >= 5925 && freq <= 7125) return "6 GHz";
        if (freq >= 57000 && freq <= 71000) return "60 GHz";
        if (freq >= 750 && freq < 1000) return "900 MHz"; // 802.11ah (Wi-Fi HaLow)
        return null;
    }

    /** The Ethernet port's negotiated speed from /sys/class/net/<port>/speed ("1 Gbps"), or null if unreadable. */
    private String ethernetSpeed(Network network) {
        LinkProperties link = connectivity.getLinkProperties(network);
        String port = link == null || link.getInterfaceName() == null ? "eth0" : link.getInterfaceName();
        try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.FileReader("/sys/class/net/" + port + "/speed"))) {
            int mbps = Integer.parseInt(in.readLine().trim());
            if (mbps <= 0) return null;
            if (mbps < 1000) return mbps + " Mbps";
            return (mbps % 1000 == 0 ? String.valueOf(mbps / 1000) : String.format(Locale.US, "%.1f", mbps / 1000f)) + " Gbps";
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Bluetooth pill, focus resting on it: a status-only peek of the paired devices, a green dot by each one
     * connected now and a red dot by the rest. Whether a device is connected comes from the hidden
     * isConnected(), else from the public A2DP / Headset / Bluetooth LE lists; if neither can be asked
     * (or Bluetooth can't be read at all) there is no peek rather than a guess. OK on the pill still
     * opens the Bluetooth settings.
     */
    private void showBluetoothPeek() {
        List<MenuItem> items = new ArrayList<>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try {
            if (adapter == null) {
                items = null; // no Bluetooth on this TV
            } else if (!adapter.isEnabled()) {
                items.add(new MenuItem(getString(R.string.bluetooth_off), null));
            } else {
                List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
                java.util.Set<BluetoothDevice> fallback = null;
                List<MenuItem> on = new ArrayList<>(), off = new ArrayList<>(); // connected ones first
                for (BluetoothDevice device : devices) {
                    Boolean connected = hiddenIsConnected(device);
                    if (connected == null) {
                        if (fallback == null) fallback = publicConnected(adapter);
                        if (fallback == null) { items = null; break; } // can't tell: no peek
                        connected = fallback.contains(device);
                    }
                    String name = device.getName();
                    if (name == null || name.trim().isEmpty()) name = device.getAddress();
                    MenuItem row = new MenuItem(name, null);
                    row.endIcon = SettingsMenus.dot(this, connected); // at the right edge: every row's dot lines up
                    (connected ? on : off).add(row);
                }
                if (items != null) {
                    items.addAll(on);
                    items.addAll(off);
                    if (items.isEmpty()) items.add(new MenuItem(getString(R.string.bluetooth_none), null));
                }
            }
        } catch (SecurityException e) { // Android 12+ without BLUETOOTH_CONNECT (ADB Shell › Set up permissions gives it)
            items = null;
        }
        if (items == null) {
            if (peekPill == PILL_BLUETOOTH) hidePeek();
            return;
        }
        openMenu(pills[PILL_BLUETOOTH], items, true);
    }

    /** BluetoothDevice.isConnected(): hidden, but callable from Android 7 to 11 at least; null if it can't be asked. */
    private static Boolean hiddenIsConnected(BluetoothDevice device) {
        try {
            Object result = BluetoothDevice.class.getMethod("isConnected").invoke(device);
            return result instanceof Boolean ? (Boolean) result : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** A2DP (speakers, headphones) and Headset proxies for publicConnected; bound the first time they're needed. */
    private android.bluetooth.BluetoothProfile a2dpProxy, headsetProxy;
    private boolean profilesRequested;
    private final android.bluetooth.BluetoothProfile.ServiceListener profileListener =
            new android.bluetooth.BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, android.bluetooth.BluetoothProfile proxy) {
                    if (profile == android.bluetooth.BluetoothProfile.A2DP) a2dpProxy = proxy; else headsetProxy = proxy;
                    if (zone == TOP && topIdx == PILL_BLUETOOTH && !menuOpen) showBluetoothPeek(); // now it can tell
                }
                @Override public void onServiceDisconnected(int profile) {
                    if (profile == android.bluetooth.BluetoothProfile.A2DP) a2dpProxy = null; else headsetProxy = null;
                }
            };

    /**
     * The devices connected as speakers / headphones (A2DP), headsets, or Bluetooth LE (remotes),
     * through public APIs only; null until at least the A2DP or Headset list can be read.
     */
    private java.util.Set<BluetoothDevice> publicConnected(BluetoothAdapter adapter) {
        if (!profilesRequested) {
            profilesRequested = true;
            try {
                adapter.getProfileProxy(this, profileListener, android.bluetooth.BluetoothProfile.A2DP);
                adapter.getProfileProxy(this, profileListener, android.bluetooth.BluetoothProfile.HEADSET);
            } catch (Exception ignored) {
            }
        }
        java.util.Set<BluetoothDevice> out = new java.util.HashSet<>();
        boolean answered = false;
        for (android.bluetooth.BluetoothProfile proxy : new android.bluetooth.BluetoothProfile[] {a2dpProxy, headsetProxy}) {
            if (proxy == null) continue;
            try {
                out.addAll(proxy.getConnectedDevices());
                answered = true;
            } catch (Exception ignored) {
            }
        }
        if (!answered) return null;
        try {
            android.bluetooth.BluetoothManager manager = getSystemService(android.bluetooth.BluetoothManager.class);
            //noinspection MissingPermission (a SecurityException is caught below)
            if (manager != null) out.addAll(manager.getConnectedDevices(android.bluetooth.BluetoothProfile.GATT));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void closeProfileProxies() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try {
            if (adapter != null && a2dpProxy != null) adapter.closeProfileProxy(android.bluetooth.BluetoothProfile.A2DP, a2dpProxy);
            if (adapter != null && headsetProxy != null) adapter.closeProfileProxy(android.bluetooth.BluetoothProfile.HEADSET, headsetProxy);
        } catch (Exception ignored) {
        }
        a2dpProxy = headsetProxy = null;
        profilesRequested = false;
    }

    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateBluetooth();
            if (peekPill == PILL_BLUETOOTH) main.postDelayed(HomeActivity.this::showBluetoothPeek, 500); // isConnected settles a moment later
        }
    };

    /** The Bluetooth pill: one icon while Bluetooth is on, a crossed-out one while it is off (or the TV has none). */
    private void updateBluetooth() {
        boolean on = false;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try {
            on = adapter != null && adapter.isEnabled();
        } catch (SecurityException e) {
            on = true; // Android 12+ without BLUETOOTH_CONNECT (ADB Shell › Set up permissions gives it): can't tell
        }
        bluetoothIcon.setImageResource(on ? R.drawable.ic_bluetooth : R.drawable.ic_bluetooth_off);
        bluetoothIcon.setAlpha(on ? 0.9f : 0.6f);
        pills[PILL_BLUETOOTH].setContentDescription(getString(on ? R.string.bluetooth_on : R.string.bluetooth_off));
    }

    /** Bluetooth pill › Select: the TV's Bluetooth (remotes, headphones) page, else its main settings. */
    private void openBluetoothSettings() {
        // Android's own Bluetooth page; Fire OS has none and calls it "Controllers and Bluetooth Devices"
        for (String action : new String[] {Settings.ACTION_BLUETOOTH_SETTINGS,
                "android.settings.CONTROLLERS_SETTINGS", "com.amazon.device.settings.action.CONTROLLERS"}) {
            try {
                startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
            }
        }
        settingsMenus.openSystemSettings();
    }

    // ---------------------------------------------------------------- Advanced Settings (QR pill, phone page)

    private static final int QR_DP = 200, QR_PANEL_DP = 300, QR_MIN_DP = 140, QR_FLOOR_DP = 120, QR_TEXT_DP = 260, QR_TEXT_MAX_DP = 560;
    /** The centred panel (What's new, release notes): its width, and the room its title, buttons and margins take. */
    private static final int CENTER_PANEL_DP = 640, CENTER_CHROME_DP = 230;
    private static final int NOTE_DP = 340; // a note under a settings menu wraps at this width
    /** The next openMenu draws the centred panel (see openCentered). */
    private boolean centerNext;
    /** OK is ignored in the menu before this (uptime ms): see SettingsMenus.Host.holdOk. */
    private long menuOkNotBefore;
    /** The QR panel is the open menu: phone-page news (started, phone connected) redraws it. */
    private boolean qrOpen;
    /** The next openMenu replaces the open menu's rows in place (no fade): a refresh, not a new menu. */
    private boolean menuRefresh;
    private boolean qrRunning, qrPhone, qrStarting;
    private String qrUrl, qrAddress, qrReason;
    private Bitmap qrBitmap;
    private String qrBitmapFor;

    /** QR pill › OK: starts the phone page's server and shows the code to scan. */
    private void openQrPanel() {
        if (!qrRunning) {
            qrStarting = true;
            qrReason = null;
        }
        WebService.start(this);
        showQrPanel(false);
    }

    private void showQrPanel(boolean refresh) {
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.caption(getString(R.string.qr_caption)));
        if (qrRunning && qrUrl != null) {
            if (!qrUrl.equals(qrBitmapFor)) {
                qrBitmap = qrBitmap(qrUrl);
                qrBitmapFor = qrUrl;
            }
            if (qrBitmap != null) items.add(MenuItem.picture(getString(R.string.qr_caption), qrBitmap));
            items.add(new MenuItem(getString(R.string.qr_scan), qrAddress, null));
            items.add(new MenuItem(getString(qrPhone ? R.string.qr_phone_connected : R.string.qr_same_wifi), null));
        } else if (qrStarting) {
            items.add(new MenuItem(getString(R.string.qr_starting), null));
        } else if ("offline".equals(qrReason)) {
            items.add(new MenuItem(getString(R.string.qr_offline), null));
        } else if ("guessing".equals(qrReason)) {
            items.add(new MenuItem(getString(R.string.notice_web_guessing), null));
        } else {
            items.add(new MenuItem(getString(R.string.qr_failed), null));
        }
        items.add(MenuItem.divider());
        if (qrRunning && qrPhone) items.add(new MenuItem(getString(R.string.qr_disconnect), () -> WebService.releasePhone(this)));
        items.add(new MenuItem(getString(R.string.qr_done), () -> { }));
        menuRefresh = refresh;
        int keep = refresh ? menuIdx : -1;
        String keepLabel = keep >= 0 && keep < menuEntries.size() ? String.valueOf(menuEntries.get(keep).label) : null;
        openMenu(pills[PILL_QR], items);
        qrOpen = true;
        if (keepLabel != null) { // the same choice stays selected when the panel redraws
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).action != null && keepLabel.equals(String.valueOf(items.get(i).label))) {
                    menuIdx = i;
                    updateMenuSelection();
                    break;
                }
            }
        }
    }

    /** The code, one pixel per module plus the 4-module white quiet zone; drawn scaled up without smoothing. */
    private static Bitmap qrBitmap(String text) {
        try {
            QrCode qr = QrCode.encode(text, QrCode.ECC_M);
            int quiet = 4, n = qr.size, side = n + quiet * 2;
            int[] px = new int[side * side];
            java.util.Arrays.fill(px, Color.WHITE);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    if (qr.get(x, y)) px[(y + quiet) * side + x + quiet] = Color.BLACK;
                }
            }
            return Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** News from the phone page's server (its state) and from the phone page itself (something changed). */
    /** The configuration the screen was laid out for (see onConfigurationChanged). */
    private android.content.res.Configuration layoutConfig;

    /**
     * The manifest keeps this activity alive through config changes (a launcher should not restart for a
     * keyboard or a locale blip), but a new density or screen size (display size setting, a switch to a
     * 4K UI) needs every view measured again: rebuild the screen only then.
     */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        android.content.res.Configuration was = layoutConfig;
        layoutConfig = new android.content.res.Configuration(c);
        // The layout follows the screen's pixels, not the system's density (fixedLayout): a new density alone
        // (Display size) changes nothing here; a new screen size lays it out again
        if (was != null && (screenPx(c, true) != screenPx(was, true) || screenPx(c, false) != screenPx(was, false))) {
            SafeMode.ready(getFilesDir()); // a restart we asked for is not a crash
            recreate();
        }
    }

    /** The screen's width or height in pixels, to the nearest 8 (dp sizes are rounded). */
    private static int screenPx(android.content.res.Configuration c, boolean width) {
        return Math.round((width ? c.screenWidthDp : c.screenHeightDp) * c.densityDpi / 160f / 8f);
    }

    private final BroadcastReceiver webReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (WebService.ACTION_STATE.equals(intent.getAction())) {
                qrStarting = false;
                qrRunning = intent.getBooleanExtra("running", false);
                qrPhone = intent.getBooleanExtra("phone", false);
                qrReason = intent.getStringExtra("reason");
                qrUrl = intent.getStringExtra("url");
                qrAddress = intent.getStringExtra("address");
                if (qrOpen && menuOpen) showQrPanel(true);
                else if ("guessing".equals(qrReason)) notice(getString(R.string.notice_web_guessing));
                return;
            }
            if (WebService.ACTION_DO.equals(intent.getAction())) {
                fromPhone(intent);
                return;
            }
            String what = intent.getStringExtra("what");
            if ("updates".equals(what)) { // daily checks switched on or off from the phone
                showUpdateDot();
                if (Updater.enabled(HomeActivity.this)) checkForUpdate(false);
                return;
            }
            if ("language".equals(what) || "all".equals(what)) {
                SafeMode.ready(getFilesDir()); // a restart we asked for is not a crash
                recreate();
                return;
            }
            if ("apps".equals(what)) {
                if (moving) reloadAfterMove = true; // the tile being carried keeps its place until it's set down
                else loadApps();
            } else {
                look.apply(false); // background, settings
                applyDockStyle();
            }
        }
    };

    /**
     * What the phone page's More tab asks the TV to do (WebApi sends it; only Glass Pro Launcher
     * itself can): the same things as Settings › Screensaver, Updates and ADB Shell.
     */
    private void fromPhone(Intent intent) {
        String what = intent.getStringExtra("do");
        if (what == null) return;
        switch (what) {
            case "screensaver":
                ScreensaverActivity.start(this);
                break;
            case "updateCheck":
                checkForUpdate(true);
                break;
            case "updateInstall": {
                Updater.Release update = Updater.available(this);
                if (update != null) installUpdate(update);
                else checkForUpdate(true);
                break;
            }
            case "ghFollow": case "ghAsset": case "ghChannel": case "ghUnfollow": {
                // GitHub apps: only this process writes github.json; the phone page reads it back
                String pkg = intent.getStringExtra("pkg"), value = intent.getStringExtra("value");
                if (pkg == null) break;
                Context app = getApplicationContext();
                GitHubApps.net.execute(() -> {
                    if (what.equals("ghFollow") && value != null) GitHubApps.follow(app, pkg, value);
                    else if (what.equals("ghAsset") && value != null) GitHubApps.chooseAsset(app, pkg, value);
                    else if (what.equals("ghChannel") && value != null) GitHubApps.chooseChannel(app, pkg, value.equals("beta"));
                    else if (what.equals("ghUnfollow")) GitHubApps.unfollow(app, pkg);
                    main.post(this::showUpdateDot);
                });
                break;
            }
            case "ghCheck":
                checkGitHub();
                break;
            case "ghInstall": {
                String pkg = intent.getStringExtra("pkg");
                for (GitHubApps.Sub s : GitHubApps.updates(this)) if (s.pkg.equals(pkg)) installGitHub(s);
                break;
            }
            case "adbSetup":
                adbShell.setUp();
                break;
            case "adbRun": {
                String id = intent.getStringExtra("id"), cmd = intent.getStringExtra("cmd");
                if (id == null || cmd == null) break;
                java.io.File out = new java.io.File(getFilesDir(), WebApi.ADB_RESULT);
                adbShell.runForPhone(cmd, output -> io.execute(() -> {
                    try {
                        Store.writeText(out, new org.json.JSONObject().put("id", id).put("output", output).toString());
                    } catch (Exception ignored) {
                    }
                }));
                break;
            }
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- device tier (measured)

    private static final long READY_AFTER_MS = 5000;
    /** Up and drawing for READY_AFTER_MS: this start did not crash (see SafeMode). */
    private final Runnable markReady = () -> {
        File files = getFilesDir();
        io.execute(() -> SafeMode.ready(files));
    };

    private android.os.HandlerThread frameThread;
    private android.view.Window.OnFrameMetricsAvailableListener frameListener;
    private int framesSeen, framesLate;
    /** When a remote button was last pressed (uptime ms): only frames soon after one are measured. */
    private volatile long lastKeyAt;
    /** Frames up to this long after a button press count: the focus moving, a menu opening, the page sliding. */
    private static final long MEASURE_AFTER_KEY_MS = 2000;

    /**
     * Counts frames drawn late (over 1.5 refresh intervals; from Android 12 also a GPU time over one
     * interval). Only frames drawn while the TV is in use count, up to 2 seconds after a button press:
     * a video background alone keeps drawing frames that say little about how the home screen feels.
     * Every WINDOW_FRAMES such frames the share that were late goes to DeviceTier, which lowers the
     * tier after steady trouble and suggests a higher one after a long smooth run.
     */
    private void startFrameMetrics() {
        float hz = getWindowManager().getDefaultDisplay().getRefreshRate();
        long interval = (long) (1_000_000_000L / (hz > 1 ? hz : 60f));
        long late = interval * 3 / 2;
        frameThread = new android.os.HandlerThread("frames", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        frameThread.start();
        File files = getFilesDir();
        Context app = getApplicationContext();
        frameListener = (window, metrics, dropped) -> {
            if (android.os.Build.VERSION.SDK_INT >= 26 && metrics.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1) return;
            if (android.os.SystemClock.uptimeMillis() - lastKeyAt > MEASURE_AFTER_KEY_MS) return; // idle: not counted
            framesSeen++;
            boolean gpuLate = android.os.Build.VERSION.SDK_INT >= 31
                    && metrics.getMetric(android.view.FrameMetrics.GPU_DURATION) > interval;
            if (gpuLate || metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION) > late) framesLate++;
            if (framesSeen < DeviceTier.WINDOW_FRAMES) return;
            float ratio = framesLate / (float) framesSeen;
            framesSeen = 0;
            framesLate = 0;
            try {
                DeviceTier.Measured m = DeviceTier.Measured.load(files);
                String before = m.tier;
                DeviceTier.Specs specs = DeviceTier.read(app);
                Advanced adv = Advanced.load(files);
                String measuredAt = DeviceTier.effective(adv, specs, m);
                boolean changed = DeviceTier.recordWindow(m, specs, adv, ratio);
                int percent = Math.round(ratio * 100);
                if (m.lastLate != percent || !measuredAt.equals(m.lateTier)) {
                    m.lastLate = percent; // the phone page warns if a level picked by hand is struggling
                    m.lateTier = measuredAt;
                    changed = true;
                }
                if (changed) m.save(files);
                if (m.tier != null && !m.tier.equals(before)) main.post(() -> {
                    look.apply(false); // a lower tier may turn live frost off
                    highlight.setLiquid(look.glassExtras());
                    showTierNotice();
                });
            } catch (Exception ignored) {
            }
        };
        try {
            getWindow().addOnFrameMetricsAvailableListener(frameListener, new Handler(frameThread.getLooper()));
        } catch (RuntimeException e) {
            frameListener = null;
        }
    }

    private void stopFrameMetrics() {
        if (frameListener != null) {
            try {
                getWindow().removeOnFrameMetricsAvailableListener(frameListener);
            } catch (RuntimeException ignored) {
            }
            frameListener = null;
        }
        if (frameThread != null) frameThread.quitSafely();
        frameThread = null;
    }

    /** The tier was lowered by itself: said once, the next time the home screen shows. */
    private void showTierNotice() {
        File files = getFilesDir();
        io.execute(() -> {
            DeviceTier.Measured m = DeviceTier.Measured.load(files);
            if (!m.droppedNotice) return;
            m.droppedNotice = false;
            try {
                m.save(files);
            } catch (Exception ignored) {
            }
            main.postDelayed(() -> notice(getString(R.string.notice_tier_lowered)), 900);
        });
    }

    // ---------------------------------------------------------------- helpers

    /** Changes whenever dock.txt or hidden.txt is added, edited or removed. */
    private long configStamp() {
        long stamp = 0;
        for (String name : new String[] {"dock.txt", "hidden.txt", "order.txt", "names.txt", "icons", Advanced.FILE}) {
            File f = new File(getFilesDir(), name);
            if (f.exists()) stamp = stamp * 31 + f.lastModified() + f.length(); // a folder's time changes as icons come and go
        }
        return stamp;
    }

    private void afterLayout(Runnable r) {
        root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                r.run();
            }
        });
        root.requestLayout();
    }

    private int rowHeight() { return Tiles.cellHeight(getResources().getDisplayMetrics().density, cellScale); }

    /**
     * How far the grid is really scrolled, read from a laid-out tile (every row is rowHeight tall).
     * A running total of onScrolled deltas drifted: a relayout or restored state can move the grid
     * without reporting it, and with 4 rows (one clamped scroll value) the drift never self-corrected,
     * so the highlight sat a row-fraction away from the focused tile.
     */
    private int gridScrollOffset() {
        RecyclerView.LayoutManager lm = grid.getLayoutManager();
        if (lm == null) return 0;
        for (int i = 0; i < lm.getChildCount(); i++) {
            View child = lm.getChildAt(i);
            int pos = child == null ? RecyclerView.NO_POSITION : lm.getPosition(child);
            if (pos == RecyclerView.NO_POSITION) continue;
            return (pos / columns) * rowHeight() - (lm.getDecoratedTop(child) - grid.getPaddingTop());
        }
        return 0; // nothing laid out: the grid is at the top
    }

    private int maxGridScroll() {
        int rows = (gridApps.size() + columns - 1) / columns;
        return Math.max(0, rows * rowHeight() + grid.getPaddingBottom() - grid.getHeight());
    }

    private float dp(float v) { return v * density; }

    private static int clamp(int v, int min, int max) { return max < min ? min : Math.max(min, Math.min(max, v)); }
}
