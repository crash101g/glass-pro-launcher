package com.glassprolauncher;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * Frosted glass for one panel: draws the part of the blurred background that lies behind the panel
 * (found from where the panel is on screen right now), the same dim the background gets, a light
 * tint and an edge. The blurred picture is small (Background.BLUR_WIDTH wide) and scaled up with
 * filtering, which is what makes it look frosted; drawing it costs about as much as a plain fill.
 */
final class FrostDrawable extends Drawable {

    /** Shared by every panel; swapped when the background (or, for live frost, the video frame) changes. */
    static final class Source {
        Bitmap blur;
        /** Live frost on Android 12+: the GPU-blurred video frame, drawn instead of blur when set. */
        GpuBlur gpu;
        View screen;
        /** Makes what shows through more colourful (mid and high levels); null: as it is. */
        ColorFilter vivid;
        /** Bend what shows through at the edges, like thick glass (high level). */
        boolean refract;
        /** The dim over the blur: the background's own, or lighter on mid and high levels. */
        int dim = Background.DIM_ALPHA;
    }

    private final View owner;
    private final Source source;
    private final float radius;
    private final int tint, stroke;
    private final float strokeWidth;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private BitmapShader shader;
    private Bitmap shaderFor;
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF box = new RectF(), srcF = new RectF(), dstF = new RectF();
    private final Rect src = new Rect();
    private final int[] ownerPos = new int[2], screenPos = new int[2];

    FrostDrawable(View owner, Source source, float radius, int tint, int stroke, float strokeWidth) {
        this.owner = owner;
        this.source = source;
        this.radius = radius;
        this.tint = tint;
        this.stroke = stroke;
        this.strokeWidth = strokeWidth;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(strokeWidth);
        edge.setColor(stroke);
        dim.setColor(Color.argb(Background.DIM_ALPHA, 0, 0, 0));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        box.set(b.left + strokeWidth / 2, b.top + strokeWidth / 2, b.right - strokeWidth / 2, b.bottom - strokeWidth / 2);
        clip.reset();
        clip.addRoundRect(box, radius, radius, Path.Direction.CW);
        Bitmap blur = source.blur;
        GpuBlur gpu = Build.VERSION.SDK_INT >= 31 ? source.gpu : null;
        View screen = source.screen;
        boolean haveBlur = gpu != null && gpu.width() > 0 || blur != null && !blur.isRecycled();
        if (haveBlur && screen != null && screen.getWidth() > 0) {
            int bw = gpu != null && gpu.width() > 0 ? gpu.width() : blur.getWidth();
            int bh = gpu != null && gpu.width() > 0 ? gpu.height() : blur.getHeight();
            owner.getLocationInWindow(ownerPos);
            screen.getLocationInWindow(screenPos);
            float sx = (float) bw / screen.getWidth(), sy = (float) bh / screen.getHeight();
            // The panel may be scaled (menus grow in): map its drawn box back to screen pixels
            float scaleX = owner.getScaleX() == 0 ? 1 : owner.getScaleX(), scaleY = owner.getScaleY() == 0 ? 1 : owner.getScaleY();
            float left = ownerPos[0] - screenPos[0], top = ownerPos[1] - screenPos[1];
            float w = b.width() * scaleX, h = b.height() * scaleY;
            src.set(clamp(left * sx, bw), clamp(top * sy, bh), clamp((left + w) * sx, bw), clamp((top + h) * sy, bh));
            if (src.width() > 0 && src.height() > 0) {
                srcF.set(src); // reused: this runs every frame while a panel slides or live frost plays
                dstF.set(b);
                matrix.setRectToRect(srcF, dstF, Matrix.ScaleToFit.FILL);
                boolean drawn = drawBlur(canvas, clip, matrix, gpu, blur);
                if (drawn && source.refract) refract(canvas, gpu, blur);
                if (drawn) { // the background's own dim (lighter on mid and high)
                    if (dim.getAlpha() != source.dim) dim.setColor(Color.argb(source.dim, 0, 0, 0));
                    canvas.drawPath(clip, dim);
                }
            }
        }
        fill.setColor(tint);
        canvas.drawPath(clip, fill);
        if (strokeWidth > 0) canvas.drawPath(clip, edge);
    }

    /** Draws the blur, through m (blur pixels to canvas), inside path. False if there was nothing to draw. */
    private boolean drawBlur(Canvas canvas, Path path, Matrix m, GpuBlur gpu, Bitmap blur) {
        if (gpu != null && Build.VERSION.SDK_INT >= 31) {
            int save = canvas.save();
            canvas.clipPath(path);
            boolean drawn = gpu.draw(canvas, m);
            canvas.restoreToCount(save);
            if (drawn) return true;
        }
        if (blur == null || blur.isRecycled()) return false;
        if (bitmapPaint.getColorFilter() != source.vivid) bitmapPaint.setColorFilter(source.vivid);
        // A shader rather than a clip: the rounded corners stay anti-aliased
        if (shaderFor != blur) {
            shader = new BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shaderFor = blur;
            bitmapPaint.setShader(shader);
        }
        shader.setLocalMatrix(m);
        canvas.drawPath(path, bitmapPaint);
        return true;
    }

    // ---------------------------------------------------------------- bent edges (high tier)

    private final EdgeRings rings = new EdgeRings(5); // the blur is smooth: a few rings are enough
    private final Matrix ringMatrix = new Matrix();

    /**
     * Thick glass's bent edges (EdgeRings), on the blur. No colour fringes (EdgeRings.Dispersion) here:
     * the blur has no hard edges to split, so they couldn't be seen.
     */
    private void refract(Canvas canvas, GpuBlur gpu, Bitmap blur) {
        float density = owner.getResources().getDisplayMetrics().density;
        rings.build(box, radius, EdgeRings.band(box, 15 * density));
        for (int i = 0; i < rings.count; i++) {
            rings.bend(ringMatrix, matrix, box, i, 22 * density);
            drawBlur(canvas, rings.paths[i], ringMatrix, gpu, blur);
        }
    }

    private static int clamp(float v, int max) {
        return Math.max(0, Math.min(max, Math.round(v)));
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
