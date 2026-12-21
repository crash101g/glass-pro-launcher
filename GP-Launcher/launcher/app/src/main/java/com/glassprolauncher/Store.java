package com.glassprolauncher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Crash-safe file writes shared by the home screen and the phone page's server (two processes):
 * everything is written to a temporary file next to the target, flushed to disk, then renamed over
 * it. A power cut or a killed process leaves either the old file or the new one, never half of one.
 */
final class Store {

    /** Writes bytes to file atomically. */
    static void write(File file, byte[] data) throws IOException {
        write(file, out -> out.write(data));
    }

    static void writeText(File file, String text) throws IOException {
        write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    interface Writer {
        void writeTo(OutputStream out) throws IOException;
    }

    private static final java.util.concurrent.atomic.AtomicLong TMP_SEQ = new java.util.concurrent.atomic.AtomicLong();

    /** Streams into a temporary file, then renames it over file. The temporary file is removed on failure. */
    static void write(File file, Writer writer) throws IOException {
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("can't make " + dir);
        File tmp = new File(file.getPath() + "." + System.nanoTime() + "-" + TMP_SEQ.incrementAndGet() + ".tmp");
        boolean ok = false;
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            writer.writeTo(out);
            out.flush();
            out.getFD().sync();
            ok = true;
        } finally {
            if (!ok) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
        }
        // Android (Linux) renames over the old file in one step. Only a filesystem that refuses to
        // rename onto an existing file (Windows, where the tests run) takes the two-step way.
        if (!tmp.renameTo(file) && !(file.delete() && tmp.renameTo(file))) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("can't save " + file.getName());
        }
    }

    /** The file's bytes, or null if it's missing, unreadable or bigger than max. */
    static byte[] read(File file, long max) {
        if (!file.isFile() || file.length() > max) return null;
        try (InputStream in = new FileInputStream(file)) {
            return readAll(in, max);
        } catch (IOException e) {
            return null;
        }
    }

    /** Reads a stream to the end; IOException if it's longer than max. */
    static byte[] readAll(InputStream in, long max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw new IOException("too big");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    static Properties readProperties(File file) {
        Properties p = new Properties();
        if (!file.isFile() || file.length() > 64 * 1024) return p;
        try (InputStream in = new FileInputStream(file)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            p.clear(); // a damaged file reads as "nothing set": every value falls back to its default
        }
        return p;
    }

    static void writeProperties(File file, Properties p) throws IOException {
        write(file, out -> p.store(out, null));
    }

    /** Deletes a file or a whole folder; quietly does nothing if it isn't there. */
    static void delete(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File c : children) delete(c);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private Store() {}
}
