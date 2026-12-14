package com.glassprolauncher.web;

/**
 * What the phone page may send (see Advanced-Settings-Spec §6). Pure Java. Not by device tier: the
 * video is played by the TV's hardware decoder, and VideoCheck test-decodes each one on this TV, so
 * only whether the TV can show 4K at all matters. The free space is checked on every upload.
 */
public final class Limits {

    public static final long MB = 1024L * 1024;
    public static final long ICON_MAX = 4 * MB;
    public static final long IMPORT_MAX = 400 * MB;
    /** Push APK: an app (or a .apks / .xapk bundle) sent from the phone; it never becomes a file on the TV. */
    public static final long APK_MAX = 1024 * MB;
    /** Storage kept free on the TV after an upload. */
    public static final long FREE_SPACE_MARGIN = 200 * MB;
    /** Pictures larger than this on either side are refused before decoding (memory guard). */
    public static final int MAX_PICTURE_SIDE = 8192;
    public static final int MAX_NAME_LENGTH = 60;

    public final long pictureMax, videoMax;
    public final int videoSeconds;
    /** Longest side and shortest side allowed for a video (1920x1080 or 3840x2160). */
    public final int videoLong, videoShort;
    public final boolean hevc;

    private Limits(long pictureMax, long videoMax, int videoSeconds, int videoLong, int videoShort, boolean hevc) {
        this.pictureMax = pictureMax;
        this.videoMax = videoMax;
        this.videoSeconds = videoSeconds;
        this.videoLong = videoLong;
        this.videoShort = videoShort;
        this.hevc = hevc;
    }

    /** hevc4k: the TV has a hardware HEVC decoder for 4K, so 4K videos may be tried (each is still test-decoded). */
    public static Limits forDevice(boolean hevc4k) {
        return new Limits(20 * MB, 150 * MB, 60, hevc4k ? 3840 : 1920, hevc4k ? 2160 : 1080, true);
    }

    public boolean videoSizeOk(int width, int height) {
        int l = Math.max(width, height), s = Math.min(width, height);
        return width > 0 && height > 0 && l <= videoLong && s <= videoShort;
    }

    /** Whether an upload of `length` bytes leaves enough room on a disk with `free` bytes free. */
    public static boolean roomFor(long length, long free) {
        return length >= 0 && free - length >= FREE_SPACE_MARGIN;
    }
}
