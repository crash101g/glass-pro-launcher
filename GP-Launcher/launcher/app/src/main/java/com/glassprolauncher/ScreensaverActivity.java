package com.glassprolauncher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.VideoView;

import androidx.webkit.WebViewAssetLoader;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The koi pond screensaver: nagomi (screensaver/nagomi, built into assets/nagomi) in a WebView.
 * Every start gets a new random pond; its sky follows the real time of day and weather
 * (PondWeather), and 1 in 20 ponds has a giant koi. Any key closes it.
 *
 * Started by HomeButtonService after the idle time set in Glass's Settings menu, by
 * "Preview now", or on demand from the Koi Pond tile (Glass's grid) or entry (Fire TV's Your Apps). Debug extras for screenshots: --es weather moonlight --ez rain true --ez giant true.
 *
 * Runs in its own process (":pond", see the manifest) so the WebView never loads into the process
 * of HomeButtonService. Nothing here may rely on static state shared with the rest of Glass.
 */
public class ScreensaverActivity extends Activity {

    private static final String TAG = "Screensaver";
    private static final long WEATHER_REFRESH = 15 * 60_000L;
    private static final int GIANT_ODDS = 20;

    /**
     * Hardened fork: Settings › Screensaver › Aerial videos, a runtime opt-in (off by default). Streams Apple's
     * aerial videos (1080p H.264) from sylvan.apple.com, the only host Glass trusts Apple's own root CA for
     * (res/xml/network_security_config.xml). A file, not a preference: this activity runs in its own process.
     */
    static final String AERIAL_FILE = "aerial-screensaver.on";
    private static final String APPLE = "https://sylvan.apple.com/itunes-assets/";
    private static final String[] AERIALS = {
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A007_C017_01156B_v02_SDR_PS_20180925_SDR_2K_AVC.mov", // San Francisco
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_N008_C009_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov", // New York
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_L010_C006_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov", // London
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_LA_A005_C009_PSNK_ALT_v09_SDR_PS_201809134_SDR_2K_AVC.mov", // Los Angeles
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_DB_D002_C003_PSNK_v04_SDR_PS_20180914_SDR_2K_AVC.mov", // Dubai
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_H007_C003_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov", // Hawaii
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/I005_C008_CROP_SDR_2K_AVC.mov", // Iceland
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GL_G002_C002_PSNK_v03_SDR_PS_20180925_SDR_2K_AVC.mov", // Greenland
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/S003_C020_SDR_2K_AVC.mov", // Scotland
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/P006_C002_UHD_SDR_2K_AVC.mov", // Patagonia
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/Y011_C001_SDR_2K_AVC.mov", // Yosemite
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/G010_C026_UHD_SDR_v02_2K_AVC.mov", // Grand Canyon
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/R013_C039_F01_2K_AVC.mov", // Redwoods
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M012_C065_S04_2K_AVC.mov", // Monument Valley, Utah
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A105_C003_0212CT_FLARE_v10_SDR_PS_FINAL_20180711_SDR_2K_AVC.mov", // New Zealand
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT110_112NC_364D_1054_AURORA_ANTARTICA__COMP_FINAL_v34_PS_SDR_20181107_SDR_2K_AVC.mov", // Antarctica
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT308_139K_142NC_CARIBBEAN_DAY_v09_SDR_FINAL_22062018_SDR_2K_AVC.mov", // Caribbean Day
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/g201_WH_D004_L014_SDR_20191031_SDR_2K_AVC.mov", // Humpback Whale
    };

    static boolean aerial(Context context) {
        return new File(context.getFilesDir(), AERIAL_FILE).isFile();
    }

    static void setAerial(Context context, boolean on) {
        File f = new File(context.getFilesDir(), AERIAL_FILE);
        try {
            if (on) f.createNewFile(); else f.delete();
        } catch (Exception ignored) {
        }
    }

    private VideoView video;
    private final List<String> playlist = new ArrayList<>();
    private int failures;

    /** Next video, in a new random order each round; 3 failures in a row (offline) close the screensaver. */
    private void playNext() {
        if (playlist.isEmpty()) {
            playlist.addAll(Arrays.asList(AERIALS));
            Collections.shuffle(playlist);
        }
        video.setVideoURI(Uri.parse(APPLE + playlist.remove(0)));
        video.start();
    }

