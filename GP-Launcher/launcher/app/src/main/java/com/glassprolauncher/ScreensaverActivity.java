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
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT312_162NC_139M_1041_AFRICA_NIGHT_v14_SDR_FINAL_20180706_SDR_2K_AVC.mov", // Africa Night
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A103_C002_0205DG_v12_SDR_FINAL_20180706_SDR_2K_AVC.mov", // Africa and the Middle East
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/AK_A004_C012_SDR_20191217_SDR_2K_AVC.mov", // Alaskan Jellies
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT110_112NC_364D_1054_AURORA_ANTARTICA__COMP_FINAL_v34_PS_SDR_20181107_SDR_2K_AVC.mov", // Antarctica
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A001_C001_120530_v04_SDR_FINAL_20180706_SDR_2K_AVC.mov", // Atlantic Ocean to Spain and France
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT060_117NC_363D_1034_AUSTRALIA_v35_SDR_PS_FINAL_20180731_SDR_2K_AVC.mov", // Australia
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/BO_A018_C029_SDR_20190812_SDR_2K_AVC.mov", // Barracuda
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/BO_A014_C008_SDR_20190719_SDR_2K_AVC.mov", // Bumpheads
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/DL_B002_C011_SDR_20191122_SDR_2K_AVC.mov", // California Dolphins
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/g201_CA_A016_C002_SDR_20191114_SDR_2K_AVC.mov", // California Kelp Forest
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/W015_C010_F01_2K_AVC_cut2.mov", // California State Route 58, Carrizo Plain, California
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/W014_C018_F01_2K_AVC.mov", // California Wildflowers
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT306_139NC_139J_3066_CALI_TO_VEGAS_v08_SDR_PS_20180824_SDR_2K_AVC.mov", // California to Vegas
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A105_C002_v06_SDR_FINAL_25062018_SDR_2K_AVC.mov", // Caribbean
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT308_139K_142NC_CARIBBEAN_DAY_v09_SDR_FINAL_22062018_SDR_2K_AVC.mov", // Caribbean Day
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M010_C005_F02_2K_AVC.mov", // Cathedral Canyon, Lake Powell, Utah
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT329_113NC_396B_1105_CHINA_v04_SDR_FINAL_20180706_F900F2700_SDR_2K_AVC.mov", // China
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/R006_C013_S05_2K_AVC.mov", // China Beach, Curry County, Oregon
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M013_C012_F01_2K_AVC.mov", // Coal Mine Canyon, Arizona
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/CR_A009_C007_SDR_20191113_SDR_2K_AVC.mov", // Costa Rica Dolphins
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/MEX_A006_C008_SDR_20190923_SDR_2K_AVC.mov", // Cownose Rays
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/R010_C003_F02_2K_AVC.mov", // Del Norte Coast Redwoods State Park, California
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_DB_D002_C003_PSNK_v04_SDR_PS_20180914_SDR_2K_AVC.mov", // Dubai
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M012_C023_S04_2K_AVC.mov", // Factory Butte, Wayne County, Utah
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0010_flamecomp_v0007.00735687_edit__SDR_2K_AVC.mov", // Ghansali from Above
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0060_flamecomp_v0003.00815886__SDR_2K_AVC.mov", // Goa Beaches
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0080_flamecomp_v0004.00853686__SDR_2K_AVC.mov", // Goa Coast
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/G010_C026_UHD_SDR_v02_2K_AVC.mov", // Grand Canyon
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/FK_U009_C004_SDR_20191220_SDR_2K_AVC.mov", // Gray Reef Sharks
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GL_G002_C002_PSNK_v03_SDR_PS_20180925_SDR_2K_AVC.mov", // Greenland
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_H007_C003_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov", // Hawaii
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0120_flamecomp_v0011.00400416__SDR_2K_AVC.mov", // Himalayan Peaks
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0090_flamecomp_v0007.00872132__SDR_2K_AVC.mov", // Himalayas Day
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_HK_H004_C013_t9_6M_HB_tag0.mov", // Hong Kong
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/g201_WH_D004_L014_SDR_20191031_SDR_2K_AVC.mov", // Humpback Whale
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/I005_C008_CROP_SDR_2K_AVC.mov", // Iceland
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A083_C002_1130KZ_v04_SDR_PS_FINAL_20180725_SDR_2K_AVC.mov", // Iran and Afghanistan
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT329_117NC_401C_1037_IRELAND_TO_ASIA_v48_SDR_PS_FINAL_20180725_F0F6300_SDR_2K_AVC.mov", // Ireland to Asia
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT329_113NC_396B_1105_ITALY_v03_SDR_FINAL_20180706_SDR_2K_AVC.mov", // Italy to Asia
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/BO_A014_C023_SDR_20190717_F240F3709_SDR_2K_AVC.mov", // Jacks
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/KP_A010_C002_SDR_20190717_SDR_2K_AVC.mov", // Kelp
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT026_363A_103NC_E1027_KOREA_JAPAN_NIGHT_v18_SDR_PS_20180907_SDR_2K_AVC.mov", // Korea and Japan Night
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_LW_L001_C006_PSNK_DENOISE_v02_SDR_PS_FINAL_20180709_SDR_2K_AVC.mov", // Liwa
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_L010_C006_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov", // London
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_LA_A005_C009_PSNK_ALT_v09_SDR_PS_201809134_SDR_2K_AVC.mov", // Los Angeles
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M012_C065_S04_2K_AVC.mov", // Monument Valley, Utah
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_N008_C009_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov", // New York
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT307_136NC_134K_8277_NY_NIGHT_01_v25_SDR_PS_20180907_SDR_2K_AVC.mov", // New York Night
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A105_C003_0212CT_FLARE_v10_SDR_PS_FINAL_20180711_SDR_2K_AVC.mov", // New Zealand
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A050_C004_1027V8_v16_SDR_FINAL_20180706_SDR_2K_AVC.mov", // Nile Delta
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GMT314_139M_170NC_NORTH_AMERICA_AURORA__COMP_v22_SDR_20181206_v12CC_SDR_2K_AVC.mov", // North America Aurora
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M005_C017_F01_2K_AVC.mov", // Olympia Bar, Lake Powell, Utah
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/PA_A004_C003_SDR_20190719_SDR_2K_AVC.mov", // Palau Coral
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/PA_A001_C007_SDR_20190717_SDR_2K_AVC.mov", // Palau Jellies
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/P006_C002_UHD_SDR_2K_AVC.mov", // Patagonia
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/RS_A008_C010_SDR_20191218_SDR_2K_AVC.mov", // Red Sea Coral
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/R013_C039_F01_2K_AVC.mov", // Redwoods
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0070_flamecomp_v0008.00289423__SDR_2K_AVC.mov", // Reservoir Day
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A009_C001_010181A_v09_SDR_PS_FINAL_20180725_SDR_2K_AVC.mov", // Sahara and Italy
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A007_C017_01156B_v02_SDR_PS_20180925_SDR_2K_AVC.mov", // San Francisco
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/S003_C020_SDR_2K_AVC.mov", // Scotland
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/BO_A012_C031_SDR_20190726_SDR_2K_AVC.mov", // Sea Stars
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/SE_A016_C009_SDR_20190717_SDR_2K_AVC.mov", // Seals
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/R004_C012_F01_2K_AVC.mov", // Secret Beach, Brookings, Oregon
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A351_C001_v06_SDR_PS_20180725_SDR_2K_AVC.mov", // South Africa to North Asia
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A114_C001_0305OT_v10_SDR_FINAL_22062018_SDR_2K_AVC.mov", // Southern California to Baja
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/g201_TH_803_A001_8_SDR_20191031_SDR_2K_AVC.mov", // Tahiti Waves
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0100_flamecomp_v0002.00880232__SDR_2K_AVC.mov", // Tea Gardens Day
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0130_flamecomp_v0002.00193199__SDR_2K_AVC.mov", // Tea Gardens Mist
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0040_flamecomp_v0006.00789786__SDR_2K_AVC.mov", // Tea Gardens from Above
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0110_flamecomp_v0002.00896432__SDR_2K_AVC.mov", // The Ganges
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/ann0020_flamecomp_v0003.00776567__SDR_2K_AVC.mov", // Through Himalayas
            "Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M010_C009_F01_2K_AVC.mov", // Twilight, Forbidding, and Cascade Canyon, Lake Powell, Utah
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_A001_C004_1207W5_v23_SDR_FINAL_20180706_SDR_2K_AVC.mov", // West Africa to the Alps
            "Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/Y011_C001_SDR_2K_AVC.mov", // Yosemite
    };

    static boolean aerial(Context context) {
        return new File(context.getFilesDir(), AERIAL_FILE).isFile();
    }

    static void setAerial(Context context, boolean on) {
        setFlag(context, AERIAL_FILE, on);
    }

    /** Hardened fork: Settings › Screensaver › Photos (PhotoShow), also an opt-in. At most one of the two is on. */
    static final String PHOTOS_FILE = "photos-screensaver.on";

    static boolean photos(Context context) {
        return new File(context.getFilesDir(), PHOTOS_FILE).isFile();
    }

    static void setPhotos(Context context, boolean on) {
        setFlag(context, PHOTOS_FILE, on);
    }

    private static void setFlag(Context context, String name, boolean on) {
        File f = new File(context.getFilesDir(), name);
        try {
            if (on) f.createNewFile(); else f.delete();
        } catch (Exception ignored) {
        }
    }

    private PhotoShow photos;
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
        if (photos(this) && !in.hasExtra("weather")) {
            Log.i(TAG, "photos");
            photos = new PhotoShow(this, this::finish);
            setContentView(photos);
            photos.start();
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
     * Any key closes it, except Left and Right while it shows photos (previous, next). Down is swallowed and the close happens on up, so the app behind never sees half a press.
     * Only an up whose down came here counts: opened from a tile, the tail of that Select press must not close it.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (photos != null && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                photos.go(key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            }
            return true;
        }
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
        if (photos != null) photos.stop();
        if (web != null) {
            web.destroy();
            web = null;
        }
    }
}
