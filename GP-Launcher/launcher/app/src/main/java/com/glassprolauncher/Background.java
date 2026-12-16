package com.glassprolauncher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import java.io.File;
import java.io.IOException;

/**
 * The home screen's background of the user's own: a picture (wallpaper.jpg / .png, as before) or a
 * looping video (background.mp4, with its first frame kept as background_frame.jpg). For frosted
 * glass a small, heavily blurred copy is made once (wallpaper_blur.png) and the glass panels draw
 * their part of it, so frosting costs almost nothing while the home screen is on.
 */
final class Background {

    static final String VIDEO = "background.mp4";
    static final String VIDEO_FRAME = "background_frame.jpg";
    static final String BLUR = "wallpaper_blur.png";
    static final String PICTURE = "wallpaper.jpg";
    static final String PICTURE_PNG = "wallpaper.png";

    /** The blurred copy's width; the screen-sized picture is shrunk to this before blurring. */
    static final int BLUR_WIDTH = 256;
    static final int BLUR_RADIUS = 6, BLUR_PASSES = 3;
    /**
     * Mid and high levels: frosted glass blurs half as much and is dimmed less, so it's lighter and you can
     * still tell what's behind it, as glass on iOS (the tone keeps words readable over a bright background).
     */
    static final int BLUR_RADIUS_LIGHT = 3, FROST_DIM_LIGHT = 0x38;
    /** The dim laid over a picture so white text stays readable (the same as before). */
    static final int DIM_ALPHA = 115;

    /** The picture in use, or null (default background, or a video). */
    static File picture(File filesDir) {
        if (new File(filesDir, VIDEO).isFile()) return null;
        for (String name : new String[] {PICTURE, PICTURE_PNG}) {
            File f = new File(filesDir, name);
            if (f.isFile()) return f;
        }
        return null;
    }

    static File video(File filesDir) {
        File f = new File(filesDir, VIDEO);
        return f.isFile() ? f : null;
    }

    static boolean custom(File filesDir) {
        return picture(filesDir) != null || video(filesDir) != null;
    }

    /** The still the blur is made from: the picture, or the video's first frame. */
    static File still(File filesDir) {
        File p = picture(filesDir);
        if (p != null) return p;
        File frame = new File(filesDir, VIDEO_FRAME);
        return video(filesDir) != null && frame.isFile() ? frame : null;
    }

