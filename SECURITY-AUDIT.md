# Security audit: crash101g hardened fork

Audited: `kennethlo321/glass-pro-launcher` at upstream commit `9ca6481` (version 5.0.0), 2026-12-21.
Scope: the Android launcher (Java, manifest, accessibility config), the phone page (web server + `assets/web`),
the install/debloat/restore scripts and the debloat list. The bundled koi pond JavaScript
(`assets/nagomi`, minified build output) was checked for network calls only, not read line by line.

Goal for this fork: **no remote path to code execution on the TV, fully reversible, Fire OS updates never blocked.**

## Findings

| # | Severity | Finding | Fix in this fork |
|---|---|---|---|
| H1 | High | `debloat/disable-list.txt` disabled **`com.amazon.tv.forcedotaupdater.v2`** and **`com.amazon.tv.easyupgrade`** (Fire OS update components). The Windows restore script's own list also disabled `easyupgrade`. | Removed. `debloat.sh` now refuses anything matching `ota\|update\|upgrade` (and other system pieces) even if added back; `verify.sh` checks they are enabled; CI fails if one reappears. |
| H2 | High | Phone page `/api/adb/run`: any shell command typed on the phone runs as the `shell` user on the TV. The page is plain HTTP on the LAN; the session key travels in a header, so anyone sniffing the network during a session could replay it. | Endpoint refused (`WebApi.blocked`), TV-side handler also gated (`PhoneCommandDispatcher`), and the in-app adb it relies on is off. |
| H3 | High | In-app adb client (VPN loopback to `adbd`, or Wireless Debugging pairing). It stores a private key in the app and gets it **permanently authorized** on the TV, so the app can run shell commands at any time, e.g. after a malicious update. | `Hardening.IN_APP_ADB = false`; `AdbVpnService` and `AdbTlsRepairReceiver` removed from the manifest; setup is done once from your PC with `install.sh`. |
| H4 | High | Three ways to install APKs: in-app self-update from GitHub Releases, "follow a GitHub repo" auto-installs, and Push APK from the phone page. A compromised upstream GitHub account, or any followed repo, becomes code on your TV. | All three off; `REQUEST_INSTALL_PACKAGES` removed from the manifest. You update by rebuilding and running `install.sh`. Updater repo repointed to `crash101g/glass-pro-launcher` in case it's ever re-enabled. |
| M1 | Medium | Restore was not exact: `restore.sh` re-enabled every listed package whether or not it was disabled before; nothing restored the screensaver/sleep timeout; `firestick-restore.ps1` deleted **all** accessibility services (not just Glass's) and used a different 41-package list. | New `snapshot.sh` → `debloat.sh` → `restore.sh` → `verify.sh` flow based on a baseline taken before any change. `firestick-restore.ps1` removed. Tested end to end against a simulated TV. |
| M2 | Medium | `install.sh` disabled Amazon's launcher (`com.amazon.tv.launcher`) on Fire OS builds that allow it. That package hosts parts of the settings and update UI. | Never disabled; the Home-button redirect is used on every Fire OS version. |
| M3 | Medium | Accessibility service had `canRetrieveWindowContent="true"`, so it could read anything shown on screen. | Set to `false`. Cost: after Fire OS restarts the service (rare), press Home once. |
| L1 | Low | Koi pond looked up your location from your IP via `ipwho.is` (third party), then weather from Open-Meteo. | `Hardening.POND_WEATHER = false`. The pond follows the clock. |
| L2 | Low | `ACCESS_FINE_LOCATION` granted only to show the Wi-Fi name. | Permission removed. |
| L3 | Low | Phone-casting packages (`dialservice`, Fling, Whisperplay) disabled by default; this breaks casting from the YouTube/Netflix phone apps. Also HBO, Live TV, Music, Photos. | Now opt-in (commented out). |

## What's still there (accepted, documented)

- **`WRITE_SECURE_SETTINGS`** is still granted: it's how Glass turns its Home-button service back on when Fire OS stops it. It lets the app change secure/global settings. Removed automatically when you uninstall; `restore.sh` revokes it when Glass stays installed (otherwise Glass re-adds itself as a notification listener on every start, so the TV would drift from the baseline after a restore). `verify.sh` lists it while granted.
- **Accessibility service** still filters the Home key. That's the only way to replace the home screen on Fire OS 7/8.
- **Phone page** (QR code in Settings) for cosmetic changes: names, icons, order, wallpaper, video background, backup. Controls in place: 128-bit one-time key from the QR (constant-time compare), one phone at a time, server locks after 10 wrong keys, LAN/loopback clients only, `Host` header check (blocks DNS rebinding), size limits on every upload, backup import is allowlist + zip-slip checked, server stops after 10 min idle. Residual risk: it's plain HTTP, so someone on your network during a session could change cosmetics or upload a picture/video. Only open the QR when you need it.
- **Notification access** for the Now Playing pill (reads media sessions).
- **Uninstall from a tile's menu** (`REQUEST_DELETE_PACKAGES`, added in this fork): Glass only asks Android to show its own uninstall confirmation (`ACTION_DELETE`); nothing is removed unless you confirm there. Offered only for apps you installed: never system or updated-system apps, anything `com.amazon.*`, Glass's own tiles or Glass itself. TV remote only: the phone page has no uninstall endpoint.
- **Usage access** (`GET_USAGE_STATS`, Fire OS 6 only, granted by `install.sh`): lets HomeKeeper see which app is in front so Home can bring Glass back. It reveals app usage to Glass; nothing is sent off the TV (no new network code). `restore.sh` sets it back to default. The overlay app-op upstream also granted (HomeCover) is not granted.

- **Aerial videos screensaver** (added in this fork, **opt-in, off by default**): Settings › Screensaver › Aerial videos streams 75 of Apple's aerial videos (1080p H.264, 1–12 minutes and 100–830 MB each; measured 6–10.7 Mbps, 8.8 Mbps on average, so about 4 GB per hour of screensaver; it runs until the stick's own sleep timer, so one idle stretch is typically well under an hour). The Screensaver menu shows this data use under the option, for anyone on a capped plan from `sylvan.apple.com` over HTTPS. Nothing is contacted until it is chosen on the TV (not from the phone page). Apple's server chains to Apple Root CA, which Android doesn't ship, so `res/xml/network_security_config.xml` trusts Apple's own root certificate (`res/raw/apple_root_ca.cer`, SHA-256 `B0:B1:73:0E:…:F0:24`) **for that one host only**; every other connection keeps Android's defaults (system CAs, no plain HTTP). Apple sees your IP address and when the screensaver runs. CI allow-lists the host. Choosing Koi pond again stops it.
- **Photos screensaver** (added in this fork, **opt-in, off by default**): Settings › Screensaver › Photos shows 182 photos from Wikimedia Commons, one every 10 (default), 20 or 30 seconds, about 830 MB per hour at 10 seconds, 410 MB at 20 or 280 MB at 30 (2.2 MB per photo on average, 4K files so that the slow zoom stays clean, measured from all 182). They come from `thumb.wikimedia.org` over HTTPS with Android's default certificate checks. The list is fixed in `assets/photos.txt`, so what is shown can't change without a new build except by someone replacing a file on Commons. Nothing is stored on the TV, and nothing is contacted until it is chosen on the TV. Wikimedia sees your IP address and when the screensaver runs. CI allow-lists the host.

## Good things upstream already did

No analytics or ad SDKs; only two dependencies (`androidx.recyclerview`, `androidx.webkit`); `allowBackup=false`; signature-level permission for internal broadcasts; koi pond loaded via `WebViewAssetLoader` (no file:// access, no JavaScript bridge); unit tests for the web gate.

## Not verified here

- The APK was **not compiled in the audit sandbox** (no Android SDK access). GitHub Actions builds it and runs the unit tests on every push. Check that the first run is green before installing.
- Not tested on a real Fire TV. Upstream tested only a Fire TV Stick 4K Max (2nd gen) on Fire OS 8.1.
- One residue the scripts can't undo: if you ever ran the *upstream* app's in-app setup, its adb key stays authorized on the TV. Clear it with Settings › My Fire TV › Developer Options › **Revoke USB debugging authorizations** (you'll re-approve your PC once).

## Licensing

`GP-Launcher/` started as a fork of Fire TV Glass (MIT, ivantrj). The upstream repo has no licence of its own for its
additions, and the koi pond is PolyForm Noncommercial. Fine for personal use on your own TV; don't redistribute
builds commercially. Asking upstream to add a licence would settle it.
