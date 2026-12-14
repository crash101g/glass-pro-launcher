package com.glassprolauncher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The home screen's background and glass (Advanced Settings): picture or looping video, frosted
 * panels, the dock glow and the effects resolution. Everything here falls back to the plain look
 * on any failure (a picture that won't decode, a video that won't play, memory running short), so a
 * background can make the home screen plainer but never stop it.
 */
final class Look {

    private final Activity activity;
    private final View root;
    private final ImageView wallpaper;
    private final FrameLayout videoHolder;
    private final View videoDim, glow;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Its own thread: decoding a 4K picture must not hold up app loading on Glass's io thread. */
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final FrostDrawable.Source frostSource = new FrostDrawable.Source();
    private final float density;

    /** The panels that turn frosted, with the background they had before. */
    private final List<View> frostViews = new ArrayList<>();
    private final List<Drawable> plainBackgrounds = new ArrayList<>();
    private final List<float[]> frostStyles = new ArrayList<>(); // radius dp, tint, stroke, stroke width dp, clear tint

    private String loadedKey = "";
    private boolean started;
    private boolean frostOn, liveFrost;
    private SurfaceView videoView;
    /** The video has drawn its first frame, so the still under it is hidden. */
    private boolean videoShowing;
    /** Where frames are copied for the live blur (PixelCopy answers here, off the main thread). */
    private HandlerThread copyThread;
    /** A remote button was pressed this recently (uptime ms): the live blur waits, so the focus moves smoothly. */
    private volatile long lastKeyAt;
    /** The dock and buttons have faded away: nothing frosted is showing, so nothing is blurred. */
    private boolean panelsHidden;
    private MediaPlayer player;
    private Bitmap liveGrab, liveA, liveB;
    private boolean liveBusy;
    /** The CPU blur may run live (high tier); otherwise only the GPU one may. */
    private boolean liveCpuOk;
    /** Android 12+: the GPU blurs the frames (null on older TVs, or if it couldn't start). */
    private GpuBlur gpu;

    Look(Activity activity, View root, ImageView wallpaper, FrameLayout videoHolder, View videoDim, View glow) {
        this.activity = activity;
        this.root = root;
        this.wallpaper = wallpaper;
        this.videoHolder = videoHolder;
        this.videoDim = videoDim;
        this.glow = glow;
        this.density = activity.getResources().getDisplayMetrics().density;
        frostSource.screen = root;
        // The video plays on its own surface under the window; the still stays above it until the first frame
        videoHolder.setTranslationZ(-1f);
    }

    /** A remote button was pressed: the live blur pauses briefly so the focus frame gets the TV to itself. */
    void noteKey() {
        lastKeyAt = SystemClock.uptimeMillis();
    }

    /** The dock and buttons faded away (or came back): no blur is needed while nothing frosted shows. */
    void setPanelsHidden(boolean hidden) {
        panelsHidden = hidden;
    }

    /**
     * A panel that turns frosted when frosted glass is on, and almost see-through with clear glass
     * (clearTint; 0 keeps its normal background, as menus do so their text stays readable).
     */
    void addFrostPanel(View v, float radiusDp, int tint, int stroke, float strokeDp, int clearTint) {
        frostViews.add(v);
        plainBackgrounds.add(v.getBackground());
        frostStyles.add(new float[] {radiusDp, tint, stroke, strokeDp, clearTint});
    }

    private static final int CLEAR_STROKE = 0x40FFFFFF;
    private boolean clearOn;

    /** Clear glass is showing (the home screen adds shadows to text and the focus frame). */
    boolean clear() {
        return clearOn;
    }

    /** Frosted glass is showing (menus add a soft shadow to their words: the tint is light). */
    boolean frost() {
        return frostOn;
    }

