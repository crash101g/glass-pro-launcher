package com.glassprolauncher;

import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

/** Shared binding and focus visuals for dock and grid tiles (both use item_tile.xml). */
final class Tiles {
    static final float FOCUS_SCALE = 1.08f;
    private static final DecelerateInterpolator EASE = new DecelerateInterpolator(1.6f);

    static void bind(View cell, AppInfo app) {
        View tile = cell.findViewById(R.id.tile);
        ImageView banner = cell.findViewById(R.id.banner);
        ImageView icon = cell.findViewById(R.id.icon);
        TextView label = cell.findViewById(R.id.label);
        tile.setClipToOutline(true);
        label.setText(app.label);
        label.setTypeface(Fonts.outfit(cell.getContext(), 400));
        if (app.banner != null) {
            banner.setImageDrawable(app.banner);
            banner.setVisibility(View.VISIBLE);
            icon.setVisibility(View.GONE);
        } else {
            banner.setImageDrawable(null);
            banner.setVisibility(View.GONE);
            icon.setImageDrawable(app.icon);
            icon.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Sizes a cell for a dock of more than 4 apps: everything in item_tile.xml (204x144dp cell, 180x101dp
     * tile 12dp in and 10dp down, 64dp icon, name 124dp down in 18sp) times scale (4 / apps per row),
     * so a row is always as wide as 4 standard cells and the tiles keep their shape and spacing.
     * The cell's width is left to the dock row (weights) when the caller says so.
     */
    static void size(View cell, float scale, boolean width) {
        float dp = cell.getResources().getDisplayMetrics().density * scale;
        ViewGroup.LayoutParams lp = cell.getLayoutParams();
        if (width) lp.width = Math.round(204 * dp);
        lp.height = cellHeight(cell.getResources().getDisplayMetrics().density, scale);
        cell.setLayoutParams(lp);
        View tile = cell.findViewById(R.id.tile);
        ViewGroup.MarginLayoutParams t = (ViewGroup.MarginLayoutParams) tile.getLayoutParams();
        t.width = Math.round(180 * dp);
        t.height = Math.round(101 * dp);
        t.setMarginStart(Math.round(12 * dp));
        t.topMargin = Math.round(10 * dp);
        tile.setLayoutParams(t);
        View icon = cell.findViewById(R.id.icon);
        ViewGroup.LayoutParams i = icon.getLayoutParams();
        i.width = i.height = Math.round(64 * dp);
        icon.setLayoutParams(i);
        TextView label = cell.findViewById(R.id.label);
        ViewGroup.MarginLayoutParams l = (ViewGroup.MarginLayoutParams) label.getLayoutParams();
        l.topMargin = Math.round(124 * dp);
        label.setLayoutParams(l);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18 * scale);
        int pad = Math.round(6 * dp);
        label.setPaddingRelative(pad, label.getPaddingTop(), pad, label.getPaddingBottom());
    }

    /** A cell's (and so a grid row's) height in pixels, rounded the one way the grid and the focus frame share. */
    static int cellHeight(float density, float scale) {
        return Math.round(144 * density * scale);
    }

    /** Dock tiles: the name shows only on focus (the big title above the dock names it too). */
    static void setFocused(View cell, boolean focused, boolean animate) {
        setFocused(cell, focused, animate, 0f);
    }

    /** idleLabelAlpha: how visible the name is when not focused (grid tiles keep a dim name). */
    static void setFocused(View cell, boolean focused, boolean animate, float idleLabelAlpha) {
        View tile = cell.findViewById(R.id.tile);
        View label = cell.findViewById(R.id.label);
        float scale = focused ? FOCUS_SCALE : 1f;
        float alpha = focused ? 1f : idleLabelAlpha;
        tile.animate().cancel();
        label.animate().cancel();
        if (animate) {
            tile.animate().scaleX(scale).scaleY(scale).setDuration(200).setInterpolator(EASE).start();
            label.animate().alpha(alpha).setDuration(focused ? 220 : 120).start();
        } else {
            tile.setScaleX(scale);
            tile.setScaleY(scale);
            label.setAlpha(alpha);
        }
    }

    private Tiles() {}
}
