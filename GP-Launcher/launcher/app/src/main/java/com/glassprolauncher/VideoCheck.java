package com.glassprolauncher;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.view.Surface;

import com.glassprolauncher.web.Limits;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Checks a video for the background before it is used: format, size, length and HDR from the file,
 * then a real decoding test of its first seconds on this TV's hardware decoder. What a decoder
 * claims it can do is often wrong on cheap boxes; this measures what it actually does with this video.
 * Runs in the :web process, so a decoder that crashes takes only the phone page's server with it.
 */
final class VideoCheck {

    /** Why a video was refused (the phone page shows the matching message), or OK. */
    enum Verdict { OK, NOT_VIDEO, FORMAT, TOO_BIG, TOO_LONG, HDR, NO_DECODER, TOO_SLOW }

    static final class Result {
        Verdict verdict;
        int width, height;
        long durationUs;
        float frameRate, decodeFps;
        String mime = "";

        Result(Verdict v) {
            verdict = v;
        }
    }

    static final long TEST_MEDIA_US = 5_000_000L;
    static final long TEST_TIMEOUT_MS = 25_000;
    /** The decoder must manage at least this share of the video's own frame rate. */
    static final float MIN_SPEED = 0.95f;

    static Result check(File video, Limits limits) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(video.getPath());
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    track = i;
                    format = f;
                    break;
                }
            }
            if (format == null) return new Result(Verdict.NOT_VIDEO);
            Result r = new Result(Verdict.OK);
            r.mime = format.getString(MediaFormat.KEY_MIME);
            r.width = format.containsKey(MediaFormat.KEY_WIDTH) ? format.getInteger(MediaFormat.KEY_WIDTH) : 0;
            r.height = format.containsKey(MediaFormat.KEY_HEIGHT) ? format.getInteger(MediaFormat.KEY_HEIGHT) : 0;
            r.durationUs = format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) : 0;
            if (r.durationUs <= 0) r.durationUs = containerDurationUs(video); // some recorders leave the track's empty
            r.frameRate = format.containsKey(MediaFormat.KEY_FRAME_RATE) ? frameRate(format) : 30f;
            boolean avc = MediaFormat.MIMETYPE_VIDEO_AVC.equals(r.mime);
            boolean hevc = MediaFormat.MIMETYPE_VIDEO_HEVC.equals(r.mime);
            if (!avc && !(hevc && limits.hevc)) return verdict(r, Verdict.FORMAT);
            if (!limits.videoSizeOk(r.width, r.height)) return verdict(r, Verdict.TOO_BIG);
            if (r.durationUs <= 0 || r.durationUs > limits.videoSeconds * 1_000_000L + 500_000L) return verdict(r, Verdict.TOO_LONG);
            if (isHdr(format)) return verdict(r, Verdict.HDR);
            String decoder = hardwareDecoder(format);
            if (decoder == null) return verdict(r, Verdict.NO_DECODER);
            ex.selectTrack(track);
            float fps = decodeTest(ex, format, decoder, r.durationUs);
            r.decodeFps = fps;
            if (fps < r.frameRate * MIN_SPEED) return verdict(r, Verdict.TOO_SLOW);
            return r;
        } catch (IOException | RuntimeException e) {
            return new Result(Verdict.NOT_VIDEO);
        } finally {
            ex.release();
        }
    }

    private static Result verdict(Result r, Verdict v) {
        r.verdict = v;
        return r;
    }

    private static float frameRate(MediaFormat f) {
        try {
            return f.getInteger(MediaFormat.KEY_FRAME_RATE);
        } catch (ClassCastException e) {
            return f.getFloat(MediaFormat.KEY_FRAME_RATE);
        }
    }

    /** PQ (HDR10) or HLG: shown on the normal-range home screen it would look washed out. */
    private static boolean isHdr(MediaFormat f) {
        if (!f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) return false;
        int transfer = f.getInteger(MediaFormat.KEY_COLOR_TRANSFER);
        return transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG;
    }

    private static String hardwareDecoder(MediaFormat format) {
        String mime = format.getString(MediaFormat.KEY_MIME);
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (info.isEncoder() || DeviceTier.isSoftware(info.getName())) continue;
            for (String type : info.getSupportedTypes()) {
                if (!type.equalsIgnoreCase(mime)) continue;
                MediaCodecInfo.VideoCapabilities v = info.getCapabilitiesForType(type).getVideoCapabilities();
                int w = format.containsKey(MediaFormat.KEY_WIDTH) ? format.getInteger(MediaFormat.KEY_WIDTH) : 0;
                int h = format.containsKey(MediaFormat.KEY_HEIGHT) ? format.getInteger(MediaFormat.KEY_HEIGHT) : 0;
                if (v == null || v.isSizeSupported(w, h)) return info.getName();
            }
        }
        return null;
    }

    /**
     * Decodes up to TEST_MEDIA_US of the video as fast as the decoder goes, into a surface that is
     * never shown (as playback would, without drawing). Returns frames decoded per second of wall time.
     */
    /** The file's own length (the container's), or 0 if it doesn't say. */
    private static long containerDurationUs(File video) {
        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
        try {
            mmr.setDataSource(video.getPath());
            String ms = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            return ms == null ? 0 : Long.parseLong(ms.trim()) * 1000L;
        } catch (RuntimeException e) {
            return 0;
        } finally {
            try {
                mmr.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static float decodeTest(MediaExtractor ex, MediaFormat format, String decoderName, long durationUs) throws IOException {
        SurfaceTexture texture = null;
        Surface surface = null;
        MediaCodec codec = null;
        long limitUs = Math.min(TEST_MEDIA_US, durationUs);
        int frames = 0;
        long start = System.nanoTime();
        try {
            texture = Build.VERSION.SDK_INT >= 26 ? new SurfaceTexture(false) : new SurfaceTexture(0);
            surface = new Surface(texture);
            codec = MediaCodec.createByCodecName(decoderName);
            codec.configure(format, surface, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            while (true) {
                if ((System.nanoTime() - start) / 1_000_000 > TEST_TIMEOUT_MS) break;
                if (!inputDone) {
                    int in = codec.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        ByteBuffer buf = codec.getInputBuffer(in);
                        int size = buf == null ? -1 : ex.readSampleData(buf, 0);
                        long t = ex.getSampleTime();
                        if (size < 0 || t > limitUs) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(in, 0, size, t, 0);
                            ex.advance();
                        }
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 10_000);
                if (out >= 0) {
                    boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0 || !end) frames++;
                    codec.releaseOutputBuffer(out, false);
                    if (end) break;
                }
            }
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (RuntimeException ignored) {
                }
                codec.release();
            }
            if (surface != null) surface.release();
            if (texture != null) texture.release();
        }
        double seconds = Math.max(0.001, (System.nanoTime() - start) / 1e9);
        return (float) (frames / seconds);
    }

    /**
     * The video's first frame as a picture (the frosted-glass still and the loading picture). A video
     * that fades in from black would make the frosted glass black: then the first frame a little way
     * in that isn't dark.
     */
    static boolean saveFirstFrame(File video, File out, int maxWidth) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(video.getPath());
            long durationUs = 0;
            try {
                String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (ms != null) durationUs = Long.parseLong(ms.trim()) * 1000L;
            } catch (NumberFormatException ignored) {
            }
            Bitmap frame = null;
            for (long at : new long[] {0, 1_000_000, 3_000_000, durationUs / 10, durationUs / 4, durationUs / 2}) {
                if (at > 0 && durationUs > 0 && at >= durationUs) continue;
                if (frame != null && at == 0) continue;
                Bitmap f = frameAt(r, at, maxWidth);
                if (f == null) continue;
                if (frame == null) {
                    frame = f; // kept if nothing later is any brighter
                } else if (!dark(f)) {
                    frame.recycle();
                    frame = f;
                } else {
                    f.recycle();
                }
                if (!dark(frame)) break;
            }
            if (frame == null || dark(frame)) {
                // The thumbnail maker gave nothing, or black (a Fire TV's does for 10-bit HEVC, as phones
                // record): decode a frame ourselves, in software
                Bitmap s = softwareFrame(video, maxWidth, durationUs);
                if (s != null && (frame == null || !dark(s))) {
                    if (frame != null) frame.recycle();
                    frame = s;
                } else if (s != null) {
                    s.recycle();
                }
            }
            if (frame == null) return false;
            if (frame.getWidth() > maxWidth) {
                Bitmap scaled = Bitmap.createScaledBitmap(frame, maxWidth,
                        Math.max(1, Math.round(frame.getHeight() * (float) maxWidth / frame.getWidth())), true);
                if (scaled != frame) frame.recycle();
                frame = scaled;
            }
            Bitmap f = frame;
            try {
                Store.write(out, os -> f.compress(Bitmap.CompressFormat.JPEG, 90, os));
            } finally {
                f.recycle();
            }
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return false;
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
            }
        }
    }

    /** How long decoding a frame ourselves may take, in all decoders (4K in software: about a second a frame). */
    private static final long SOFT_TIMEOUT_MS = 8000;

    /**
     * A frame decoded into memory and converted to a picture here, by the software decoder or else the
     * TV's own, never drawn: it works where the thumbnail maker and screen copies give black (a Fire TV
     * on Android 11 can't decode 10-bit HEVC in software; its own decoder can).
     * The sync frames at the start, 3 s in and halfway are tried, until one isn't dark. Null if none.
     */
    static Bitmap softwareFrame(File video, int maxWidth, long durationUs) {
        long deadline = System.nanoTime() / 1_000_000 + SOFT_TIMEOUT_MS;
        for (String name : decoders(video)) {
            Bitmap b = decodeWith(name, video, maxWidth, durationUs, deadline);
            if (b != null) return b;
            if (System.nanoTime() / 1_000_000 >= deadline) break;
        }
        return null;
    }

    /** The video track's decoders: software first, then the TV's own (not the secure ones). */
    private static java.util.List<String> decoders(File video) {
        java.util.List<String> soft = new java.util.ArrayList<>(), hard = new java.util.ArrayList<>();
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(video.getPath());
            MediaFormat format = videoTrack(ex);
            String mime = format == null ? null : format.getString(MediaFormat.KEY_MIME);
            if (mime == null) return soft;
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                String n = info.getName();
                if (info.isEncoder() || n.endsWith(".secure")) continue;
                boolean takes = false;
                for (String t : info.getSupportedTypes()) takes |= t.equalsIgnoreCase(mime);
                if (!takes) continue;
                boolean isSoft = Build.VERSION.SDK_INT >= 29 ? info.isSoftwareOnly()
                        : n.startsWith("OMX.google.") || n.startsWith("c2.android.");
                (isSoft ? soft : hard).add(n);
            }
        } catch (IOException | RuntimeException e) {
            // none
        } finally {
            ex.release();
        }
        soft.addAll(hard);
        return soft;
    }

    /** Selects the first video track; its format, or null. */
    private static MediaFormat videoTrack(MediaExtractor ex) {
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat f = ex.getTrackFormat(i);
            String mime = f.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) {
                ex.selectTrack(i);
                return f;
            }
        }
        return null;
    }

    /** A frame from the decoder named, into memory (no surface): see softwareFrame. */
    private static Bitmap decodeWith(String name, File video, int maxWidth, long durationUs, long deadline) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        Bitmap best = null;
        try {
            ex.setDataSource(video.getPath());
            MediaFormat format = videoTrack(ex);
            if (format == null) return null;
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            codec = MediaCodec.createByCodecName(name);
            codec.configure(format, null, null, 0);
            codec.start();
            for (long at : new long[] {0, 3_000_000, durationUs / 2}) {
                if (at > 0 && durationUs > 0 && at >= durationUs) continue;
                ex.seekTo(at, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                if (at > 0) codec.flush();
                Bitmap f = decodeOne(ex, codec, maxWidth, deadline);
                if (f == null) break; // out of time, or the decoder can't
                if (best == null || !dark(f)) {
                    if (best != null) best.recycle();
                    best = f;
                } else {
                    f.recycle();
                }
                if (!dark(best)) break;
            }
            return best;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return best;
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (RuntimeException ignored) {
                }
                codec.release();
            }
            ex.release();
        }
    }

    /** The first frame out of the decoder from where the extractor is, as a picture; null past the deadline. */
    private static Bitmap decodeOne(MediaExtractor ex, MediaCodec codec, int maxWidth, long deadlineMs) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inputDone = false;
        while (System.nanoTime() / 1_000_000 < deadlineMs) {
            if (!inputDone) {
                int in = codec.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    ByteBuffer buf = codec.getInputBuffer(in);
                    int size = buf == null ? -1 : ex.readSampleData(buf, 0);
                    if (size < 0) {
                        codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        codec.queueInputBuffer(in, 0, size, ex.getSampleTime(), 0);
                        ex.advance();
                    }
                }
            }
            int out = codec.dequeueOutputBuffer(info, 10_000);
            if (out >= 0) {
                Bitmap b = null;
                if (info.size > 0) {
                    android.media.Image img = codec.getOutputImage(out);
                    if (img != null) {
                        try {
                            b = toBitmap(img, maxWidth);
                        } finally {
                            img.close();
                        }
                    }
                }
                codec.releaseOutputBuffer(out, false);
                if (b != null || (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return b;
            }
        }
        return null;
    }

    /** A YUV 4:2:0 image (8 bits a sample) to a picture no wider than maxWidth, sampled (no filtering needed: it gets blurred). */
    private static Bitmap toBitmap(android.media.Image img, int maxWidth) {
        // 8 bits a sample, or P010 (10 bits in the top of 16, little-endian: the high byte is read)
        int hi = img.getFormat() == P010 ? 1 : 0;
        if (hi == 0 && img.getFormat() != android.graphics.ImageFormat.YUV_420_888) return null;
        Rect crop = img.getCropRect();
        int cw = crop.width(), ch = crop.height();
        int step = Math.max(1, (cw + maxWidth - 1) / maxWidth);
        int w = Math.max(1, cw / step), h = Math.max(1, ch / step);
        android.media.Image.Plane[] p = img.getPlanes();
        ByteBuffer yb = p[0].getBuffer(), ub = p[1].getBuffer(), vb = p[2].getBuffer();
        int yr = p[0].getRowStride(), yp = p[0].getPixelStride();
        int ur = p[1].getRowStride(), up = p[1].getPixelStride(), vr = p[2].getRowStride(), vp = p[2].getPixelStride();
        int[] px = new int[w * h];
        for (int j = 0; j < h; j++) {
            int sy = crop.top + j * step;
            for (int i = 0; i < w; i++) {
                int sx = crop.left + i * step;
                int y = (yb.get(sy * yr + sx * yp + hi) & 0xFF) - 16;
                int u = (ub.get((sy / 2) * ur + (sx / 2) * up + hi) & 0xFF) - 128;
                int v = (vb.get((sy / 2) * vr + (sx / 2) * vp + hi) & 0xFF) - 128;
                // BT.709 (HD and 4K video), studio range
                float yy = 1.164f * Math.max(0, y);
                int r = clamp8(yy + 1.793f * v), g = clamp8(yy - 0.213f * u - 0.533f * v), b = clamp8(yy + 2.112f * u);
                px[j * w + i] = 0xFF000000 | r << 16 | g << 8 | b;
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    /** ImageFormat.YCBCR_P010 (named from Android 13). */
    private static final int P010 = 0x36;

    private static int clamp8(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int) v;
    }

    /** The frame at timeUs (the sync frame nearest it), no wider than maxWidth where the decoder can scale. */
    private static Bitmap frameAt(MediaMetadataRetriever r, long timeUs, int maxWidth) {
        Bitmap frame = null;
        if (Build.VERSION.SDK_INT >= 27) {
            // Decoded straight at the size we keep: a 4K frame at full size is 33 MB, which on a
            // busy TV was enough for the low-memory killer to take the phone page's process
            int vw = parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int vh = parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if ("90".equals(rot) || "270".equals(rot)) { int t = vw; vw = vh; vh = t; }
            if (vw > maxWidth && vh > 0) {
                frame = r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        maxWidth, Math.max(1, Math.round(vh * (float) maxWidth / vw)));
            }
        }
        return frame != null ? frame : r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
    }

    /** Nearly black all over (a fade from black): sampled on a coarse grid. */
    static boolean dark(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), sum = 0, n = 0;
        for (int y = h / 16; y < h; y += Math.max(1, h / 8)) {
            for (int x = w / 32; x < w; x += Math.max(1, w / 16)) {
                int c = b.getPixel(x, y);
                sum += Math.max((c >> 16) & 0xFF, Math.max((c >> 8) & 0xFF, c & 0xFF));
                n++;
            }
        }
        return n == 0 || sum / n < DARK;
    }

    /** Below this average brightness (of 255) a frame counts as black. */
    private static final int DARK = 12;

    private static int parse(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private VideoCheck() {}
}
