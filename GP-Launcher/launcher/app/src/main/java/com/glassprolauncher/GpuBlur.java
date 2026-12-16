package com.glassprolauncher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;

import androidx.annotation.RequiresApi;

/**
 * Live frost on Android 12 and later: the small video frame is drawn into a RenderNode that the
 * GPU blurs (RenderEffect), so the CPU only copies the frame and never blurs it. Frosted panels draw
 * their slice of the node. Only loaded on API 31+; older TVs use the CPU blur in Look.
 */
final class GpuBlur {

    private final RenderNode node;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int width, height;

    /** radius: in the small frame's pixels, matched to the CPU blur so both look the same. */
    @RequiresApi(31)
    GpuBlur(float radius) {
        node = new RenderNode("frost");
        node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
    }

    /** Colours each frame on its way in (frosted glass's vividness), or null for none. Saturation is linear, so before the blur is the same as after. */
    void setFilter(android.graphics.ColorFilter filter) {
        paint.setColorFilter(filter);
    }

    /** Shows this frame from now on. The bitmap must stay untouched until the next call (the GPU reads it). */
    @RequiresApi(31)
    void show(Bitmap frame) {
        width = frame.getWidth();
        height = frame.getHeight();
        node.setPosition(0, 0, width, height);
        RecordingCanvas c = node.beginRecording(width, height);
        try {
            c.drawBitmap(frame, 0, 0, paint);
        } finally {
            node.endRecording();
        }
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    /** Draws the blurred frame through m (frame pixels to canvas); false if this canvas can't (software drawing). */
    @RequiresApi(31)
    boolean draw(Canvas canvas, Matrix m) {
        if (width == 0 || !canvas.isHardwareAccelerated() || !node.hasDisplayList()) return false;
        int save = canvas.save();
        canvas.concat(m);
        canvas.drawRenderNode(node);
        canvas.restoreToCount(save);
        return true;
    }
}
