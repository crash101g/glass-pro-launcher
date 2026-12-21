package com.glassprolauncher.adb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * Android 13+ only (never runs on Fire OS): after an in-place update (MY_PACKAGE_REPLACED),
 * silently re-allows ACCESS_RESTRICTED_SETTINGS, re-enables HomeButtonService, and brings
 * HomeActivity back using the already-paired Wireless Debugging TLS key.
 */
public final class AdbTlsRepairReceiver extends BroadcastReceiver {
    private static final String TAG = "AdbTls";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!com.glassprolauncher.Hardening.IN_APP_ADB) return; // hardened fork (also removed from the manifest)
        if (Build.VERSION.SDK_INT < 33) return;
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        Context app = context.getApplicationContext();
        File tlsDir = new File(app.getFilesDir(), "adb_tls");
        if (!new File(tlsDir, "adb_key.pk8").exists() || !new File(tlsDir, "adb_cert.pem").exists()) return;
        if (app.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
                != PackageManager.PERMISSION_GRANTED) return;
        String pkg = app.getPackageName();
        String svc = pkg + "/" + pkg + ".HomeButtonService";
        String shortSvc = pkg + "/.HomeButtonService";
        String enabled = Settings.Secure.getString(app.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean a11yOn = Settings.Secure.getInt(app.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1;
        if (a11yOn && isListed(enabled, svc, shortSvc)) return;

        PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                int port = AdbMdns.findLocalPort(app, AdbMdns.CONNECT, 4000);
                if (port <= 0) {
                    Log.i(TAG, "post-update repair: connect port not found");
                    return;
                }
                AdbTlsIdentity id = AdbTlsIdentity.loadOrCreate(app);
                String[] hosts = new String[]{"127.0.0.1", "::1", localWifiIp()};
                AdbTlsClient client = null;
                for (String h : hosts) {
                    if (h == null || h.isEmpty()) continue;
                    try {
                        AdbTlsClient c = new AdbTlsClient();
                        c.tls = true;
                        c.setClientCert(id.privateKey, id.certPem);
                        if (c.connect(h, port, id.privateKey)) { client = c; break; }
                        c.close();
                    } catch (Throwable ignored) {}
                }
                if (client == null) return;
                try {
                    String script = "appops set " + pkg + " ACCESS_RESTRICTED_SETTINGS allow"
                            + " && e=$(settings get secure enabled_accessibility_services)"
                            + " && case \"$e\" in *" + svc + "*) ;;"
                            + " ''|null) settings put secure enabled_accessibility_services " + svc + " ;;"
                            + " *) settings put secure enabled_accessibility_services \"$e:" + svc + "\" ;; esac"
                            + " && settings put secure accessibility_enabled 1"
                            + " && am start -n " + pkg + "/.HomeActivity >/dev/null 2>&1"
                            + " && echo REPAIR_OK";
                    String out = client.shell(script);
                    Log.i(TAG, "post-update repair ok=" + (out != null && out.contains("REPAIR_OK")));
                } finally {
                    client.close();
                }
            } catch (Throwable t) {
                Log.w(TAG, "post-update repair error: " + t.getMessage());
            } finally {
                pr.finish();
            }
        }, "adb-tls-post-update").start();
    }

    private static boolean isListed(String list, String full, String shortForm) {
        if (list == null) return false;
        for (String entry : list.split(":")) {
            if (entry.equals(full) || entry.equals(shortForm)) return true;
        }
        return false;
    }

    private static String localWifiIp() {
        String best = null;
        int bestScore = -1;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                String name = nif.getName().toLowerCase(java.util.Locale.ROOT);
                int score = name.startsWith("wlan") || name.startsWith("eth") ? 3
                        : name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("rmnet") ? 0 : 1;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (score > bestScore) {
                        best = a.getHostAddress();
                        bestScore = score;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return best;
    }
}