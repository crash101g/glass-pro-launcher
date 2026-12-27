package com.glassprolauncher;

/**
 * crash101g hardened fork: one place that turns off the features that let the launcher run shell
 * commands, install APKs or reach third-party services. Every flag is a compile-time constant, so
 * R8 drops the guarded code from release builds. Flip a flag only after reading SECURITY-AUDIT.md.
 *
 * Off by default (all of these were findings in the audit):
 *  - IN_APP_ADB:     Glass's own adb client (VPN loopback / Wireless Debugging pairing). It keeps a
 *                    private key authorized on the TV, which gives the app shell-level access at any
 *                    time. Setup is done from your computer with install.sh instead.
 *  - PHONE_ADB:      the phone page's "run an adb command" box (/api/adb/*), plain-HTTP shell over the LAN.
 *  - PHONE_APK_PUSH: installing any APK uploaded from the phone page (/api/apk).
 *  - GITHUB_APPS:    following and auto-installing arbitrary GitHub repos' APKs.
 *  - SELF_UPDATE:    in-app updater. You update by rebuilding and running install.sh, so a compromised
 *                    GitHub account can never push code into the TV.
 *  - POND_WEATHER:   koi pond calls to ipwho.is (IP geolocation) and Open-Meteo. The pond follows the clock.
 *
 * Not a flag but a runtime opt-in, off by default: Settings › Screensaver › Aerial videos streams Apple's aerial
 * videos from sylvan.apple.com (ScreensaverActivity). Nothing is fetched until it is chosen on the TV; Apple's
 * root CA is trusted for that host only (res/xml/network_security_config.xml). See SECURITY-AUDIT.md.
 * Likewise Settings › Screensaver › Photos: a fixed list of Wikimedia Commons photos (assets/photos.txt) from
 * thumb.wikimedia.org (PhotoShow), with Android's default certificate checks.
 */
public final class Hardening {
    private Hardening() {}

    public static final boolean IN_APP_ADB = false;
    public static final boolean PHONE_ADB = false;
    public static final boolean PHONE_APK_PUSH = false;
    public static final boolean GITHUB_APPS = false;
    public static final boolean SELF_UPDATE = false;
    public static final boolean POND_WEATHER = false;

    /** Shown when something reaches a feature this build turned off. */
    public static final String OFF_NOTICE = "Turned off in this hardened build. Use install.sh from your computer.";
}
