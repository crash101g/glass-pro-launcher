package com.glassprolauncher;

import android.app.ActivityManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Push APK (phone page › More): an app picked on the phone is installed on the TV, and nothing of
 * it is ever left behind. The upload never becomes a file: it streams straight into a
 * PackageInstaller session, and the TV shows Android's own "Do you want to install…?" screen.
 * Installed: Android drops the session itself. Refused, failed, cut off, or the phone page gone
 * (closed, or silent for PHONE_GONE_MS): Glass abandons the session and Android deletes what was
 * staged. Sessions left over by a killed process or a power cut are swept the next time Glass
 * starts or the phone page opens (sweep).
 *
 * Runs in the phone page's process (:web), one install at a time. A .apks / .xapk bundle (split
 * APKs) goes into one session the same way, every .apk inside it as one split.
 */
final class ApkPush {

    private static final String TAG = "ApkPush";
    /** How long the TV waits without hearing from the phone page before it gives the install up. */
    static final long PHONE_GONE_MS = 120_000;
    private static final int MAX_SPLITS = 100;

    /** What the phone sees: upload → waiting → confirm → installed / failed. */
    static final class Status {
        final String state, reason, label, version;

        Status(String state, String reason, String label, String version) {
            this.state = state;
            this.reason = reason;
            this.label = label;
            this.version = version;
        }
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    // the one install in progress (guarded by ApkPush.class)
    private static int sessionId = -1;
    private static String token;
    private static long lastSeen;
    private static Status status;

    /** Thrown for an upload the phone page should explain: code is "busy", "apk", "space" or "failed". */
    static final class Refused extends Exception {
        final String code;

        Refused(String code) {
            super(code);
            this.code = code;
        }
    }

