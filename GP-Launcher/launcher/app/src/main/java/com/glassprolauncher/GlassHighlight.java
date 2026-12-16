package com.glassprolauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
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

    public GlassHighlight(Context context, AttributeSet attrs) {
        super(context, attrs);
        SpringValue.Listener redraw = v -> invalidate();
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
        setWillNotDraw(false);
    }

    private static final int RIM = 0xE6FFFFFF, RIM_CARRYING = 0xFF5EC8FF;

    /** Move mode: an accent rim marks the tile being carried. */
    public void setCarrying(boolean carrying) {
        rim.setColor(carrying ? RIM_CARRYING : RIM);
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

    /** Move to a rect in this view's coordinates. The first call snaps. */
    public void moveTo(float left, float top, float width, float height, float cornerRadius) {
        if (!placed) {
            placed = true;
            x.snapTo(left); y.snapTo(top); w.snapTo(width); h.snapTo(height); radius.snapTo(cornerRadius);
            return;
        }
        x.animateTo(left); y.animateTo(top); w.animateTo(width); h.animateTo(height); radius.animateTo(cornerRadius);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!placed) return;
        rect.set(x.value(), y.value(), x.value() + w.value(), y.value() + h.value());
        shaderMatrix.setScale(1f, rect.height());
        shaderMatrix.postTranslate(0, rect.top);
        sheen.setLocalMatrix(shaderMatrix);
        float r = radius.value();
        if (shaded) {
            // A hairline hugging the rim's outer edge (the rim is 3dp, centred on the edge), so it reads as the rim's own edge
            float o = rim.getStrokeWidth() / 2f + shade.getStrokeWidth() / 2f;
            shadeRect.set(rect.left - o, rect.top - o, rect.right + o, rect.bottom + o);
            canvas.drawRoundRect(shadeRect, r + o, r + o, shade);
        }
        canvas.drawRoundRect(rect, r, r, fill);
        canvas.drawRoundRect(rect, r, r, rim);
    }
}
