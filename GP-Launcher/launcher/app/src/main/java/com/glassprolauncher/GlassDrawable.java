package com.glassprolauncher;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.ImageView;

/**
 * One glass panel, whichever glass is chosen (basic, frosted or clear). Over its own background (base)
 * it adds, as glass looks on iOS:
 * <ul>
 * <li>for clear glass on a picture (high level), a lens edge: the picture just outside the panel, bent
 *     in along its rim (EdgeRings), while the middle stays fully see-through;</li>
 * <li>a tone for how bright it is behind the panel (Luma.tone; not on clear glass);</li>
 * <li>a soft light along the top (not on clear glass: any film would cloud it);</li>
 * <li>the edge highlight: a bright bevel along the rim, brightest on the side facing the light and
 *     again, fainter, on the opposite side, fading out in between. The light comes from the top left,
 *     or (high level) from the focus frame, so the shine follows it.</li>
 * </ul>
 * Everything uses shaders set up once and plain rounded rectangles (drawRoundRect, not paths: before
 * Android 9 a new path is drawn on the CPU first, every frame), so a frame costs a few fills.
 */
final class GlassDrawable extends Drawable implements Drawable.Callback {

    /** Shared by every panel: the screen, the background, and where the light (the focus frame) is. */
    static final class Scene {
        View screen;
        /** The background's brightness; null with no background of one's own (the glass is tuned for that). */
        Luma luma;
        /** The light, in window pixels; hasLight false: from the top left. */
        float lightX, lightY;
        boolean hasLight;
        /** The picture behind everything (clear glass's lens edge reads it); lens: the lens edge is on. */
        ImageView picture;
        boolean lens;
    }

    /** Soft light along the top, per glass (basic, frosted, clear). */
    private static final float[] TOP = {0.55f, 0.85f, 0f};
    /** The edge highlight's strength, per glass (basic, frosted, clear): clear shows it most. */
    private static final float[] EDGE = {0.5f, 0.8f, 1f};
    /** Thickness: how dark the inside of the bottom edge gets, per glass (basic, frosted, clear; clear stays faint). */
    private static final float[] DEPTH = {0.16f, 0.18f, 0.10f};
    /** The light's direction when no focus frame leads it: from the top left (degrees, clockwise from +x). */
    private static final float DEFAULT_LIGHT = 225f;

    private final View owner;
    private final Scene scene;
    private final Drawable base;
    private final int glass;
    private final float radius, density;

    private final RectF box = new RectF(), inset = new RectF();
    private final Paint tonePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint topPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint depthPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final LinearGradient top;
    private final LinearGradient depth;
    private final SweepGradient edge;
    private final Matrix matrix = new Matrix(), lensMatrix = new Matrix(), ringMatrix = new Matrix();
    private final int[] ownerPos = new int[2], screenPos = new int[2], picturePos = new int[2];
    private final EdgeRings rings = new EdgeRings(20); // before Android 10; the picture is sharp: steps of about a pixel, so even hard edges bend smoothly
    private BitmapShader lensShader;
    /** Colour fringes on the lens's outer rings (or its mesh), dimmed as the picture is. */
    private final EdgeRings.Dispersion dispersion = new EdgeRings.Dispersion(dimmed());
    private static final int DISPERSE_RINGS = 8; // of 20: the outer ones, bent most
    /** Android 10+: older drawing (Android 7.1 checked) turns the panel black with these blend modes. */
    private static final boolean DISPERSE = Build.VERSION.SDK_INT >= 29;
    private Bitmap lensFor;

    /** The tone being shown, easing toward the one wanted (NaN: not drawn yet, so it starts there). */
    private float tone = Float.NaN;