    /** Re-reads the settings and files; only what changed is reloaded. force: reload the background even if it looks the same. */
    void apply(boolean force) {
        File files = activity.getFilesDir();
        Advanced adv = Advanced.load(files);
        DeviceTier.Specs specs = DeviceTier.read(activity);
        String tier = DeviceTier.effective(adv, specs, DeviceTier.Measured.load(files));
        File video = Background.video(files), picture = Background.picture(files);
        boolean custom = video != null || picture != null;

        glow.setVisibility(adv.glowOn(custom) ? View.VISIBLE : View.INVISIBLE);
        boolean wantFrost = adv.frostOn(custom);
        boolean wantClear = adv.clearOn();
        boolean wantLive = wantFrost && video != null && Background.liveFrost(tier, Build.VERSION.SDK_INT);
        liveCpuOk = Background.cpuLiveFrost(tier);

        String key = (video != null ? video.getPath() + video.lastModified() + video.length() : "")
                + "|" + (picture != null ? picture.getPath() + picture.lastModified() + picture.length() : "")
                + "|" + adv.quality + "|" + wantFrost + "|" + wantLive + "|" + wantClear;
        if (!force && key.equals(loadedKey)) return;
        loadedKey = key;

        stopVideo();
        stopLive();
        frostOn = wantFrost;
        clearOn = wantClear;
        liveFrost = wantLive;
        int screenW = Math.max(1, root.getWidth() > 0 ? root.getWidth() : activity.getResources().getDisplayMetrics().widthPixels);
        int screenH = Math.max(1, root.getHeight() > 0 ? root.getHeight() : activity.getResources().getDisplayMetrics().heightPixels);
        boolean saver = Advanced.QUALITY_SAVER.equals(adv.quality) && specs.uiHeight > 1080;
        int decodeW = saver ? Math.min(screenW, 1920) : screenW, decodeH = saver ? Math.min(screenH, 1080) : screenH;

        // The still: the picture itself, or the video's first frame while the video starts (and if it can't play)
        File still = Background.still(files);
        if (still == null) {
            wallpaper.setImageDrawable(null);
            wallpaper.setVisibility(View.GONE);
        } else {
            File s = still;
            work.execute(() -> {
                Bitmap bmp = Background.decode(s, decodeW, decodeH, true);
                main.post(() -> {
                    if (!key.equals(loadedKey)) {
                        if (bmp != null) bmp.recycle();
                        return;
                    }
                    wallpaper.setImageBitmap(bmp);
                    wallpaper.setColorFilter(Color.argb(Background.DIM_ALPHA, 0, 0, 0), PorterDuff.Mode.SRC_ATOP);
                    wallpaper.setVisibility(bmp == null || videoShowing ? View.GONE : View.VISIBLE);
                });
            });
        }

        // The frosted panels' blurred copy (made by the phone page's server; made here if it's missing)
        frostSource.blur = null;
        if (wantFrost) {
            work.execute(() -> {
                File blurFile = new File(files, Background.BLUR);
                try {
                    if (!blurFile.isFile()) Background.makeBlur(files, screenW, screenH);
                } catch (Exception ignored) {
                }
                Bitmap blur = blurFile.isFile() ? BitmapFactory.decodeFile(blurFile.getPath()) : null;
                main.post(() -> {
                    if (!key.equals(loadedKey)) return;
                    frostSource.blur = blur != null ? blur.copy(Bitmap.Config.ARGB_8888, true) : null;
                    if (blur != null) blur.recycle();
                    applyFrost(frostSource.blur != null);
                });
            });
        } else {
            applyFrost(false);
        }

        if (video != null && started) startVideo(video);
        videoDim.setVisibility(video != null ? View.VISIBLE : View.GONE);
    }

