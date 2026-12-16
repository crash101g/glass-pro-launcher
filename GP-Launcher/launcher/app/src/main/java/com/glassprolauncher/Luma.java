package com.glassprolauncher;

/**
 * How bright the background is, as a coarse grid of luminance (0 black .. 1 white), so each glass
 * panel can see how bright it is behind it and adjust its tint (tone). Plain Java: no Android here.
 */
final class Luma {

    /** Cells across; rows follow the picture's shape. Coarse on purpose: a panel averages many cells anyway. */
    static final int COLUMNS = 48;

    final int columns, rows;
    private final float[] cells;

    private Luma(int columns, int rows, float[] cells) {
        this.columns = columns;
        this.rows = rows;
        this.cells = cells;
    }

    /** The grid of a picture given as ARGB pixels (any size; a small copy of the background is plenty). */
    static Luma of(int[] argb, int width, int height) {
        if (width <= 0 || height <= 0 || argb.length < width * height) return null;
        int columns = Math.min(COLUMNS, width);
        int rows = Math.max(1, Math.min(height, Math.round(columns * (float) height / width)));
        float[] sum = new float[columns * rows];
        int[] count = new int[columns * rows];
        for (int y = 0; y < height; y++) {
            int row = y * rows / height;
            for (int x = 0; x < width; x++) {
                int c = argb[y * width + x];
                int cell = row * columns + x * columns / width;
                sum[cell] += luminance(c);
                count[cell]++;
            }
        }
        for (int i = 0; i < sum.length; i++) sum[i] = count[i] > 0 ? sum[i] / count[i] : 0f;
        return new Luma(columns, rows, sum);
    }

    /** Perceived brightness of one ARGB colour (Rec. 709 weights on the sRGB values), 0..1. */
    static float luminance(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f;
    }

    /** Average brightness over a part of the screen, given as fractions of its width and height (0..1). */
    float average(float left, float top, float right, float bottom) {
        int c0 = clamp((int) Math.floor(left * columns), columns - 1), c1 = clamp((int) Math.ceil(right * columns) - 1, columns - 1);
        int r0 = clamp((int) Math.floor(top * rows), rows - 1), r1 = clamp((int) Math.ceil(bottom * rows) - 1, rows - 1);
        if (c1 < c0) c1 = c0;
        if (r1 < r0) r1 = r0;
        float sum = 0f;
        for (int r = r0; r <= r1; r++) for (int c = c0; c <= c1; c++) sum += cells[r * columns + c];
        return sum / ((r1 - r0 + 1) * (c1 - c0 + 1));
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }

    // ---------------------------------------------------------------- tone

    static final int BASIC = 0, FROST = 1, CLEAR = 2;

    /**
     * luminance: what shows behind the panel, after the home screen's dimming (0.55 at most; frosted glass
     * on mid and high levels is dimmed less, up to 0.78).
     * How much a panel's glass changes for the brightness behind it: positive darkens (that much black,
     * 0..1 alpha), so white words stay readable on a bright background; negative lightens (that much
     * white), so the glass still shows on a very dark one. Frosted glass changes; basic glass, nearly
     * solid, only a touch; clear glass not at all, so it stays as see-through as it is.
     */
    static float tone(int glass, float luminance) {
        switch (glass) {
            case FROST:
                return ramp(luminance, 0.20f, 0.50f) * 0.26f - (1f - ramp(luminance, 0f, 0.08f)) * 0.05f;
            case BASIC:
                return ramp(luminance, 0.26f, 0.55f) * 0.08f;
            default: // clear glass is left as it is: any tint would cloud what shows through
                return 0f;
        }
    }

    /** 0 at or below from, 1 at or above to, smooth in between. */
    static float ramp(float v, float from, float to) {
        float t = Math.max(0f, Math.min(1f, (v - from) / (to - from)));
        return t * t * (3f - 2f * t);
    }
}
