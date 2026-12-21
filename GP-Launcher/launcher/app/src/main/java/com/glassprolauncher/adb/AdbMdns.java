package com.glassprolauncher.adb;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Finds this TV's own Android 11+ Wireless Debugging pairing or connect port via mDNS. */
public final class AdbMdns {
    public static final String PAIRING = "_adb-tls-pairing._tcp.";
    public static final String CONNECT = "_adb-tls-connect._tcp.";

    private AdbMdns() {}

    /** Returns the discovered local port, or -1 on timeout. Must be called off the main thread. */
    public static int findLocalPort(Context context, String serviceType, long timeoutMs) {
        NsdManager nsd = (NsdManager) context.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        if (nsd == null) return -1;
        Set<String> localIps = localAddresses();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger found = new AtomicInteger(-1);

        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String regType) {}
            @Override public void onDiscoveryStopped(String serviceType) {}
            @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) { latch.countDown(); }
            @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onServiceLost(NsdServiceInfo info) {}

            @Override
            public void onServiceFound(NsdServiceInfo info) {
                if (found.get() > 0) return;
                try {
                    nsd.resolveService(info, new NsdManager.ResolveListener() {
                        @Override public void onResolveFailed(NsdServiceInfo s, int errorCode) {}
                        @Override
                        public void onServiceResolved(NsdServiceInfo s) {
                            InetAddress host = s.getHost();
                            if (host == null) return;
                            String ip = host.getHostAddress();
                            if (host.isLoopbackAddress() || (ip != null && localIps.contains(ip))) {
                                if (found.compareAndSet(-1, s.getPort())) {
                                    latch.countDown();
                                }
                            }
                        }
                    });
                } catch (Throwable ignored) {}
            }
        };

        try {
            nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener);
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
        } finally {
            try { nsd.stopServiceDiscovery(listener); } catch (Throwable ignored) {}
        }
        return found.get();
    }

    private static Set<String> localAddresses() {
        Set<String> out = new HashSet<>();
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                Enumeration<InetAddress> addrs = ifaces.nextElement().getInetAddresses();
                while (addrs.hasMoreElements()) {
                    String ip = addrs.nextElement().getHostAddress();
                    if (ip != null) out.add(ip);
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }
}