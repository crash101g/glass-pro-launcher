package com.glassprolauncher;

import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Thick glass bends the light at its edges, so what lies just outside a panel shows inside its rim.
 * Drawn as a few narrow rings along the edge, each showing the background pulled in from further out
 * (most at the very edge, less inwards); with enough rings the steps between them don't show. Used by
 * frosted glass (on its blur) and clear glass (on the picture itself). The ring shapes are built once
 * per panel size, so a frame only costs one more draw of the background per ring.
 */
final class EdgeRings {

    /** How many rings: more for a sharp picture behind (each step between rings is smaller). */
    final int count;
    final Path[] paths;

    EdgeRings(int count) {
        this.count = count;
        paths = new Path[count];
    }

    private final RectF builtFor = new RectF(), inner = new RectF();
    private float builtRadius = -1;

    /** Shapes the rings for this rounded box (band: how wide all of them are together). */
    void build(RectF box, float radius, float band) {
        if (box.equals(builtFor) && radius == builtRadius) return;
        builtFor.set(box);
        builtRadius = radius;
        float step = band / count;
        for (int i = 0; i < count; i++) {
            float in = step * (i + 1), out = step * i;
            inner.set(box.left + in, box.top + in, box.right - in, box.bottom - in);
            Path inside = new Path();
            inside.addRoundRect(inner, Math.max(0, radius - in), Math.max(0, radius - in), Path.Direction.CW);
            inner.set(box.left + out, box.top + out, box.right - out, box.bottom - out);
            Path ring = new Path();
            ring.addRoundRect(inner, Math.max(0, radius - out), Math.max(0, radius - out), Path.Direction.CW);
            ring.op(inside, Path.Op.DIFFERENCE);
            paths[i] = ring;
        }
    }

    /**
     * Sets out to m (background pixels to canvas) bent for ring i: the ring shows what lies further out,
     * pull at the very edge and less for the inner rings.
     */
    void bend(Matrix out, Matrix m, RectF box, int i, float pull) {
        float d = pull * (1f - (i + 0.5f) / count);
        float halfW = Math.max(1, box.width() / 2f), halfH = Math.max(1, box.height() / 2f);
        out.set(m);
        out.postScale(halfW / (halfW + d), halfH / (halfH + d), box.centerX(), box.centerY());
    }

    /** The band's width: up to max, never more than a quarter of the panel's short side (the pills are small). */
    static float band(RectF box, float max) {
        return Math.min(max, Math.min(box.width(), box.height()) / 4f);
    }

    /**
     * Thick glass splits light into colours where it bends it most: red bends a little more than green,
     * blue a little less, so hard edges in the picture get faint red and blue fringes along the rim. Drawn
     * on a ring already drawn normally: its red and blue are taken out (multiplied by green only), then
     * added back from the picture bent a little more (red) and a little less (blue). Three more draws per
     * ring, so only on the outer rings, where the bend is big enough for the fringes to show. Clear glass's lens
     * only: frosted glass's blur has no hard edges to split.
     */
    static final class Dispersion {

        /** How much more red bends, and less blue, than green (a fraction of the bend). */
        static final float SPREAD = 0.10f;

        private final Paint knock = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint red, blue;
        private final Matrix bent = new Matrix();

        /** base: the colour change the picture is drawn with (the home screen's dim), or null. */
        Dispersion(ColorMatrix base) {
            knock.setColor(0xFF00FF00);
            knock.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.MULTIPLY));
            red = channel(base, 0);
            blue = channel(base, 2);
        }

        private static Paint channel(ColorMatrix base, int c) {
            float[] keep = new float[20];
            keep[c * 5 + c] = 1f;
            keep[18] = 1f; // alpha unchanged
            ColorMatrix m = base == null ? new ColorMatrix() : new ColorMatrix(base);
            m.postConcat(new ColorMatrix(keep));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            p.setColorFilter(new ColorMatrixColorFilter(m));
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            return p;
        }

        /**
         * The same for a whole mesh (GlassDrawable, Android 10+), already drawn: red and blue taken out over
         * the box (inside the canvas's clip), then added back from meshes bent a little more and a little less.
         */
        void drawMesh(Canvas canvas, RectF box, float[] verts, float[] texRed, float[] texBlue, short[] cells, Shader shader) {
            if (red.getShader() != shader) {
                red.setShader(shader);
                blue.setShader(shader);
            }
            canvas.drawRect(box, knock);
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, verts.length, verts, 0, texRed, 0, null, 0, cells, 0, cells.length, red);
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, verts.length, verts, 0, texBlue, 0, null, 0, cells, 0, cells.length, blue);
        }

        /** Splits ring i (already drawn with the picture through m, bent by pull) into its colours. */
        void draw(Canvas canvas, EdgeRings rings, int i, Shader shader, Matrix m, RectF box, float pull) {
            Path ring = rings.paths[i];
            if (red.getShader() != shader) {
                red.setShader(shader);
                blue.setShader(shader);
            }
            canvas.drawPath(ring, knock);
            rings.bend(bent, m, box, i, pull * (1f + SPREAD));
            shader.setLocalMatrix(bent);
            canvas.drawPath(ring, red);
            rings.bend(bent, m, box, i, pull * (1f - SPREAD));
            shader.setLocalMatrix(bent);
            canvas.drawPath(ring, blue);
        }
    }
}