    /**
     * If the video's saved frame is black (a fade-in's first frame, or a video the TV's thumbnail maker
     * can't read), saves a better one and drops the frosted glass's blur so it's made again. Once a
     * video: a mark says it was tried. Any thread but the main one.
     */
    static void lightenFrame(File filesDir, File video, File frame, int maxWidth) {
        if (!frame.isFile() || !darkStill(frame)) return;
        // Tried for this video already (it stays dark: a dark video, or no decoder could do better)
        File mark = new File(filesDir, FRAME_TRIED);
        String which = "2:" + video.length() + "@" + video.lastModified(); // 2: tried with the TV's own decoder too
        byte[] last = Store.read(mark, 256);
        if (last != null && which.equals(new String(last, java.nio.charset.StandardCharsets.UTF_8).trim())) return;
        File tmp = new File(filesDir, VIDEO_FRAME + ".new");
        if (VideoCheck.saveFirstFrame(video, tmp, maxWidth) && !darkStill(tmp) && tmp.renameTo(frame)) {
            Store.delete(new File(filesDir, BLUR));
        } else {
            Store.delete(tmp);
        }
        try {
            Store.write(mark, which.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    /** Which video lightenFrame last tried (its length and time). */
    static final String FRAME_TRIED = "background_frame.tried";

    /** The video's saved still is missing or nearly black (read small). Any thread but the main one. */
    static boolean darkStill(File frame) {
        if (!frame.isFile()) return true;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 8;
        try {
            Bitmap small = BitmapFactory.decodeFile(frame.getPath(), o);
            if (small == null) return true;
            boolean dark = VideoCheck.dark(small);
            small.recycle();
            return dark;
        } catch (OutOfMemoryError e) {
            return false;
        }
    }

    /** Removes the user's background (picture and video): the default comes back. */
    static void clear(File filesDir) {
        for (String name : new String[] {PICTURE, PICTURE_PNG, VIDEO, VIDEO_FRAME, BLUR, FRAME_TRIED}) Store.delete(new File(filesDir, name));
    }

    /**
     * Decodes a picture no smaller than needed to cover width x height, or null if it can't be
     * read or memory runs short (the caller then keeps the default background).
     */
    static Bitmap decode(File file, int width, int height, boolean opaque565) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= width && o.outHeight / (o.inSampleSize * 2) >= height) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            if (opaque565) o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getPath(), o);
        } catch (OutOfMemoryError | RuntimeException e) {
            return null;
        }
    }

    /**
     * The still, cropped as the screen shows it, shrunk to BLUR_WIDTH and blurred by radius; null if it
     * can't be read.
     */
    static Bitmap blurred(File still, int screenW, int screenH, int radius) {
        if (still == null || screenW <= 0 || screenH <= 0) return null;
        int w = BLUR_WIDTH, h = Math.max(1, Math.round(BLUR_WIDTH * (float) screenH / screenW));
        Bitmap src = decode(still, w * 2, h * 2, false);
        if (src == null) return null;
        try {
            Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            int[] crop = centerCrop(src.getWidth(), src.getHeight(), w, h);
            new Canvas(small).drawBitmap(src, new Rect(crop[0], crop[1], crop[2], crop[3]), new Rect(0, 0, w, h),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] px = new int[w * h];
            small.getPixels(px, 0, w, 0, 0, w, h);
            blur(px, w, h, radius, BLUR_PASSES);
            small.setPixels(px, 0, w, 0, 0, w, h);
            return small;
        } catch (OutOfMemoryError | RuntimeException e) {
            return null;
        } finally {
            src.recycle();
        }
    }

    /**
     * Makes the blurred copy of the current still for a screen of the given aspect, cropped the same
     * way the home screen crops the picture (centre crop), so each panel's part lines up with what
     * is behind it. Removes any old copy when there is no still.
     */
    static void makeBlur(File filesDir, int screenW, int screenH) throws IOException {
        File out = new File(filesDir, BLUR);
        File still = still(filesDir);
        if (still == null || screenW <= 0 || screenH <= 0) {
            Store.delete(out);
            return;
        }
        Bitmap small = blurred(still, screenW, screenH, BLUR_RADIUS);
        if (small == null) throw new IOException("can't read the background");
        try {
            Store.write(out, os -> small.compress(Bitmap.CompressFormat.PNG, 100, os));
        } finally {
            small.recycle();
        }
    }

    /**
     * How bright the still is across the screen (cropped as the home screen crops it), for the glass's
     * tone; null if it can't be read. A tiny decode: this is a coarse grid.
     */
    static Luma luma(File still, int screenW, int screenH) {
        if (still == null || screenW <= 0 || screenH <= 0) return null;
        int w = Luma.COLUMNS * 2, h = Math.max(1, Math.round(w * (float) screenH / screenW));
        Bitmap src = decode(still, w, h, false);
        if (src == null) return null;
        try {
            Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            int[] crop = centerCrop(src.getWidth(), src.getHeight(), w, h);
            new Canvas(small).drawBitmap(src, new Rect(crop[0], crop[1], crop[2], crop[3]), new Rect(0, 0, w, h),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] px = new int[w * h];
            small.getPixels(px, 0, w, 0, 0, w, h);
            small.recycle();
            return Luma.of(px, w, h);
        } catch (OutOfMemoryError | RuntimeException e) {
            return null;
        } finally {
            src.recycle();
        }
    }

    /** The part (left, top, right, bottom) of a srcW x srcH picture that a centre crop shows in a dstW x dstH box. */
    static int[] centerCrop(int srcW, int srcH, int dstW, int dstH) {
        float scale = Math.max((float) dstW / srcW, (float) dstH / srcH);
        int cw = Math.min(srcW, Math.round(dstW / scale)), ch = Math.min(srcH, Math.round(dstH / scale));
        int x = (srcW - cw) / 2, y = (srcH - ch) / 2;
        return new int[] {x, y, x + cw, y + ch};
    }

    /** Repeated box blur (close to a Gaussian after 3 passes), in place. Pure Java, so tests can run it. */
    static void blur(int[] px, int w, int h, int radius, int passes) {
        if (radius < 1 || w < 1 || h < 1) return;
        int[] tmp = new int[px.length];
        for (int p = 0; p < passes; p++) {
            boxPass(px, tmp, w, h, radius, true);
            boxPass(tmp, px, w, h, radius, false);
        }
    }

    private static void boxPass(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int lines = horizontal ? h : w, len = horizontal ? w : h;
        int window = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int a = 0, rd = 0, g = 0, b = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[index(line, clampIndex(i, len), w, horizontal)];
                a += c >>> 24; rd += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                out[index(line, i, w, horizontal)] = ((a / window) << 24) | ((rd / window) << 16) | ((g / window) << 8) | (b / window);
                int add = in[index(line, clampIndex(i + r + 1, len), w, horizontal)];
                int sub = in[index(line, clampIndex(i - r, len), w, horizontal)];
                a += (add >>> 24) - (sub >>> 24);
                rd += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                g += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                b += (add & 0xFF) - (sub & 0xFF);
            }
        }
    }

    private static int index(int line, int i, int w, boolean horizontal) {
        return horizontal ? line * w + i : i * w + line;
    }

    private static int clampIndex(int i, int len) {
        return i < 0 ? 0 : i >= len ? len - 1 : i;
    }

    /**
     * Frosted glass that follows a moving (video) background, blurred on the GPU: mid and high levels on
     * Android 12+. The Performance level keeps the first frame's blur.
     */
    static boolean liveFrost(String tier, int sdk) {
        return gpuBlur(sdk) && (DeviceTier.HIGH.equals(tier) || DeviceTier.MID.equals(tier));
    }

    /**
     * Frosted glass over a video: Android 12+ only. Before that there's no GPU blur, so the glass could
     * only show a still blur while the video moved behind it, which looked wrong: clear glass instead.
     */
    static boolean frostOverVideo(int sdk) {
        return gpuBlur(sdk);
    }

    /** Android 12 (API 31) added RenderEffect, which lets the GPU blur the frame. */
    static boolean gpuBlur(int sdk) {
        return sdk >= 31;
    }

    /**
     * The glass's light and tone (GlassDrawable): mid and high tiers; entry-level TVs keep the plain glass.
     */
    static boolean glassExtras(String tier) {
        return DeviceTier.MID.equals(tier) || DeviceTier.HIGH.equals(tier);
    }

    /**
     * Frosted glass bends what's behind it at its edges, like thick glass (FrostDrawable draws a few more
     * slices of the blur along the edge): high tier only.
     */
    static boolean frostRefraction(String tier) {
        return DeviceTier.HIGH.equals(tier);
    }

    /** How much more colourful frosted glass makes what's behind it (1 = as it is), as glass does on iOS. */
    static final float FROST_SATURATION = 1.4f;

    /** The colour filter that makes frosted glass vivid (mid and high levels; see glassExtras). */
    static android.graphics.ColorFilter vividFilter() {
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix();
        m.setSaturation(FROST_SATURATION);
        return new android.graphics.ColorMatrixColorFilter(m);
    }

    /**
     * The glass's rim follows the focus frame (every panel redraws as the frame moves): high tier only. On
     * mid the light comes from above and stays put.
     */
    static boolean shineFollowsFocus(String tier) {
        return DeviceTier.HIGH.equals(tier);
    }

    /**
     * The GPU blur's radius, matched to the CPU blur: BLUR_PASSES box blurs of blurRadius are close to a
     * Gaussian with this sigma, and Android turns a radius r into sigma = 0.57735 r + 0.5.
     */
    static float gpuBlurRadius(int blurRadius) {
        int width = 2 * blurRadius + 1;
        double sigma = Math.sqrt(BLUR_PASSES * (width * width - 1) / 12.0);
        return (float) ((sigma - 0.5) / 0.57735);
    }

    private Background() {}
}
