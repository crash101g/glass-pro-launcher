// Based on Stickman's BridgeService and BridgeWorker by Mohamed Nofal (https://github.com/MohamedNofal/stickman,
// v1.10.3), MIT licence: see LICENSE-stickman.txt in this folder. Cut down for Glass: one job at a time, no queue,
// no boot jobs or daemons; the VPN comes up for a job and goes down when it ends.
package com.glassprolauncher.adb;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs shell commands (as the shell user, like a computer's adb) on this TV itself. Fire OS's adbd
 * refuses connections that come from the TV, so the commands go through a VPN that routes only a
 * made-up address (10.99.0.2): to adbd they look like they come from another machine. Normal
 * traffic never enters the VPN, and it closes as soon as the job is done.
 * <p>
 * Needs VpnService.prepare() accepted first (the TV's VPN request), and the first time, "Allow USB
 * debugging?" accepted on the TV.
 */
public class AdbVpnService extends VpnService {

    public interface Callback {
        /** On the main thread. outputs: one per command (as many as ran); error: null when all ran. */
        void done(List<String> outputs, String error);
    }

    private static final String TAG = "GlassAdb";
    private static final String CHANNEL = "adb";
    /** How long to wait for "Allow USB debugging?" to be accepted on the TV. */
    private static final long AUTH_WAIT_MS = 90_000;
    private static final long COMMAND_TIMEOUT_MS = 30_000;

    private static final Object lock = new Object();
    private static List<String> jobCommands;
    private static Callback jobCallback;
    private static boolean busy;

    static volatile boolean revoked;
    static volatile MiniTcp activeTcp;

    /** Starts a job. False when one is still running (or the VPN request hasn't been accepted). */
    public static boolean run(Context context, List<String> commands, Callback callback) {
        if (VpnService.prepare(context) != null) return false;
        synchronized (lock) {
            if (busy) return false;
            busy = true;
            jobCommands = new ArrayList<>(commands);
            jobCallback = callback;
        }
        try {
            context.startService(new Intent(context, AdbVpnService.class));
            return true;
        } catch (RuntimeException e) {
            synchronized (lock) {
                busy = false;
                jobCommands = null;
                jobCallback = null;
            }
            Log.w(TAG, "couldn't start AdbVpnService", e);
            return false;
        }
    }

    @Override
    public void onRevoke() { // another VPN app took over: fail now rather than after a timeout
        revoked = true;
        MiniTcp t = activeTcp;
        if (t != null) t.abort();
        super.onRevoke();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) { // channels only exist from Android 8; Android 7.1 TVs use the plain builder
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "ADB", NotificationManager.IMPORTANCE_MIN));
            nb = new Notification.Builder(this, CHANNEL);
        } else {
            nb = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        }
        startForeground(1, nb
                .setContentTitle("Glass-Pro-Launcher").setContentText("ADB")
                .setSmallIcon(android.R.drawable.ic_menu_manage).build());
        List<String> commands;
        Callback callback;
        synchronized (lock) {
            commands = jobCommands;
            callback = jobCallback;
            jobCommands = null;
            jobCallback = null;
        }
        if (commands == null) { // restarted without a job
            finish();
            return START_NOT_STICKY;
        }
        new Thread(() -> work(commands, callback), "glass-adb").start();
        return START_NOT_STICKY;
    }

    private void work(List<String> commands, Callback callback) {
        List<String> outputs = new ArrayList<>();
        String error = null;
        ParcelFileDescriptor tun = null;
        TunReader reader = null;
        Thread readerThread = null;
        MiniTcp tcp = null;
        try {
            // Narrow first (only Glass and the shell user in the VPN). Where adbd isn't the shell user its replies
            // never come back that way: then once more with every app in it (still only the fake address routed).
            boolean wide = wideVpn();
            boolean first = true;
            for (;;) {
                if (!first && revoked) throw new IOException("another VPN took over");
                tun = establishTun(wide, first);
                first = false;
                if (tun == null) throw new IOException(revoked ? "another VPN took over" : "VPN not allowed");
                tcp = new MiniTcp(new FileInputStream(tun.getFileDescriptor()), new FileOutputStream(tun.getFileDescriptor()), 5555);
                activeTcp = tcp;
                if (revoked) tcp.abort();
                reader = new TunReader(tcp, tun.getFileDescriptor());
                readerThread = new Thread(reader, "glass-tun");
                readerThread.setDaemon(true);
                readerThread.start();
                try {
                    tcp.connect();
                    if (wide) setWideVpn();
                    break;
                } catch (IOException e) {
                    if (wide || revoked || !String.valueOf(e.getMessage()).startsWith("no SYN-ACK")) throw e;
                    reader.stop = true;
                    try { readerThread.join(1000); } catch (InterruptedException ignored) {}
                    try { tun.close(); } catch (Exception ignored) {}
                    tun = null; tcp = null; reader = null; readerThread = null;
                    activeTcp = null;
                    wide = true;
                }
            }
            AdbClient adb = new AdbClient(tcp);
            adb.connect(AdbKey.loadOrCreate(getFilesDir()), AUTH_WAIT_MS);
            for (String cmd : commands) outputs.add(adb.exec(cmd, COMMAND_TIMEOUT_MS).trim());
        } catch (Throwable e) {
            error = revoked ? "another VPN took over" : String.valueOf(e.getMessage());
            Log.w(TAG, "adb job failed", e);
        } finally {
            activeTcp = null;
            if (tcp != null) tcp.close();
            if (reader != null) reader.stop = true;
            // the reader polls with a timeout: let it leave read() first, or the tun interface outlives the close
            if (readerThread != null) try { readerThread.join(1000); } catch (InterruptedException ignored) {}
            try { if (tun != null) tun.close(); } catch (Exception ignored) {}
        }
        String err = error;
        synchronized (lock) { busy = false; }
        finish();
        if (callback != null) new Handler(Looper.getMainLooper()).post(() -> callback.done(outputs, err));
    }

    private ParcelFileDescriptor establishTun(boolean wide, boolean prepare) throws Exception {
        if (prepare) {
            revoked = false;
            if (VpnService.prepare(this) != null) throw new IOException("VPN not allowed");
        }
        Builder b = new Builder();
        b.setSession("Glass-Pro-Launcher ADB");
        b.addAddress("10.99.0.1", 32);
        b.addRoute("10.99.0.2", 32);
        b.setMtu(1500);
        b.setBlocking(true);
        if (!wide) {
            b.addAllowedApplication(getPackageName());
            b.addAllowedApplication("com.android.shell");
        } else {
            // every app is "in" this VPN for a few seconds: keep it harmless for them
            b.allowFamily(android.system.OsConstants.AF_INET6);
            b.allowBypass();
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
        }
        return b.establish();
    }

    private boolean wideVpn() {
        return getSharedPreferences("adb", MODE_PRIVATE).getBoolean("wide", false);
    }

    private void setWideVpn() {
        getSharedPreferences("adb", MODE_PRIVATE).edit().putBoolean("wide", true).apply();
    }

    private void finish() {
        stopForeground(true);
        stopSelf();
    }
}
