package com.glassprolauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;

/**
 * The single translucent "glass" focus highlight. It springs between targets
 * instead of every tile drawing its own border. No blur: a vertical sheen
 * gradient plus a hairline rim reads as glass on a black background.
 */
public class GlassHighlight extends View {

    private final SpringValue x, y, w, h, radius;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Clear glass: a dark hairline along the rim's outer edge, so the frame shows on a bright background too. */
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shadeRect = new RectF();
    private boolean shaded;
    private final Matrix shaderMatrix = new Matrix();
    private final LinearGradient sheen;
    private final RectF rect = new RectF();
    private boolean placed;
    /** Mid and high levels: the frame is glass like the panels, with the same bevel (setLiquid). */
    private boolean liquid;
    private final Paint bevel = new Paint(Paint.ANTI_ALIAS_FLAG), bevelGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SweepGradient bevelShader;
    private final Matrix bevelMatrix = new Matrix();
    private final RectF glowRect = new RectF();

    public GlassHighlight(Context context, AttributeSet attrs) {
        super(context, attrs);
        SpringValue.Listener redraw = v -> {
            invalidate();
            reportMoved();
        };
        x = new SpringValue(420f, 0.72f, redraw);
        y = new SpringValue(420f, 0.72f, redraw);
        w = new SpringValue(420f, 0.78f, redraw);
        h = new SpringValue(420f, 0.78f, redraw);
        radius = new SpringValue(420f, 1f, redraw);
        // Unit gradient, scaled to the highlight's height each frame
        sheen = new LinearGradient(0, 0, 0, 1,
                new int[] {0x70FFFFFF, 0x4DFFFFFF, 0x40FFFFFF},
                new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        fill.setShader(sheen);
        rim.setStyle(Paint.Style.STROKE);
        // A bright 3dp rim: the hairline it replaced vanished at sofa distance on dark tiles
        rim.setStrokeWidth(getResources().getDisplayMetrics().density * 3f);
        rim.setColor(RIM);
        shade.setStyle(Paint.Style.STROKE);
        shade.setStrokeWidth(getResources().getDisplayMetrics().density);
        shade.setColor(0x59000000);
        // Lit from the top left, and again (fainter) from the bottom right, as the glass panels are (GlassDrawable)
        bevelShader = new SweepGradient(0, 0,
                new int[] {0xFFFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x8CFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0xFFFFFFFF},
                new float[] {0f, 0.14f, 0.36f, 0.5f, 0.64f, 0.86f, 1f});
        float d = getResources().getDisplayMetrics().density;
        bevel.setShader(bevelShader);
        bevel.setStyle(Paint.Style.STROKE);
        bevel.setStrokeWidth(d * 3f);
        bevelGlow.setShader(bevelShader);
        bevelGlow.setStyle(Paint.Style.STROKE);
        bevelGlow.setStrokeWidth(d * 7f);
        bevelGlow.setAlpha(0x5C);
        setWillNotDraw(false);
    }

    /** Told where the frame's centre is (window pixels) as it moves: the glass panels catch its light. */
    public interface OnMoved {
        void moved(float x, float y);
    }

    private OnMoved onMoved;
    private final int[] windowPos = new int[2];

    public void setOnMoved(OnMoved listener) {
        onMoved = listener;
        reportMoved();
    }

    private void reportMoved() {
        if (onMoved == null || !placed) return;
        getLocationInWindow(windowPos);
        onMoved.moved(windowPos[0] + x.value() + w.value() / 2f, windowPos[1] + y.value() + h.value() / 2f);
    }

    private static final int RIM = 0xE6FFFFFF, RIM_CARRYING = 0xFF5EC8FF, RIM_LIQUID = 0xA6FFFFFF;

    /** Move mode: an accent rim marks the tile being carried. */
    public void setCarrying(boolean carrying) {
        rim.setColor(carrying ? RIM_CARRYING : RIM);
        invalidate();
    }

    /**
     * Mid and high levels: the frame looks like the glass panels: a lighter fill, a softer rim, and the
     * panels' bright bevel on top (brightest at the top left and bottom right), so it reads as a piece of glass.
     */
    public void setLiquid(boolean on) {
        if (liquid == on) return;
        liquid = on;
        invalidate();
    }

    /** Clear glass on or off: the dark ring outside the rim. */
    public void setShaded(boolean on) {
        if (shaded == on) return;
        shaded = on;
        invalidate();
    }

    /** The next moveTo jumps there: no frames run while the screen is away, so a glide would stop halfway. */
    public void jumpNext() {
        placed = false;
    }

    /** Jelly pop: the frame grows from a little smaller around its centre and wobbles in, as the menus pop. */
    private float pop = 1f;
    private android.animation.ValueAnimator popAnim;

    /**
     * Pops the frame like the menus: from the given size (a fraction of its own) to full, overshooting and settling.
     * Used when it crosses between the top bar, the dock and the apps below.
     */
    public void pop(float from) {
        if (popAnim != null) popAnim.cancel();
        popAnim = android.animation.ValueAnimator.ofFloat(from, 1f);
        popAnim.setDuration(650); // as long as a menu's pop, so the wobble shows
        popAnim.setInterpolator(t -> (float) (1 - Math.exp(-5.5 * t) * Math.cos(3.5 * Math.PI * t)));
        popAnim.addUpdateListener(a -> { pop = (float) a.getAnimatedValue(); invalidate(); });
        popAnim.start();
    }

    /** Move to a rect in this view's coordinates. The first call snaps. */
    public void moveTo(float left, float top, float width, float height, float cornerRadius) {
        if (!placed) {
            placed = true;
            x.snapTo(left); y.snapTo(top); w.snapTo(width); h.snapTo(height); radius.snapTo(cornerRadius);
            reportMoved();
            return;
        }
        x.animateTo(left); y.animateTo(top); w.animateTo(width); h.animateTo(height); radius.animateTo(cornerRadius);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!placed) return;
        float pw = w.value() * pop, ph = h.value() * pop; // popping: scaled around its centre
        float px = x.value() + (w.value() - pw) / 2f, py = y.value() + (h.value() - ph) / 2f;
        rect.set(px, py, px + pw, py + ph);
        shaderMatrix.setScale(1f, rect.height());
        shaderMatrix.postTranslate(0, rect.top);
        sheen.setLocalMatrix(shaderMatrix);
        float r = radius.value() * pop;
        if (shaded) {
            // A hairline hugging the rim's outer edge (the rim is 3dp, centred on the edge), so it reads as the rim's own edge
            float o = rim.getStrokeWidth() / 2f + shade.getStrokeWidth() / 2f;
            shadeRect.set(rect.left - o, rect.top - o, rect.right + o, rect.bottom + o);
            canvas.drawRoundRect(shadeRect, r + o, r + o, shade);
        }
        fill.setAlpha(liquid ? 0xA6 : 0xFF); // glass: a lighter sheen over the tile
        canvas.drawRoundRect(rect, r, r, fill);
        boolean carrying = rim.getColor() == RIM_CARRYING;
        if (liquid && !carrying) rim.setColor(RIM_LIQUID); // the bevel brightens it where the light falls
        canvas.drawRoundRect(rect, r, r, rim);
        if (liquid && !carrying) rim.setColor(RIM);
        if (liquid) {
            bevelMatrix.setRotate(225f); // from the top left, on a square stretched to the frame
            bevelMatrix.postScale(Math.max(1, rect.width()), Math.max(1, rect.height()));
            bevelMatrix.postTranslate(rect.centerX(), rect.centerY());
            bevelShader.setLocalMatrix(bevelMatrix);
            float g = rim.getStrokeWidth() / 2f + bevelGlow.getStrokeWidth() / 2f;
            glowRect.set(rect.left + g, rect.top + g, rect.right - g, rect.bottom - g);
            if (glowRect.width() > 0 && glowRect.height() > 0) canvas.drawRoundRect(glowRect, Math.max(0, r - g), Math.max(0, r - g), bevelGlow);
            canvas.drawRoundRect(rect, r, r, bevel);
        }
    }
}