    private void startAerial() {
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        box.addView(video, new FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER));
        video.setOnPreparedListener(mp -> { failures = 0; mp.setVolume(0f, 0f); });
        video.setOnCompletionListener(mp -> playNext());
        video.setOnErrorListener((mp, what, extra) -> {
            Log.w(TAG, "aerial video failed: " + what + "/" + extra);
            if (++failures >= 3) finish(); else playNext();
            return true;
        });
        setContentView(box);
        playNext();
    }

    static void start(Context context) {
        context.startActivity(new Intent(context, ScreensaverActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private WebView web;
    private int seed;
    private boolean pinnedLook; // weather forced by a debug extra: no live updates
    private String shownLook; // what the pond shows now, as PondWeather.Look.toString()
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        // Keep the screen on only as long as the stick would normally stay awake, then let it sleep
        long sleepAfter = Settings.System.getLong(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 15 * 60_000L);
        main.postDelayed(() -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON), sleepAfter);

        Intent in = getIntent();
        if (aerial(this) && !in.hasExtra("weather")) { // the weather extra previews the pond (debug)
            Log.i(TAG, "aerial videos");
            startAerial();
            return;
        }
        Random random = new Random();
        seed = random.nextInt(Integer.MAX_VALUE);
        boolean giant = in.hasExtra("giant") ? in.getBooleanExtra("giant", false) : random.nextInt(GIANT_ODDS) == 0;
        PondWeather.Look look = PondWeather.current(this, seed);
        if (in.hasExtra("weather")) {
            look = new PondWeather.Look(in.getStringExtra("weather"), in.getBooleanExtra("rain", false));
            pinnedLook = true;
        }
        shownLook = look.toString();
        Log.i(TAG, "seed " + seed + ", " + look + (giant ? ", giant koi" : ""));

        WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setAlpha(0f);
        web.setFocusable(false); // keys go to this activity, which closes on any of them
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assets.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                // A moment for the first frames to draw, then fade the pond in from black
                view.animate().alpha(1f).setStartDelay(400).setDuration(1200).start();
            }
        });
        setContentView(web);
        web.loadUrl(new Uri.Builder().scheme("https").authority(WebViewAssetLoader.DEFAULT_DOMAIN)
                .path("/assets/nagomi/index.html")
                .appendQueryParameter("seed", String.valueOf(seed))
                .appendQueryParameter("weather", look.preset)
                .appendQueryParameter("rain", look.rain ? "1" : "0")
                .appendQueryParameter("giant", giant ? "1" : "0")
                .build().toString());

        if (!pinnedLook) refreshWeather.run();
    }

    /** Fetches fresh weather off the main thread and pushes the look to the pond if it changed. */
    private final Runnable refreshWeather = new Runnable() {
        @Override public void run() {
            io.execute(() -> {
                PondWeather.refresh(getApplicationContext());
                PondWeather.Look look = PondWeather.current(getApplicationContext(), seed);
                main.post(() -> {
                    if (web == null || look.toString().equals(shownLook)) return;
                    shownLook = look.toString();
                    Log.i(TAG, "weather now " + look);
                    web.evaluateJavascript("window.glassTv && glassTv.setWeather('" + look.preset + "', "
                            + look.rain + ")", null);
                });
            });
            main.postDelayed(this, WEATHER_REFRESH);
        }
    };

    /** Key whose press started here; -1 until one does. */
    private int pressedKey = -1;

    /**
     * Any key closes it. Down is swallowed and the close happens on up, so the app behind never sees half a press.
     * Only an up whose down came here counts: opened from a tile, the tail of that Select press must not close it.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) pressedKey = event.getKeyCode();
        else if (event.getAction() == KeyEvent.ACTION_UP && event.getKeyCode() == pressedKey) finish();
        return true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        finish(); // Home, another app or sleep: a screensaver never waits in the background
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (video != null) video.stopPlayback();
        if (web != null) {
            web.destroy();
            web = null;
        }
    }
}
