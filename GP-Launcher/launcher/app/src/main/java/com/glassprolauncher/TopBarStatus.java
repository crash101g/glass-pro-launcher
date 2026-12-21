package com.glassprolauncher;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Manages the top-bar Wi-Fi / Ethernet and Bluetooth pills for HomeActivity:
 * listens to network and Bluetooth state changes, updates pill icons/descriptions,
 * builds status peeks, and opens Bluetooth settings.
 */
final class TopBarStatus {

    interface Host {
        boolean isWifiPeekOpen();
        boolean isBluetoothPeekOpen();
        boolean isBluetoothPillFocusedWithoutMenu();
        void openPeekMenu(View anchor, List<MenuItem> items);
        void hidePeek();
        void openSystemSettings();
    }

    private final Activity activity;
    private final Handler main;
    private final WifiManager wifiManager;
    private final ConnectivityManager connectivity;
    private final View wifiPill;
    private final ImageView wifiIcon;
    private final View bluetoothPill;
    private final ImageView bluetoothIcon;
    private final Host host;

    /** The network pill's icon now: ic_wifi, ic_ethernet or ic_wifi_off (0 before the first update). */
    private int wifiIconRes;

    /** A2DP (speakers, headphones) and Headset proxies for publicConnected; bound the first time they're needed. */
    private BluetoothProfile a2dpProxy, headsetProxy;
    private boolean profilesRequested;

    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { main.post(TopBarStatus.this::updateWifi); }
        @Override public void onLost(Network n) { main.post(TopBarStatus.this::updateWifi); }
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) { main.post(TopBarStatus.this::updateWifi); }
    };

    private final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile == BluetoothProfile.A2DP) a2dpProxy = proxy; else headsetProxy = proxy;
            if (host.isBluetoothPillFocusedWithoutMenu()) showBluetoothPeek(); // now it can tell
        }
        @Override public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.A2DP) a2dpProxy = null; else headsetProxy = null;
        }
    };

    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            updateBluetooth();
            if (host.isBluetoothPeekOpen()) main.postDelayed(TopBarStatus.this::showBluetoothPeek, 500); // isConnected settles a moment later
        }
    };

    TopBarStatus(Activity activity, Handler main, View wifiPill, ImageView wifiIcon,
            View bluetoothPill, ImageView bluetoothIcon, Host host) {
        this.activity = activity;
        this.main = main;
        this.wifiManager = activity.getApplicationContext().getSystemService(WifiManager.class);
        this.connectivity = activity.getSystemService(ConnectivityManager.class);
        this.wifiPill = wifiPill;
        this.wifiIcon = wifiIcon;
        this.bluetoothPill = bluetoothPill;
        this.bluetoothIcon = bluetoothIcon;
        this.host = host;
    }

    void start() {
        connectivity.registerDefaultNetworkCallback(networkCallback);
        updateWifi();
        IntentFilter bt = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        bt.addAction(BluetoothDevice.ACTION_ACL_CONNECTED); // the Bluetooth peek's dots follow devices coming and going
        bt.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        activity.registerReceiver(bluetoothReceiver, bt);
        updateBluetooth();
    }

    void stop() {
        connectivity.unregisterNetworkCallback(networkCallback);
        activity.unregisterReceiver(bluetoothReceiver);
        closeProfileProxies();
    }

    void updateWifi() {
        Network network = connectivity.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        String text;
        int icon = R.drawable.ic_wifi; // Wi-Fi and any other connection keep the Wi-Fi fan
        if (caps == null) {
            text = activity.getString(R.string.net_offline);
            icon = R.drawable.ic_wifi_off;
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            text = activity.getString(R.string.net_ethernet);
            icon = R.drawable.ic_ethernet;
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            WifiInfo info = wifiManager.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid == null || ssid.equals(WifiManager.UNKNOWN_SSID) || ssid.isEmpty()) {
                text = activity.getString(R.string.net_wifi); // name hidden: location permission or location mode is off
            } else {
                text = ssid.startsWith("\"") && ssid.endsWith("\"") ? ssid.substring(1, ssid.length() - 1) : ssid;
            }
        } else {
            text = activity.getString(R.string.net_connected);
        }
        wifiPill.setContentDescription(text); // icon only: the name is still there for TalkBack
        if (icon != wifiIconRes) {
            wifiIconRes = icon;
            wifiIcon.setImageResource(icon);
        }
        if (host.isWifiPeekOpen()) showNetworkPeek();
    }

    /**
     * Network pill, focus resting on it: a status-only peek. Wi-Fi: its name with a green dot, under it the standard,
     * band and signal. Ethernet: a green dot and the port's link speed when the TV reports it.
     * Offline: a red dot. Nothing in it can be selected; OK on the pill still opens the Wi-Fi settings.
     */
    void showNetworkPeek() {
        List<MenuItem> items = new ArrayList<>();
        Network network = connectivity.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        if (caps == null) {
            items.add(new MenuItem(SettingsMenus.withDot(activity, activity.getString(R.string.net_offline), false), null));
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            items.add(new MenuItem(SettingsMenus.withDot(activity, activity.getString(R.string.net_ethernet), true),
                    ethernetSpeed(network), null));
        } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            WifiInfo info = wifiManager.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid == null || ssid.equals(WifiManager.UNKNOWN_SSID) || ssid.isEmpty()) {
                // Name hidden (no location permission, or the TV's location service is off): no peek
                if (host.isWifiPeekOpen()) host.hidePeek();
                return;
            }
            String name = ssid.startsWith("\"") && ssid.endsWith("\"") ? ssid.substring(1, ssid.length() - 1) : ssid;
            items.add(new MenuItem(SettingsMenus.withDot(activity, name, true), wifiDetail(info), null));
        } else {
            items.add(new MenuItem(SettingsMenus.withDot(activity, activity.getString(R.string.net_connected), true), null));
        }
        host.openPeekMenu(wifiPill, items);
    }

    /** "5 GHz | Wi-Fi 6 | Signal 66%": whichever of the three the TV reports (null if none). */
    private String wifiDetail(WifiInfo info) {
        if (info == null) return null;
        int freq = info.getFrequency();
        List<String> parts = new ArrayList<>();
        String band = wifiBand(freq);
        if (band != null) parts.add(band);
        if (Build.VERSION.SDK_INT >= 30) {
            String standard = wifiStandard(info.getWifiStandard(), freq);
            if (standard != null) parts.add(standard);
        }
        int rssi = info.getRssi();
        if (rssi < 0 && rssi > -127) { // -127 = no reading
            parts.add(activity.getString(R.string.net_signal, Math.max(0, Math.min(100, 2 * (rssi + 100)))));
        }
        return parts.isEmpty() ? null : TextUtils.join(" | ", parts);
    }

    /** WifiInfo.getWifiStandard() (API 30) as its Wi-Fi Alliance name; Wi-Fi 6 on 6 GHz is Wi-Fi 6E. */
    private static String wifiStandard(int standard, int freq) {
        switch (standard) {
            case 1: // WIFI_STANDARD_LEGACY: 802.11a on 5 GHz, b/g on 2.4 GHz
                return freq >= 4900 && freq < 5925 ? "802.11a" : "802.11b/g";
            case 4: return "Wi-Fi 4"; // 802.11n
            case 5: return "Wi-Fi 5"; // 802.11ac
            case 6: return freq >= 5925 && freq <= 7125 ? "Wi-Fi 6E" : "Wi-Fi 6"; // 802.11ax
            case 7: return "WiGig"; // 802.11ad, 60 GHz
            case 8: return "Wi-Fi 7"; // 802.11be (API 33)
            default: return null; // unknown
        }
    }

    private static String wifiBand(int freq) {
        if (freq >= 2400 && freq < 2500) return "2.4 GHz";
        if (freq >= 4900 && freq < 5925) return "5 GHz";
        if (freq >= 5925 && freq <= 7125) return "6 GHz";
        if (freq >= 57000 && freq <= 71000) return "60 GHz";
        if (freq >= 750 && freq < 1000) return "900 MHz"; // 802.11ah (Wi-Fi HaLow)
        return null;
    }

    /** The Ethernet port's negotiated speed from /sys/class/net/<port>/speed ("1 Gbps"), or null if unreadable. */
    private String ethernetSpeed(Network network) {
        LinkProperties link = connectivity.getLinkProperties(network);
        String port = link == null || link.getInterfaceName() == null ? "eth0" : link.getInterfaceName();
        try (BufferedReader in = new BufferedReader(new FileReader("/sys/class/net/" + port + "/speed"))) {
            int mbps = Integer.parseInt(in.readLine().trim());
            if (mbps <= 0) return null;
            if (mbps < 1000) return mbps + " Mbps";
            return (mbps % 1000 == 0 ? String.valueOf(mbps / 1000) : String.format(Locale.US, "%.1f", mbps / 1000f)) + " Gbps";
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Bluetooth pill, focus resting on it: a status-only peek of the paired devices, a green dot by each one
     * connected now and a red dot by the rest. Whether a device is connected comes from the hidden
     * isConnected(), else from the public A2DP / Headset / Bluetooth LE lists; if neither can be asked
     * (or Bluetooth can't be read at all) there is no peek rather than a guess. OK on the pill still
     * opens the Bluetooth settings.
     */
    void showBluetoothPeek() {
        List<MenuItem> items = new ArrayList<>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try {
            if (adapter == null) {
                items = null; // no Bluetooth on this TV
            } else if (!adapter.isEnabled()) {
                items.add(new MenuItem(activity.getString(R.string.bluetooth_off), null));
            } else {
                List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
                Set<BluetoothDevice> fallback = null;
                List<MenuItem> on = new ArrayList<>(), off = new ArrayList<>(); // connected ones first
                for (BluetoothDevice device : devices) {
                    Boolean connected = hiddenIsConnected(device);
                    if (connected == null) {
                        if (fallback == null) fallback = publicConnected(adapter);
                        if (fallback == null) { items = null; break; } // can't tell: no peek
                        connected = fallback.contains(device);
                    }
                    String name = device.getName();
                    if (name == null || name.trim().isEmpty()) name = device.getAddress();
                    MenuItem row = new MenuItem(name, null);
                    row.endIcon = SettingsMenus.dot(activity, connected); // at the right edge: every row's dot lines up
                    (connected ? on : off).add(row);
                }
                if (items != null) {
                    items.addAll(on);
                    items.addAll(off);
                    if (items.isEmpty()) items.add(new MenuItem(activity.getString(R.string.bluetooth_none), null));
                }
            }
        } catch (SecurityException e) { // Android 12+ without BLUETOOTH_CONNECT (ADB Shell › Set up permissions gives it)
            items = null;
        }
        if (items == null) {
            if (host.isBluetoothPeekOpen()) host.hidePeek();
            return;
        }
        host.openPeekMenu(bluetoothPill, items);
    }

    /** BluetoothDevice.isConnected(): hidden, but callable from Android 7 to 11 at least; null if it can't be asked. */
    private static Boolean hiddenIsConnected(BluetoothDevice device) {
        try {
            Object result = BluetoothDevice.class.getMethod("isConnected").invoke(device);
            return result instanceof Boolean ? (Boolean) result : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The devices connected as speakers / headphones (A2DP), headsets, or Bluetooth LE (remotes),
     * through public APIs only; null until at least the A2DP or Headset list can be read.
     */
    private Set<BluetoothDevice> publicConnected(BluetoothAdapter adapter) {
        if (!profilesRequested) {
            profilesRequested = true;
            try {
                adapter.getProfileProxy(activity, profileListener, BluetoothProfile.A2DP);
                adapter.getProfileProxy(activity, profileListener, BluetoothProfile.HEADSET);
            } catch (Exception ignored) {
            }
        }
        Set<BluetoothDevice> out = new HashSet<>();
        boolean answered = false;
        for (BluetoothProfile proxy : new BluetoothProfile[] {a2dpProxy, headsetProxy}) {
            if (proxy == null) continue;
            try {
                out.addAll(proxy.getConnectedDevices());
                answered = true;
            } catch (Exception ignored) {
            }
        }
        if (!answered) return null;
        try {
            BluetoothManager manager = activity.getSystemService(BluetoothManager.class);
            //noinspection MissingPermission (a SecurityException is caught below)
            if (manager != null) out.addAll(manager.getConnectedDevices(BluetoothProfile.GATT));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void closeProfileProxies() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try {
            if (adapter != null && a2dpProxy != null) adapter.closeProfileProxy(BluetoothProfile.A2DP, a2dpProxy);
            if (adapter != null && headsetProxy != null) adapter.closeProfileProxy(BluetoothProfile.HEADSET, headsetProxy);
        } catch (Exception ignored) {
        }
        a2dpProxy = headsetProxy = null;
        profilesRequested = false;
    }

    /** The Bluetooth pill: one icon while Bluetooth is on, a crossed-out one while it is off (or the TV has none). */
    void updateBluetooth() {
        boolean on = false;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try {
            on = adapter != null && adapter.isEnabled();
        } catch (SecurityException e) {
            on = true; // Android 12+ without BLUETOOTH_CONNECT (ADB Shell › Set up permissions gives it): can't tell
        }
        bluetoothIcon.setImageResource(on ? R.drawable.ic_bluetooth : R.drawable.ic_bluetooth_off);
        bluetoothIcon.setAlpha(on ? 0.9f : 0.6f);
        bluetoothPill.setContentDescription(activity.getString(on ? R.string.bluetooth_on : R.string.bluetooth_off));
    }

    /** Bluetooth pill › Select: the TV's Bluetooth (remotes, headphones) page, else its main settings. */
    void openBluetoothSettings() {
        // Android's own Bluetooth page; Fire OS has none and calls it "Controllers and Bluetooth Devices"
        // Google TV (Android 14) opens Remotes & Accessories via a Settings slice
        try {
            activity.startActivity(new Intent("android.settings.SLICE_SETTINGS")
                    .putExtra("slice_uri", "content://com.google.android.tv.btservices.settings.sliceprovider/general")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Exception ignored) {}
        for (String action : new String[] {Settings.ACTION_BLUETOOTH_SETTINGS,
                "android.settings.CONTROLLERS_SETTINGS", "com.amazon.device.settings.action.CONTROLLERS"}) {
            try {
                activity.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {}
        }
        host.openSystemSettings();
    }
}
