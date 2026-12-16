package com.glassprolauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;

/**
 * Fire OS 6 (Android 7.1): a blurred picture of Glass's background laid over everything the moment Home is pressed, so
 * Amazon's home isn't seen in the fraction of a second before HomeKeeper brings Glass back. On Fire OS 8 the Home
 * button service stops Home before Amazon's home opens; 7.1 can't, so this hides it instead. Needs the "draw over
 * other apps" app-op (setup grants it on Android 7.1); without it nothing is shown and Home works as before.
 * The cover can't be focused or touched, and goes away as soon as Glass is back, another app comes up, or after
 * LONGEST at the latest.
 */
final class HomeCover {

    /** Longer than HomeKeeper keeps trying, so a Home press held up for 5 s is still covered. */
    private static final long LONGEST = 7_000;
    /** Glass's window has been drawn again by then. */
    private static final long AFTER_FOCUS = 80, AFTER_RESUME = 300;

    /** HomeKeeper runs (Fire OS 6): only then is the picture taken. */
    static volatile boolean wanted;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Bitmap shot;
    @android.annotation.SuppressLint("StaticFieldLeak") // made with the application context, and only while shown
    private static ImageView cover;
    private static final Runnable hideNow = HomeCover::hideNow;

    private HomeCover() {
    }

    /** The picture is taken this many times smaller, then blurred: shown full screen it's a soft wash of colour. */
    private static final int SHRINK = 16;
    private static final int BLUR_RADIUS = 3, BLUR_PASSES = 3;

    /**
     * Takes the picture as Glass leaves the front (main thread): only the background (picture, dim and dock glow),
     * never the clock, tiles or pills, and heavily blurred. By the time Home is pressed those may have changed
     * (the time, Now Playing), and the real screen replaces the cover a moment later anyway, so the cover shows
     * nothing that could be out of date. A video background plays on a SurfaceView, which can't be drawn here:
     * its first frame (the still the wallpaper view keeps, hidden while the video plays) is drawn in its place.
     */
    static void snapshot(ViewGroup root, View page, View glow, ImageView wallpaper, View videoHolder) {
        // Where the Home button service runs (a plain Android TV 7.1), Home is stopped before the stock home opens
        // and the cover is never shown: no picture needed
        if (!wanted || HomeButtonService.isRunning()) {
            if (cover == null) shot = null; // and the memory of any earlier one is given back
            return;
        }
        int w = root.getWidth(), h = root.getHeight();
        int bw = w / SHRINK, bh = h / SHRINK;
        if (bw < 2 || bh < 2) return;
        try {
            Bitmap small = shot != null && shot.getWidth() == bw && shot.getHeight() == bh
                    ? shot : Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(small);
            canvas.drawColor(Color.BLACK);
            canvas.scale(bw / (float) w, bh / (float) h);
            if (root.getBackground() != null) root.getBackground().draw(canvas);
            for (int i = 0, n = root.indexOfChild(page); i < n; i++) {
                View child = root.getChildAt(i);
                if (child == videoHolder && child.getVisibility() == View.VISIBLE) {
                    if (wallpaper.getVisibility() != View.VISIBLE) drawStill(canvas, wallpaper, w, h);
                } else {
                    drawChild(canvas, child);
                }
            }
            if (page.getVisibility() == View.VISIBLE) {
                canvas.save();
                canvas.translate(page.getLeft(), page.getTop());
                canvas.concat(page.getMatrix());
                drawChild(canvas, glow);
                canvas.restore();
            }
            blur(small);
            shot = small;
        } catch (RuntimeException | OutOfMemoryError e) {
            shot = null; // a plain black cover then
        }
        if (cover != null) {
            cover.setImageBitmap(shot);
            cover.invalidate();
        }
    }

    /**
     * The video's first frame, cropped to fill the screen like the video (centre crop). Drawn without the
     * picture background's own dim: the video's dim view, drawn next, darkens it the way it darkens the video.
     */
    private static void drawStill(Canvas canvas, ImageView wallpaper, int w, int h) {
        android.graphics.drawable.Drawable d = wallpaper.getDrawable();
        if (d == null || d.getIntrinsicWidth() <= 0 || d.getIntrinsicHeight() <= 0) return;
        int dw = d.getIntrinsicWidth(), dh = d.getIntrinsicHeight();
        float scale = Math.max(w / (float) dw, h / (float) dh);
        android.graphics.Rect bounds = d.copyBounds();
        android.graphics.ColorFilter filter = d.getColorFilter();
        int saved = canvas.save();
        canvas.translate((w - dw * scale) / 2f, (h - dh * scale) / 2f);
        canvas.scale(scale, scale);
        d.setColorFilter(null);
        d.setBounds(0, 0, dw, dh);
        d.draw(canvas);
        d.setBounds(bounds);
        d.setColorFilter(filter);
        canvas.restoreToCount(saved);
    }