    GlassDrawable(View owner, Scene scene, Drawable base, int glass, float radius, float density) {
        this.owner = owner;
        this.scene = scene;
        this.base = base;
        this.glass = glass;
        this.radius = radius;
        this.density = density;
        base.setCallback(this);
        // Unit shaders, placed and turned each frame with a matrix
        top = new LinearGradient(0, 0, 0, 1, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        topPaint.setShader(top);
        depth = new LinearGradient(0, 0, 0, 1, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
        depthPaint.setShader(depth);
        // Bright toward the light (0°), fainter on the far side (180°), clear in between
        edge = new SweepGradient(0, 0,
                new int[] {0xFFFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x8CFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0xFFFFFFFF},
                new float[] {0f, 0.14f, 0.36f, 0.5f, 0.64f, 0.86f, 1f});
        rimPaint.setShader(edge);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(2f * density);
        glowPaint.setShader(edge);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeWidth(7f * density);
        // The picture behind is shown dimmed by the home screen: the lens shows it the same way
        lensPaint.setColorFilter(new PorterDuffColorFilter(Color.argb(Background.DIM_ALPHA, 0, 0, 0), PorterDuff.Mode.SRC_ATOP));
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        base.setBounds(bounds);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) {
            base.draw(canvas);
            return;
        }
        box.set(b);

        // Where the panel is on screen (it may be scaled while a menu pops)
        View screen = scene.screen;
        float scaleX = owner.getScaleX() == 0 ? 1 : owner.getScaleX(), scaleY = owner.getScaleY() == 0 ? 1 : owner.getScaleY();
        owner.getLocationInWindow(ownerPos);
        float winLeft = ownerPos[0], winTop = ownerPos[1];

        if (glass == Luma.CLEAR && scene.lens) drawLens(canvas, winLeft, winTop, scaleX, scaleY);
        base.draw(canvas);
        if (glass != Luma.CLEAR) drawTone(canvas, screen, winLeft, winTop, b.width() * scaleX, b.height() * scaleY);
        drawTop(canvas);
        drawDepth(canvas);
        drawEdge(canvas, winLeft, winTop, scaleX, scaleY);
    }

    /** Clear glass's lens edge: the picture just outside the panel, bent in along the rim. */
    private void drawLens(Canvas canvas, float winLeft, float winTop, float scaleX, float scaleY) {
        // Small glass (the top bar's buttons, the time pill): its band would be a few pixels wide, too thin to see
        if (Math.min(box.width(), box.height()) < MIN_LENS_DP * density) return;
        ImageView picture = scene.picture;
        if (picture == null || picture.getVisibility() != View.VISIBLE) return;
        Drawable d = picture.getDrawable();
        if (!(d instanceof BitmapDrawable)) return;
        Bitmap bmp = ((BitmapDrawable) d).getBitmap();
        if (bmp == null || bmp.isRecycled()) return;
        if (lensFor != bmp) {
            lensShader = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            lensFor = bmp;
            lensPaint.setShader(lensShader);
        }
        // Picture pixels → the picture view → the window → this panel's canvas
        picture.getLocationInWindow(picturePos);
        lensMatrix.set(picture.getImageMatrix());
        lensMatrix.postTranslate(picturePos[0] - winLeft, picturePos[1] - winTop);
        lensMatrix.postScale(1f / scaleX, 1f / scaleY);
        float band = EdgeRings.band(box, 14 * density), pull = 30 * density;
        if (MESH && lensMatrix.invert(lensInverse)) {
            drawLensMesh(canvas, band, pull);
            return;
        }
        rings.build(box, radius, band);
        for (int i = 0; i < rings.count; i++) {
            rings.bend(ringMatrix, lensMatrix, box, i, pull);
            lensShader.setLocalMatrix(ringMatrix);
            canvas.drawPath(rings.paths[i], lensPaint);
            if (DISPERSE && i < DISPERSE_RINGS) dispersion.draw(canvas, rings, i, lensShader, lensMatrix, box, pull);
        }
    }

    // ---------------------------------------------------------------- the lens as one mesh (Android 10+)

    /**
     * Android 10+: the lens drawn as one mesh instead of 20 rings. A grid over the panel, fine along the
     * edge and coarse in the middle, each point told where in the picture to take its colour from (bent
     * as the rings bend it, smoothly from the edge inwards); the GPU draws it in one go, with no steps
     * between rings. The colour fringes are two more meshes. Older Android draws meshes on the CPU.
     */
    private static final boolean MESH = Build.VERSION.SDK_INT >= 29;
    /** Glass with a shorter side than this (dp) gets no lens edge. */
    private static final float MIN_LENS_DP = 72f;
    /** Grid lines across the bent band, on each side; the middle takes MID_STEPS. */
    private static final int BAND_STEPS = 10, MID_STEPS = 2;
    private final Matrix lensInverse = new Matrix(), identity = new Matrix();
    private final android.graphics.Path lensClip = new android.graphics.Path();
    private final RectF lensClipFor = new RectF();
    private float[] xs = new float[0], ys = new float[0], verts = new float[0], tex = new float[0], texRed = new float[0], texBlue = new float[0];
    private short[] cells = new short[0];
    private final float[] pt = new float[2];

    private void drawLensMesh(Canvas canvas, float band, float pull) {
        int nx = axis(box.left, box.right, band, true), ny = axis(box.top, box.bottom, band, false);
        int n = nx * ny;
        if (verts.length != n * 2) {
            verts = new float[n * 2];
            tex = new float[n * 2];
            texRed = new float[n * 2];
            texBlue = new float[n * 2];
        }
        float cx = box.centerX(), cy = box.centerY();
        float halfW = Math.max(1, box.width() / 2f), halfH = Math.max(1, box.height() / 2f);
        for (int j = 0, k = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++, k += 2) {
                float x = xs[i], y = ys[j];
                verts[k] = x;
                verts[k + 1] = y;
                // How far in from the rim (round at the corners); the bend fades from pull at the rim to none at band
                float t = inset(x, y);
                float d = t < band ? pull * (1f - t / band) : 0f;
                source(tex, k, x, y, cx, cy, halfW, halfH, d);
                if (DISPERSE) {
                    source(texRed, k, x, y, cx, cy, halfW, halfH, d * (1f + EdgeRings.Dispersion.SPREAD));
                    source(texBlue, k, x, y, cx, cy, halfW, halfH, d * (1f - EdgeRings.Dispersion.SPREAD));
                }
            }
        }
        int count = (nx - 1) * (ny - 1) * 6;
        if (cells.length != count) {
            cells = new short[count];
            for (int j = 0, c = 0; j < ny - 1; j++) {
                for (int i = 0; i < nx - 1; i++) {
                    short a = (short) (j * nx + i), b = (short) (a + 1), e = (short) (a + nx), f = (short) (e + 1);
                    cells[c++] = a; cells[c++] = b; cells[c++] = e;
                    cells[c++] = b; cells[c++] = f; cells[c++] = e;
                }
            }
        }
        if (!lensClipFor.equals(box)) {
            lensClip.reset();
            lensClip.addRoundRect(box, radius, radius, android.graphics.Path.Direction.CW);
            lensClipFor.set(box);
        }
        lensShader.setLocalMatrix(identity); // texture points are in picture pixels
        int save = canvas.save();
        canvas.clipPath(lensClip);
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, verts.length, verts, 0, tex, 0, null, 0, cells, 0, cells.length, lensPaint);
        if (DISPERSE) dispersion.drawMesh(canvas, box, verts, texRed, texBlue, cells, lensShader);
        canvas.restoreToCount(save);
    }

    /** Where (picture pixels) the point x, y takes its colour from, bent by d (as EdgeRings.bend does), into out at k. */
    private void source(float[] out, int k, float x, float y, float cx, float cy, float halfW, float halfH, float d) {
        pt[0] = cx + (x - cx) * (1f + d / halfW);
        pt[1] = cy + (y - cy) * (1f + d / halfH);
        lensInverse.mapPoints(pt);
        out[k] = pt[0];
        out[k + 1] = pt[1];
    }

    /** How far the point is inside the panel's rounded edge (0 at the rim or outside). */
    private float inset(float x, float y) {
        float l = box.left, t = box.top, r = box.right, b = box.bottom, rad = Math.min(radius, Math.min(box.width(), box.height()) / 2f);
        float ccx = x < l + rad ? l + rad : x > r - rad ? r - rad : Float.NaN;
        float ccy = y < t + rad ? t + rad : y > b - rad ? b - rad : Float.NaN;
        if (!Float.isNaN(ccx) && !Float.isNaN(ccy)) return Math.max(0f, rad - (float) Math.hypot(x - ccx, y - ccy));
        return Math.max(0f, Math.min(Math.min(x - l, r - x), Math.min(y - t, b - y)));
    }

    /** Grid lines from a to b: BAND_STEPS across each bent band, MID_STEPS across the middle. Fills xs or ys; returns the count. */
    private int axis(float a, float b, float band, boolean x) {
        float len = b - a;
        boolean meets = len <= 2 * band + 0.5f; // a narrow panel: the two bands meet in the middle
        int n = meets ? 2 * BAND_STEPS + 1 : 2 * BAND_STEPS + MID_STEPS + 1;
        float[] out = x ? xs : ys;
        if (out.length != n) out = new float[n];
        if (meets) {
            for (int i = 0; i < n; i++) out[i] = a + len * i / (n - 1);
        } else {
            int k = 0;
            for (int i = 0; i <= BAND_STEPS; i++) out[k++] = a + band * i / BAND_STEPS;
            for (int i = 1; i < MID_STEPS; i++) out[k++] = a + band + (len - 2 * band) * i / MID_STEPS;
            for (int i = BAND_STEPS; i >= 0; i--) out[k++] = b - band * i / BAND_STEPS;
        }
        if (x) xs = out; else ys = out;
        return n;
    }

    /** The home screen's dim on the picture, as a colour matrix (the lens paint's filter does the same). */
    private static ColorMatrix dimmed() {
        float k = 1f - Background.DIM_ALPHA / 255f;
        ColorMatrix m = new ColorMatrix();
        m.setScale(k, k, k, 1f);
        return m;
    }

    private void drawTone(Canvas canvas, View screen, float winLeft, float winTop, float w, float h) {
        Luma luma = scene.luma;
        float want = 0f;
        if (luma != null && screen != null && screen.getWidth() > 0 && screen.getHeight() > 0) {
            screen.getLocationInWindow(screenPos);
            float sw = screen.getWidth(), sh = screen.getHeight();
            float l = (winLeft - screenPos[0]) / sw, t = (winTop - screenPos[1]) / sh;
            // The home screen dims the background before the glass sits on it: measure what is really behind
            int dim = glass == Luma.FROST ? Background.FROST_DIM_LIGHT : Background.DIM_ALPHA; // frosted glass is dimmed less
            float shown = luma.average(l, t, l + w / sw, t + h / sh) * (1f - dim / 255f);
            want = Luma.tone(glass, shown);
        }
        if (Float.isNaN(tone)) tone = want;
        else {
            tone += (want - tone) * 0.18f; // a new background (or a video's new scene) fades in, not snaps
            if (Math.abs(want - tone) < 0.002f) tone = want;
            else invalidateSelf();
        }
        if (Math.abs(tone) < 0.004f) return;
        int alpha = Math.round(Math.min(1f, Math.abs(tone)) * 255);
        tonePaint.setColor(tone > 0 ? alpha << 24 : (alpha << 24) | 0xFFFFFF);
        canvas.drawRoundRect(box, radius, radius, tonePaint);
    }

    /** Light falling on the glass from above, gone by the middle. */
    private void drawTop(Canvas canvas) {
        if (TOP[glass] <= 0f) return;
        matrix.setScale(1f, box.height() * 0.5f);
        matrix.postTranslate(0, box.top);
        top.setLocalMatrix(matrix);
        topPaint.setAlpha(Math.round(0.10f * TOP[glass] * 255));
        canvas.drawRoundRect(box, radius, radius, topPaint);
    }

    /** Thickness: the inside of the bottom edge a little darker, as light passing through thick glass is. */
    private void drawDepth(Canvas canvas) {
        float band = Math.min(14 * density, box.height() * 0.4f);
        matrix.setScale(1f, band);
        matrix.postTranslate(0, box.bottom - band);
        depth.setLocalMatrix(matrix);
        depthPaint.setAlpha(Math.round(DEPTH[glass] * 255));
        canvas.drawRoundRect(box, radius, radius, depthPaint);
    }

    /** The bevel along the rim: a crisp bright line and a soft glow inside it, both lit from one side. */
    private void drawEdge(Canvas canvas, float winLeft, float winTop, float scaleX, float scaleY) {
        float angle = DEFAULT_LIGHT, near = 0.6f;
        if (scene.hasLight) {
            // The light is the focus frame: the side of the panel facing it shines
            float lx = (scene.lightX - winLeft) / scaleX, ly = (scene.lightY - winTop) / scaleY;
            float px = Math.max(box.left, Math.min(box.right, lx)), py = Math.max(box.top, Math.min(box.bottom, ly));
            float dx = lx - box.centerX(), dy = ly - box.centerY();
            if (Math.abs(dx) > 1 || Math.abs(dy) > 1) {
                // Measured on a square: a wide dock's end caps and long sides get their fair share of turn
                angle = (float) Math.toDegrees(Math.atan2(dy / Math.max(1, box.height()), dx / Math.max(1, box.width())));
            }
            View screen = scene.screen;
            float reach = screen != null && screen.getWidth() > 0
                    ? (float) Math.hypot(screen.getWidth(), screen.getHeight()) * 0.25f : 500 * density;
            near = 0.6f + 0.4f / (1f + (float) Math.hypot(lx - px, ly - py) / reach); // the panel the frame is on glints most
        }
        // Turned on a square, then stretched to the panel: "top left" is the panel's top-left corner, whatever its shape
        matrix.setRotate(angle);
        matrix.postScale(Math.max(1, box.width()), Math.max(1, box.height()));
        matrix.postTranslate(box.centerX(), box.centerY());
        edge.setLocalMatrix(matrix);
        float strength = EDGE[glass] * near;

        float rw = rimPaint.getStrokeWidth() / 2f, gw = glowPaint.getStrokeWidth() / 2f;
        inset.set(box.left + gw, box.top + gw, box.right - gw, box.bottom - gw);
        float gr = Math.max(0, radius - gw);
        glowPaint.setAlpha(Math.round(Math.min(1f, 0.22f * strength) * 255));
        canvas.drawRoundRect(inset, gr, gr, glowPaint);

        inset.set(box.left + rw, box.top + rw, box.right - rw, box.bottom - rw);
        float rr = Math.max(0, radius - rw);
        rimPaint.setAlpha(Math.round(Math.min(1f, 0.9f * strength) * 255));
        canvas.drawRoundRect(inset, rr, rr, rimPaint);
    }

    @Override public void setAlpha(int alpha) { base.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { base.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    // The base asks to be redrawn through us (the view only knows this drawable)
    @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
    @Override public void scheduleDrawable(Drawable who, Runnable what, long when) { scheduleSelf(what, when); }
    @Override public void unscheduleDrawable(Drawable who, Runnable what) { unscheduleSelf(what); }
}