    private void applyFrost(boolean on) {
        for (int i = 0; i < frostViews.size(); i++) {
            View v = frostViews.get(i);
            float[] s = frostStyles.get(i);
            if (on) {
                v.setBackground(new FrostDrawable(v, frostSource, s[0] * density, (int) s[1], (int) s[2], s[3] * density));
            } else if (clearOn && (int) s[4] != 0) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(s[0] * density);
                g.setColor((int) s[4]);
                g.setStroke(Math.max(1, Math.round(s[3] * density)), CLEAR_STROKE);
                v.setBackground(g);
            } else {
                v.setBackground(plainBackgrounds.get(i));
            }
        }
    }

    /** Panels moved (the page slid, a menu opened): their frosted part must follow. */
    void invalidateFrost() {
        if (!frostOn || frostSource.blur == null && frostSource.gpu == null) return;
        for (View v : frostViews) v.invalidate();
    }

    void onStart() {
        started = true;
        File video = Background.video(activity.getFilesDir());
        if (video != null && player == null) startVideo(video);
    }

    void onStop() {
        started = false;
        stopVideo();
        stopLive();
    }

    void onDestroy() {
        onStop();
        work.shutdownNow();
    }

    // ---------------------------------------------------------------- video

    /**
     * The video plays on a SurfaceView: the TV's video hardware shows its frames directly, under the
     * window, without the GPU redrawing the screen for each one (a TextureView did, which made the
     * focus frame stutter over a 4K video on slower TVs). It is sized to crop the video like the picture
     * background (centre crop), and the still stays over it until the first frame is drawn.
     */
    private void startVideo(File video) {
        stopVideo();
        SurfaceView view = new SurfaceView(activity);
        videoView = view;
        videoHolder.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        videoHolder.setVisibility(View.VISIBLE);
        view.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) {
                if (videoView == view) play(video, holder);
            }
            @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) { }
            @Override public void surfaceDestroyed(SurfaceHolder holder) {
                if (videoView == view) {
                    stopLive();
                    releasePlayer();
                }
            }
        });
    }

    private void play(File video, SurfaceHolder holder) {
        releasePlayer();
        try {
            MediaPlayer p = new MediaPlayer();
            player = p;
            p.setDataSource(video.getPath());
            p.setDisplay(holder);
            p.setLooping(true);
            p.setVolume(0f, 0f); // silent, and no audio focus asked: Now Playing keeps showing the real music
            p.setOnVideoSizeChangedListener((mp, w, h) -> fitVideo());
            p.setOnInfoListener((mp, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && player == mp) {
                    videoShowing = true;
                    wallpaper.setVisibility(View.GONE); // the video is drawing: the still over it can go
                }
                return false;
            });
            p.setOnPreparedListener(mp -> {
                if (player != mp) return;
                fitVideo();
                mp.start();
                if (liveFrost) startLive();
            });
            p.setOnErrorListener((mp, what, extra) -> {
                // The still (the first frame) stays on screen: plainer, but the home screen carries on
                main.post(this::stopVideo);
                return true;
            });
            p.prepareAsync();
        } catch (Exception | OutOfMemoryError e) {
            stopVideo();
        }
    }

    /** Centre crop, as the picture background does: the surface is made as large as needed and centred. */
    private void fitVideo() {
        if (videoView == null || player == null) return;
        int vw, vh;
        try {
            vw = player.getVideoWidth();
            vh = player.getVideoHeight();
        } catch (IllegalStateException e) {
            return;
        }
        float w = videoHolder.getWidth(), h = videoHolder.getHeight();
        if (vw <= 0 || vh <= 0 || w <= 0 || h <= 0) return;
        videoView.getHolder().setFixedSize(vw, vh); // the surface in video pixels: PixelCopy's crop is in those
        float scale = Math.max(w / vw, h / vh);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(vw * scale), Math.round(vh * scale), Gravity.CENTER);
        videoView.setLayoutParams(lp);
        // the part of the video on screen, for the live blur
        int cw = Math.min(vw, Math.round(w / scale)), ch = Math.min(vh, Math.round(h / scale));
        visibleRect = new Rect((vw - cw) / 2, (vh - ch) / 2, (vw - cw) / 2 + cw, (vh - ch) / 2 + ch);
    }

    /** The part of the video that is on screen, in video pixels (null until its size is known). */
    private Rect visibleRect;

    private void releasePlayer() {
        MediaPlayer p = player;
        player = null;
        if (p == null) return;
        try {
            p.stop();
        } catch (IllegalStateException ignored) {
        }
        p.release();
    }

    private void stopVideo() {
        stopLive();
        releasePlayer();
        if (videoView != null) {
            videoHolder.removeView(videoView);
            videoView = null;
        }
        videoHolder.setVisibility(View.GONE);
        visibleRect = null;
        if (videoShowing) {
            videoShowing = false;
            if (wallpaper.getDrawable() != null) wallpaper.setVisibility(View.VISIBLE); // back to the still
        }
    }

    // ---------------------------------------------------------------- live frost (video background)

    /**
     * CPU: 10 blurs a second is plenty for a soft background, and keeps an Android 11 TV's processor
     * free for the home screen. GPU: the blur is nearly free, so 30.
     */
    private static final long LIVE_FRAME_MS = 100, GPU_FRAME_MS = 33;
    /** After a button press the live blur waits this long: the focus frame moves first. */
    private static final long QUIET_AFTER_KEY_MS = 700;

    private final Runnable liveTick = new Runnable() {
        @Override public void run() {
            if (!liveFrost || videoView == null || player == null) return;
            boolean gpuOn = gpu != null && Build.VERSION.SDK_INT >= 31;
            main.postDelayed(this, gpuOn ? GPU_FRAME_MS : LIVE_FRAME_MS);
            // Nothing frosted showing, or the focus is moving: skip this frame (the last blur stays)
            if (panelsHidden || SystemClock.uptimeMillis() - lastKeyAt < QUIET_AFTER_KEY_MS) return;
            if (Build.VERSION.SDK_INT < 26 || liveBusy || visibleRect == null || copyThread == null) return;
            Bitmap target = gpuOn ? (gpuShowing == liveA ? liveB : liveA) : liveGrab;
            if (target == null) return;
            liveBusy = true;
            Handler copyHandler = new Handler(copyThread.getLooper());
            try {
                PixelCopy.request(videoView, visibleRect, target, result -> {
                    if (result != PixelCopy.SUCCESS) {
                        main.post(() -> liveBusy = false);
                        return;
                    }
                    if (gpuOn) main.post(() -> gpuFrame(target));
                    else cpuFrame(target);
                }, copyHandler);
            } catch (RuntimeException e) {
                liveBusy = false;
            }
        }
    };

    /** CPU blur of the copied frame, on the work thread; then shown on the main thread. Called on the copy thread. */
    private void cpuFrame(Bitmap grab) {
        int w = grab.getWidth(), h = grab.getHeight();
        int[] px = new int[w * h];
        grab.getPixels(px, 0, w, 0, 0, w, h);
        work.execute(() -> {
            Background.blur(px, w, h, Background.BLUR_RADIUS, Background.BLUR_PASSES);
            main.post(() -> {
                liveBusy = false;
                Bitmap target = frostSource.blur == liveA ? liveB : liveA;
                if (!liveFrost || target == null || target.isRecycled()) return;
                target.setPixels(px, 0, w, 0, 0, w, h);
                frostSource.blur = target;
                invalidateFrost();
            });
        });
    }

    /** The GPU blurs the copied frame (two buffers, so it never reads one while it's being written). */
    private void gpuFrame(Bitmap target) {
        liveBusy = false;
        if (Build.VERSION.SDK_INT < 31 || gpu == null || !liveFrost) return;
        try {
            gpu.show(target);
        } catch (RuntimeException e) {
            return;
        }
        gpuShowing = target;
        frostSource.gpu = gpu;
        invalidateFrost();
    }

    private Bitmap gpuShowing;

    private void startLive() {
        stopLive();
        int w = Background.BLUR_WIDTH;
        int h = Math.max(1, Math.round(w * (float) Math.max(1, root.getHeight()) / Math.max(1, root.getWidth())));
        if (Build.VERSION.SDK_INT >= 31 && Background.gpuBlur(Build.VERSION.SDK_INT)) {
            try {
                gpu = new GpuBlur(Background.gpuBlurRadius());
            } catch (RuntimeException | LinkageError e) {
                gpu = null; // falls back to the CPU blur where the tier allows it
            }
        }
        if (gpu == null && !liveCpuOk) return; // stays on the still's blur
        if (Build.VERSION.SDK_INT < 26) { // copying a cropped frame needs Android 8
            gpu = null;
            return;
        }
        try {
            if (gpu == null) liveGrab = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            liveA = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            liveB = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            gpu = null;
            return; // stays on the still's blur
        }
        copyThread = new HandlerThread("live-frost");
        copyThread.start();
        main.post(liveTick);
    }

    private void stopLive() {
        main.removeCallbacks(liveTick);
        boolean wasGpu = frostSource.gpu != null;
        frostSource.gpu = null;
        gpu = null;
        gpuShowing = null;
        // the bitmaps are dropped, not recycled: a frame may still be drawing with one
        liveGrab = null;
        liveA = null;
        liveB = null;
        liveBusy = false;
        if (copyThread != null) copyThread.quitSafely();
        copyThread = null;
        if (wasGpu) invalidateFrost(); // back to the still's blur
    }
}