    /**
     * Streams one upload into a new install session and commits it; the TV then asks to install.
     * Returns the token the phone asks about. Blocking (it reads the whole upload).
     */
    static String push(Context context, InputStream body, long length, boolean bundle) throws Refused {
        if (!Hardening.PHONE_APK_PUSH) throw new Refused("apk"); // hardened fork: defense in depth (WebApi refuses first)
        String mine;
        synchronized (ApkPush.class) {
            if (busy()) throw new Refused("busy");
            mine = Long.toHexString(new SecureRandom().nextLong());
            token = mine;
            sessionId = -1;
            lastSeen = System.currentTimeMillis();
            status = new Status("upload", null, null, null);
        }
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        int id;
        try {
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            if (!bundle) params.setSize(length);
            id = installer.createSession(params);
        } catch (IOException | RuntimeException e) {
            finish(mine, "failed", "failed", null, null);
            throw new Refused("failed");
        }
        synchronized (ApkPush.class) {
            sessionId = id;
        }
        watch();
        try (PackageInstaller.Session session = installer.openSession(id)) {
            int written = bundle ? writeBundle(session, body, mine) : writeApk(session, body, length, mine);
            if (written == 0) throw new Refused("apk");
            synchronized (ApkPush.class) {
                if (!mine.equals(token) || sessionId != id) throw new Refused("failed"); // given up meanwhile
                status = new Status("waiting", null, null, null);
            }
            Intent result = new Intent(context, Result.class).putExtra("token", mine);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(context, id, result, flags).getIntentSender());
            return mine;
        } catch (Refused e) {
            abandon(installer, id);
            finish(mine, "failed", e.code, null, null);
            throw e;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "push failed: " + e);
            abandon(installer, id);
            String code = isNoSpace(e) ? "space" : "failed";
            finish(mine, "failed", code, null, null);
            throw new Refused(code);
        }
    }

    /** One .apk: checked to be a zip file (an APK is one) before a byte is kept. */
    private static int writeApk(PackageInstaller.Session session, InputStream body, long length, String mine)
            throws IOException, Refused {
        byte[] head = new byte[4];
        int got = 0;
        while (got < 4) {
            int n = body.read(head, got, 4 - got);
            if (n < 0) throw new Refused("apk");
            got += n;
        }
        if (!isZip(head)) throw new Refused("apk");
        try (OutputStream out = session.openWrite("base.apk", 0, length)) {
            out.write(head);
            copy(body, out, mine);
            session.fsync(out);
        }
        return 1;
    }

    /** A .apks / .xapk: every .apk in it becomes a split of the same install; the rest (OBB, icons) is skipped. */
    private static int writeBundle(PackageInstaller.Session session, InputStream body, String mine)
            throws IOException, Refused {
        int count = 0;
        Set<String> names = new HashSet<>();
        ZipInputStream zip = new ZipInputStream(body);
        for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
            if (entry.isDirectory() || !entry.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
            if (++count > MAX_SPLITS) throw new Refused("apk");
            String name = splitName(entry.getName(), names);
            try (OutputStream out = session.openWrite(name, 0, entry.getSize())) {
                copy(zip, out, mine);
                session.fsync(out);
            }
        }
        return count;
    }

    /** A split's name inside the session: the file name without folders, made safe and unique. */
    static String splitName(String path, Set<String> taken) {
        String base = path.substring(path.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        if (base.length() > 80) base = base.substring(base.length() - 80);
        String name = base;
        for (int i = 2; !taken.add(name); i++) name = i + "_" + base;
        return name;
    }

    static boolean isZip(byte[] head) {
        return head.length >= 4 && head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
    }

    private static void copy(InputStream in, OutputStream out, String mine) throws IOException {
        byte[] buf = new byte[64 * 1024];
        long lastTouch = 0;
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
            long now = System.currentTimeMillis();
            if (now - lastTouch > 1000) { // an upload in progress is the phone still being there
                lastTouch = now;
                synchronized (ApkPush.class) {
                    if (!mine.equals(token)) throw new IOException("given up");
                    lastSeen = now;
                }
            }
        }
    }

    private static boolean isNoSpace(Throwable e) {
        for (; e != null; e = e.getCause()) {
            String m = e.getMessage();
            if (m != null && (m.contains("ENOSPC") || m.toLowerCase(Locale.ROOT).contains("no space"))) return true;
        }
        return false;
    }

    /** The phone asking how it went (every second); also how the TV knows the page is still there. */
    static Status status(String asked) {
        synchronized (ApkPush.class) {
            if (asked == null || !asked.equals(token) || status == null) return new Status("gone", null, null, null);
            lastSeen = System.currentTimeMillis();
            return status;
        }
    }

    /** The phone page closed or the phone said cancel: give the install up now. */
    static void cancel(Context context, String asked) {
        int id;
        synchronized (ApkPush.class) {
            if (asked == null || !asked.equals(token) || !busy()) return;
            id = sessionId;
            token = null; // an upload still running stops at its next chunk
            sessionId = -1;
            status = null;
        }
        if (id >= 0) abandon(context.getPackageManager().getPackageInstaller(), id);
    }

    /** The page's server is stopping: whatever was in progress is given up. */
    static void cancelAll(Context context) {
        String t;
        synchronized (ApkPush.class) {
            t = token;
        }
        cancel(context, t);
    }

    private static boolean busy() {
        return status != null && ("upload".equals(status.state) || "waiting".equals(status.state) || "confirm".equals(status.state));
    }

    private static void finish(String mine, String state, String reason, String label, String version) {
        synchronized (ApkPush.class) {
            if (!mine.equals(token)) return;
            sessionId = -1;
            status = new Status(state, reason, label, version);
        }
    }

    // ---------------------------------------------------------------- the phone going away

    private static final Runnable watchdog = new Runnable() {
        @Override public void run() {
            Context app = appContext;
            boolean again;
            synchronized (ApkPush.class) {
                again = busy();
            }
            if (!again || app == null) return;
            long quiet;
            String t;
            synchronized (ApkPush.class) {
                quiet = System.currentTimeMillis() - lastSeen;
                t = token;
            }
            if (quiet > PHONE_GONE_MS) {
                Log.i(TAG, "phone page gone: giving the install up");
                cancel(app, t);
                return;
            }
            main.postDelayed(this, 5000);
        }
    };
    private static volatile Context appContext;

    private static void watch() {
        main.removeCallbacks(watchdog);
        main.postDelayed(watchdog, 5000);
    }

    /** Set once by the phone page's server so the watchdog can abandon sessions. */
    static void init(Context context) {
        appContext = context.getApplicationContext();
    }

    // ---------------------------------------------------------------- leftovers

    private static void abandon(PackageInstaller installer, int id) {
        try {
            installer.abandonSession(id);
        } catch (RuntimeException ignored) { // already gone, or past the point Android lets go of it
        }
    }

    /**
     * Abandons Push APK sessions a killed process or a power cut left staged, except the push in
     * progress. Only a push leaves the app's name unset (Glass's own updates and GitHub apps' set
     * it), and only until it is committed, after which Android finishes or drops it. Blocking but quick.
     */
    static void sweep(Context context) {
        int keep;
        synchronized (ApkPush.class) {
            keep = busy() ? sessionId : -1;
        }
        try {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            for (PackageInstaller.SessionInfo info : installer.getMySessions()) {
                if (info.getSessionId() == keep || info.getAppPackageName() != null) continue;
                abandon(installer, info.getSessionId());
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "sweep failed: " + e);
        }
    }

    /** From the home screen at start: sweeps only when the phone page isn't running (it may have an install open). */
    static void sweepIfIdle(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null && am.getRunningAppProcesses() != null) {
                for (ActivityManager.RunningAppProcessInfo p : am.getRunningAppProcesses()) {
                    if ((context.getPackageName() + ":web").equals(p.processName)) return;
                }
            }
        } catch (RuntimeException ignored) {
        }
        new Thread(() -> sweep(context), "glass-apk-sweep").start();
    }

    // ---------------------------------------------------------------- Android's answer

    /** Shows the TV's install screen, or records how it went for the phone. */
    public static final class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String mine = intent.getStringExtra("token");
            int st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                synchronized (ApkPush.class) {
                    if (mine == null || !mine.equals(token)) return; // given up meanwhile: no screen on the TV
                    status = new Status("confirm", null, null, null);
                }
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    try {
                        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (RuntimeException e) {
                        Log.w(TAG, "no install screen: " + e);
                        finish(mine, "failed", "blocked", null, null);
                    }
                }
                return;
            }
            if (mine == null) return;
            if (st == PackageInstaller.STATUS_SUCCESS) {
                String pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
                PendingResult pending = goAsync();
                new Thread(() -> {
                    String label = pkg, version = null;
                    // Android may take a moment to let its installer of record see a just-installed app
                    for (int i = 0; i < 6 && pkg != null; i++) {
                        try {
                            PackageManager pm = context.getPackageManager();
                            PackageInfo info = pm.getPackageInfo(pkg, 0);
                            ApplicationInfo ai = info.applicationInfo;
                            if (ai != null) label = String.valueOf(ai.loadLabel(pm));
                            version = info.versionName;
                            break;
                        } catch (Exception e) {
                            try {
                                Thread.sleep(300);
                            } catch (InterruptedException stop) {
                                break;
                            }
                        }
                    }
                    finish(mine, "installed", null, label, version);
                    pending.finish();
                }, "glass-apk-installed").start();
                return;
            }
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Log.w(TAG, "install failed: " + st + " " + message);
            finish(mine, "failed", reason(st, message), null, null);
        }
    }

    /**
     * Why Android refused, in the words the phone page knows. The message tells apart what the
     * status lumps together: an older version is reported as an invalid file, another signature as a conflict.
     */
    static String reason(int st, String message) {
        String m = message == null ? "" : message;
        if (m.contains("VERSION_DOWNGRADE")) return "older";
        if (m.contains("UPDATE_INCOMPATIBLE") || m.contains("SIGNATURE")) return "conflict";
        switch (st) {
            case PackageInstaller.STATUS_FAILURE_ABORTED: return "cancelled";
            case PackageInstaller.STATUS_FAILURE_CONFLICT: return "conflict";
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: return "incompatible";
            case PackageInstaller.STATUS_FAILURE_STORAGE: return "space";
            case PackageInstaller.STATUS_FAILURE_INVALID: return "invalid";
            case PackageInstaller.STATUS_FAILURE_BLOCKED: return "blocked";
            default: return "failed";
        }
    }

    private ApkPush() {}
}