    /** A child where its parent would draw it: position, scale and fade included. */
    private static void drawChild(Canvas canvas, View child) {
        if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f) return;
        int saved = canvas.save();
        canvas.translate(child.getLeft(), child.getTop());
        canvas.concat(child.getMatrix());
        if (child.getAlpha() < 1f) {
            canvas.saveLayerAlpha(0, 0, child.getWidth(), child.getHeight(), Math.round(child.getAlpha() * 255));
        }
        child.draw(canvas);
        canvas.restoreToCount(saved);
    }

    /** A few box blurs in a row, close to a gaussian; on the small picture this takes a few ms. */
    static void blur(Bitmap bitmap) {
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int[] a = new int[w * h], b = new int[w * h];
        bitmap.getPixels(a, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < BLUR_PASSES; pass++) {
            boxBlur(a, b, w, h, 1, w, BLUR_RADIUS); // along rows
            boxBlur(b, a, h, w, w, 1, BLUR_RADIUS); // along columns
        }
        bitmap.setPixels(a, 0, w, 0, 0, w, h);
    }

    /**
     * One box blur along one direction: lines of `len` pixels `step` apart, `lines` of them `lineStep` apart
     * (rows: step 1, lineStep w; columns: step w, lineStep 1). Edges repeat the end pixel.
     */
    private static void boxBlur(int[] in, int[] out, int len, int lines, int step, int lineStep, int r) {
        int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -r; k <= r; k++) {
                int p = in[base + Math.min(Math.max(k, 0), len - 1) * step];
                sa += p >>> 24; sr += (p >> 16) & 0xFF; sg += (p >> 8) & 0xFF; sb += p & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                out[base + i * step] = (sa / div) << 24 | (sr / div) << 16 | (sg / div) << 8 | (sb / div);
                int add = in[base + Math.min(i + r + 1, len - 1) * step];
                int drop = in[base + Math.max(i - r, 0) * step];
                sa += (add >>> 24) - (drop >>> 24);
                sr += ((add >> 16) & 0xFF) - ((drop >> 16) & 0xFF);
                sg += ((add >> 8) & 0xFF) - ((drop >> 8) & 0xFF);
                sb += (add & 0xFF) - (drop & 0xFF);
            }
        }
    }

    /** When Glass last came back to the front (main thread), uptime. */
    private static long backAt;

    /** Home was pressed: cover the screen now (any thread). */
    static void show(Context context) {
        Context app = context.getApplicationContext();
        long pressed = SystemClock.uptimeMillis();
        main.post(() -> showNow(app, pressed));
    }

    @SuppressWarnings("deprecation") // TYPE_SYSTEM_ALERT: only ever used on Android 7.1
    private static void showNow(Context context, long pressed) {
        // Glass was back before this ran (a busy main thread): a cover now would stay up for LONGEST, over Glass itself
        if (backAt >= pressed) return;
        main.removeCallbacks(hideNow);
        main.postDelayed(hideNow, LONGEST);
        if (cover != null || !Settings.canDrawOverlays(context)) return;
        ImageView view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setBackgroundColor(Color.BLACK);
        if (shot != null) view.setImageBitmap(shot);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.OPAQUE);
        lp.windowAnimations = 0;
        lp.setTitle("GlassHomeCover");
        try {
            context.getSystemService(WindowManager.class).addView(view, lp);
            cover = view;
        } catch (RuntimeException ignored) {
            // not allowed after all: Home works as before, just without the cover
        }
    }

    /** Glass has the focus again (main thread). */
    static void glassFocused() {
        backAt = SystemClock.uptimeMillis();
        hideSoon(AFTER_FOCUS);
    }

    /** Glass is resumed: a fallback in case the focus change doesn't come. */
    static void glassResumed() {
        backAt = SystemClock.uptimeMillis();
        hideSoon(AFTER_RESUME);
    }

    /** Another app came to the front (any thread). */
    static void hide() {
        main.post(hideNow);
    }

    private static void hideSoon(long delay) {
        if (cover == null) return;
        main.removeCallbacks(hideNow);
        main.postDelayed(hideNow, delay);
    }

    private static void hideNow() {
        main.removeCallbacks(hideNow);
        ImageView view = cover;
        cover = null;
        if (view == null) return;
        try {
            view.getContext().getSystemService(WindowManager.class).removeViewImmediate(view);
        } catch (RuntimeException ignored) {
        }
    }
}
