package com.glassprolauncher;

import android.graphics.drawable.Drawable;

/** One row of Glass's dropdown menu (see HomeActivity.openMenu). */
final class MenuItem {
    final CharSequence label; // null = a divider line
    final String detail; // smaller second line explaining the item, or null
    final Runnable action; // null = a status line, caption or divider that focus skips
    boolean caption; // small muted heading (e.g. the app name above a tile's menu)
    boolean option; // one of a set of choices, the current one marked with a leading ✓
    Drawable icon; // small picture before the label (the icon picker's previews), or null
    Drawable endIcon; // at the row's right edge, so a column of them lines up (the Bluetooth peek's dots), or null
    android.graphics.Bitmap picture; // a whole row that is a picture (the QR code); label is its description
    boolean paragraph; // several lines of text that wrap (release notes in the centred panel); focus skips it
    boolean title; // the centred panel's heading, larger

    static MenuItem paragraph(CharSequence text) {
        MenuItem item = new MenuItem(text, null);
        item.paragraph = true;
        return item;
    }

    static MenuItem title(CharSequence text) {
        MenuItem item = new MenuItem(text, null);
        item.title = true;
        return item;
    }

    static MenuItem picture(CharSequence description, android.graphics.Bitmap picture) {
        MenuItem item = new MenuItem(description, null);
        item.picture = picture;
        return item;
    }

    static MenuItem option(String label, boolean current, Runnable action) {
        MenuItem item = new MenuItem(current ? "✓  " + label : label, action);
        item.option = true;
        return item;
    }

    static MenuItem caption(CharSequence label) {
        MenuItem item = new MenuItem(label, null);
        item.caption = true;
        return item;
    }

    static MenuItem divider() {
        return new MenuItem(null, null);
    }

    MenuItem(CharSequence label, Runnable action) {
        this(label, null, action);
    }

    MenuItem(CharSequence label, String detail, Runnable action) {
        this.label = label;
        this.detail = detail;
        this.action = action;
    }
}
