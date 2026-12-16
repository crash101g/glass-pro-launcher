package com.glassprolauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Soft shadows under the glass panels (mid and high levels), so the glass looks like it floats a little
 * above the background, as glass does on iOS. A panel's own background can't draw past its edges, so
 * the shadows are drawn here, in one view between the background and the page. Only around each panel,
 * never under it: clear glass stays as see-through as it is.
 *
 * Each shadow is a small blurred rounded box, made once per panel size (a quarter of the size, scaled up
 * with filtering), so a frame costs one bitmap draw per panel. The view redraws only when a panel moves,
 * resizes, fades or hides (checked before each frame).
 */
public class GlassShadows extends View implements ViewTreeObserver.OnPreDrawListener {

    private static final int SCALE = 4; // the shadow bitmaps are this many times smaller
    private static final int SHADOW_ALPHA = 0x59;

    private final float density;
    private final float blur, drop;
    private final List<View> panels = new ArrayList<>();
    private final List<Float> radii = new ArrayList<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path hole = new Path();
    private final RectF box = new RectF(), dst = new RectF();
    private final Rect src = new Rect();
    private final int[] pos = new int[2], own = new int[2];
    private float[] seen = new float[0];
    private boolean on;
    /** Shadow bitmaps by size, the most recently used last (menus and the Wi-Fi pill change size). */
    private final LinkedHashMap<Long, Bitmap> cache = new LinkedHashMap<Long, Bitmap>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Bitmap> e) {
            return size() > 24;
        }
    };

    public GlassShadows(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        blur = 18 * density;
        drop = 6 * density;
        setWillNotDraw(false);
    }

    /** A glass panel to shadow (radius: its corners, in pixels). */
    void addPanel(View v, float radius) {
        panels.add(v);
        radii.add(radius);
        seen = new float[panels.size() * 6];
    }

    /** Mid and high levels draw the shadows; entry keeps the flat look. */
    void setOn(boolean on) {
        if (this.on == on) return;
        this.on = on;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    /** Before each frame: redraw only if a panel moved, resized, faded or hid since the last one. */
    @Override
    public boolean onPreDraw() {
        if (!on) return true;
        boolean changed = false;
        for (int i = 0; i < panels.size(); i++) {
            View v = panels.get(i);
            float alpha = shownAlpha(v), x = 0, y = 0, w = 0, h = 0, s = 1;
            if (alpha > 0) {
                v.getLocationInWindow(pos);
                s = scaleOf(v);
                x = pos[0];
                y = pos[1];
                w = v.getWidth() * s;
                h = v.getHeight() * s;
            }
            int k = i * 6;
            if (seen[k] != alpha || seen[k + 1] != x || seen[k + 2] != y || seen[k + 3] != w || seen[k + 4] != h || seen[k + 5] != s) {
                seen[k] = alpha; seen[k + 1] = x; seen[k + 2] = y; seen[k + 3] = w; seen[k + 4] = h; seen[k + 5] = s;
                changed = true;
            }
        }
        if (changed) invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!on) return;
        getLocationInWindow(own);
        for (int i = 0; i < panels.size(); i++) {
            int k = i * 6;
            float alpha = seen[k];
            if (alpha <= 0.01f || seen[k + 3] < 1 || seen[k + 4] < 1) continue;
            float s = seen[k + 5], radius = radii.get(i) * s;
            box.set(seen[k + 1] - own[0], seen[k + 2] - own[1], 0, 0);
            box.right = box.left + seen[k + 3];
            box.bottom = box.top + seen[k + 4];
            // Made at the panel's own size and scaled with it: a menu popping in reuses one shadow, not one per frame
            Bitmap shadow = shadowFor(Math.round(box.width() / s), Math.round(box.height() / s), radii.get(i));
            if (shadow == null) continue;
            int save = canvas.save();
            // Around the panel only: under it, the glass shows the background untouched
            hole.reset();
            hole.addRoundRect(box, radius, radius, Path.Direction.CW);
            if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(hole);
            else canvas.clipPath(hole, Region.Op.DIFFERENCE);
            src.set(0, 0, shadow.getWidth(), shadow.getHeight());
            float b = blur * s, d = drop * s;
            dst.set(box.left - b, box.top - b + d, box.right + b, box.bottom + b + d);
            paint.setAlpha(Math.round(SHADOW_ALPHA * Math.min(1f, alpha)));
            canvas.drawBitmap(shadow, src, dst, paint);
            canvas.restoreToCount(save);
        }
    }

    /** A soft rounded box the panel's size plus the blur on each side, a quarter of the size; cached. */
    private Bitmap shadowFor(int w, int h, float radius) {
        int qw = Math.round(w / 4f) * 4, qh = Math.round(h / 4f) * 4; // near sizes share one (the Wi-Fi pill grows)
        long key = ((long) qw << 32) | ((long) qh << 12) | Math.min(4095, Math.round(radius));
        Bitmap b = cache.get(key);
        if (b != null) return b;
        int pad = Math.round(blur / SCALE);
        int bw = Math.max(1, qw / SCALE + 2 * pad), bh = Math.max(1, qh / SCALE + 2 * pad);
        try {
            b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(0xFF000000);
            float r = radius / SCALE;
            new Canvas(b).drawRoundRect(new RectF(pad, pad, bw - pad, bh - pad), r, r, fill);
            int[] px = new int[bw * bh];
            b.getPixels(px, 0, bw, 0, 0, bw, bh);
            Background.blur(px, bw, bh, Math.max(1, pad / 3), 3); // fades out before the bitmap's edge
            b.setPixels(px, 0, bw, 0, 0, bw, bh);
        } catch (OutOfMemoryError | RuntimeException e) {
            return null;
        }
        cache.put(key, b);
        return b;
    }

    /** How visible a panel is: its alpha times its parents', 0 if it or a parent is hidden. */
    private static float shownAlpha(View v) {
        if (!v.isShown()) return 0;
        float a = v.getAlpha();
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) a *= ((View) p).getAlpha();
        return a;
    }

    /** How much a panel is scaled on screen: its scale times its parents' (the top bar shrinks with the clock). */
    private static float scaleOf(View v) {
        float s = v.getScaleX();
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) s *= ((View) p).getScaleX();
        return s == 0 ? 1 : s;
    }
}
