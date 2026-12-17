package com.glassprolauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Three little bars beating in the compact clock's time pill while something plays, as the Dynamic Island
 * shows; paused, they lie down flat. About 30 frames a second, and only while they show.
 */
public class IslandBars extends View {
    private static final long FRAME_MS = 33;
    /** Each bar's own speed and start, so they never move together. */
    private static final float[] SPEED = {5.1f, 7.3f, 6.2f}, PHASE = {0f, 1.9f, 3.7f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean playing;
    /** Rest height while paused, 0..1 of the view; eased to and from the beat. */
    private float level;

    public IslandBars(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(0xF2FFFFFF);
    }

    void setPlaying(boolean on) {
        if (playing == on) return;
        playing = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        int n = SPEED.length;
        float gap = w * 0.2f, bar = (w - gap * (n - 1)) / n, r = bar / 2f;
        float t = SystemClock.uptimeMillis() / 1000f;
        // Towards the beat while playing, down to a dot when paused (smoothly, a frame at a time)
        level += ((playing ? 1f : 0f) - level) * 0.18f;
        if (Math.abs(level - (playing ? 1f : 0f)) < 0.01f) level = playing ? 1f : 0f;
        for (int i = 0; i < n; i++) {
            float beat = 0.5f + 0.5f * (float) Math.sin(t * SPEED[i] + PHASE[i]) * (float) Math.sin(t * SPEED[i] * 0.37f + PHASE[i] * 2);
            float hi = bar + (h - bar) * (0.25f + 0.75f * Math.abs(beat)) * level;
            float x = i * (bar + gap), top = (h - hi) / 2f;
            canvas.drawRoundRect(x, top, x + bar, top + hi, r, r, paint);
        }
        boolean moving = playing || level > 0;
        // Not while it can't be seen (the pill faded away with the dock): invalidate() starts it again
        if (moving && isShown() && seen()) postInvalidateDelayed(FRAME_MS);
    }

    private boolean seen() {
        for (View v = this; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getAlpha() <= 0f) return false;
        }
        return true;
    }
}
