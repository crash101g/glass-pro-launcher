<div align="center">

# Glass Pro Launcher · Hardened Fork

### An Apple TV-style home screen for the Fire TV Stick: security-audited, locked down, and fully reversible.

[![Fork of kennethlo321/glass-pro-launcher](https://img.shields.io/badge/fork_of-kennethlo321%2Fglass--pro--launcher-555?style=flat-square&logo=github)](https://github.com/kennethlo321/glass-pro-launcher)
[![Security audit](https://img.shields.io/badge/security-audited-2ea44f?style=flat-square)](SECURITY-AUDIT.md)
[![Fire OS updates](https://img.shields.io/badge/Fire_OS_updates-never_blocked-FF9900?style=flat-square)](HARDENED-FORK.md)
[![Reversible](https://img.shields.io/badge/every_change-reversible-blue?style=flat-square)](HARDENED-FORK.md)
[![CI](https://github.com/crash101g/glass-pro-launcher/actions/workflows/build.yml/badge.svg?branch=hardened)](https://github.com/crash101g/glass-pro-launcher/actions/workflows/build.yml)

<img src="docs/fork/home.jpg" alt="Glass Pro Launcher's home screen: clock, and a dock with Prime Video, Netflix, Disney+ and Amazon Home Launcher" width="820">

</div>

> **Credit where it's due.** Glass Pro Launcher is the work of **[kennethlo321](https://github.com/kennethlo321)**:
> the design, the frosted-glass look, the phone page and nearly all of the code are theirs. This is my **personal fork**
> of [kennethlo321/glass-pro-launcher](https://github.com/kennethlo321/glass-pro-launcher), for my own Fire TV Stick 4K.
> It adds a security audit, hardening and a few features I wanted. It isn't an official release and isn't supported.
> If you like Glass, use and support **[the original project](https://github.com/kennethlo321/glass-pro-launcher)**
> ([Buy the author a coffee](https://buymeacoffee.com/kennethlo1w)).

## What it is

Fire TV's home screen is busy and built around ads. **Glass Pro Launcher** replaces it with a calm, minimal home
screen in the style of Apple TV: a big clock, a dock of your favourite apps, every app in a tidy grid, and a koi pond
screensaver. No root needed, and the Home button still works.

**This fork** keeps all of that, and makes it something I'm comfortable leaving on my TV: I audited the code, turned
off every way it could run commands or install apps remotely, made every change to the TV undoable, and guaranteed that
Fire OS updates keep working.

## Screenshots

<table>
  <tr>
    <td width="50%" valign="top"><img src="docs/fork/app-grid.jpg" alt="The dock above a grid of apps: SmartTube, Hulu, Pluto TV, Tubi, Xumo Play, Peacock TV, Spotify, SiriusXM"><br>
      <b>Dock and app grid,</b> in my own order by default.</td>
    <td width="50%" valign="top"><img src="docs/fork/uninstall.jpg" alt="A tile's menu: App Info, Move, Hide, Uninstall, More"><br>
      <b>Uninstall from a tile's menu,</b> like Amazon's launcher (new in this fork).</td>
  </tr>
  <tr>
    <td valign="top"><img src="docs/fork/aerial-videos.jpg" alt="Aerial video screensaver: London and the Thames at sunset"><br>
      <b>Aerial videos screensaver:</b> 75 of Apple's aerial films at 30 fps (new, opt-in).</td>
    <td valign="top"><img src="docs/fork/koi-pond.jpg" alt="The koi pond screensaver with lily pads and fish"><br>
      <b>Koi pond screensaver,</b> now with smooth scaling instead of hard pixels.</td>
  </tr>
  <tr>
    <td valign="top"><img src="docs/fork/photos-whale.jpg" alt="Photos screensaver: a humpback whale calf underwater, with the location, time and date in the corners"><br>
      <b>Photos screensaver:</b> 182 top-voted photos that drift slowly and blend into each other (new, opt-in).<br>
      <sub>Photo: <a href="https://commons.wikimedia.org/wiki/File:Humpback_whale_(Megaptera_novaeangliae)_calf_Moorea_2.jpg">Charles J. Sharp</a>, <a href="https://creativecommons.org/licenses/by-sa/4.0/">CC BY-SA 4.0</a></sub></td>
    <td valign="top"><img src="docs/fork/photos-nile.jpg" alt="Photos screensaver: the Nile and Sinai from space, with the location, time and date in the corners"><br>
      <b>Optional clock:</b> date, time or both. Left and Right on the remote change the photo.<br>
      <sub>Photo: NASA, Expedition 35 (public domain)</sub></td>
  </tr>
  <tr>
    <td colspan="2" valign="top"><img src="docs/fork/screensaver-menu.jpg" alt="Screensaver menu: Koi pond, Aerial videos or Photos with the data use of each, photo speed, clock on photos, and when it starts"><br>
      <b>Screensaver menu:</b> choose Koi pond, Aerial videos or Photos, see the data use up front, set the photo speed and clock, and wait up to 8 hours.</td>
  </tr>
</table>

## Features I added

| | Feature | Details |
|---|---|---|
| 🎬 | **Aerial videos screensaver** | Settings › Screensaver › **Aerial videos** plays Apple's 75 aerial videos (1080p, shuffled, muted) with the TV's hardware video decoder: a steady 30 fps at about 1% CPU. Written from scratch for Glass. **Off by default.** |
| 📷 | **Photos screensaver** | Settings › Screensaver › **Photos** shows 182 top-voted photos by 131 photographers, a new one every 10, 20 or 30 seconds (Fast, Medium or Slow) drifting slowly and blending into the next, with the place in the corner. Optional date, time or both. **Right** and **Left** on the remote skip and go back. Finalists of Wikimedia Commons' Picture of the Year, from 4K files, about 830 MB per hour on Fast, 410 MB on Medium or 280 MB on Slow. **Off by default.** |
| 📶 | **Data-cap friendly** | The menu says what Aerial videos costs: about **4 GB per hour** (8.8 Mbps on average, measured from all 75 videos). It plays only until the Fire TV's sleep timer (15 minutes by default, about 1 GB). The koi pond uses no data at all. |
| ⏱️ | **Longer screensaver waits** | 1, 2, 4 or 8 hours as well as 5–30 minutes. **2 hours** is the new default. |
| 🐟 | **Smoother koi pond** | Smooth scaling instead of blocky pixels, at the same frame rate. |
| 🗑️ | **Uninstall from the home screen** | Press ☰ on an app tile and choose Uninstall. Android asks first. Never offered for Fire OS, Amazon apps or Glass itself. |
| 🏠 | **"Amazon Home Launcher" tile** | The System Home tile says what it does: opens Amazon's own home screen. |
| 🖼️ | **"Glass Pro Launcher" icon** | A square icon with the name on it, so Glass's tile on Amazon's home isn't squished or blank on Fire OS 6. |
| 🔁 | **Home button on Fire OS 6** | Pressing Home brings Glass back (usage access, granted by `install.sh` and undone by `restore.sh`). |
| 🎯 | **Choose where Home goes** | Settings › Home Button: Glass Pro Launcher (default) or the Amazon Home Launcher. |
| 📋 | **My layout by default** | Dock: Prime Video, Netflix, Disney+, Amazon Home Launcher; then my app order, with two Amazon apps I don’t use hidden. Only apps that are installed show up. |

## Security audit and hardening

I audited upstream version 5.0.0 (the Android app, the phone page, and the install, debloat and restore scripts).
The goal: **no remote path to code execution on the TV, fully reversible, Fire OS updates never blocked.**
Full findings and fixes: **[SECURITY-AUDIT.md](SECURITY-AUDIT.md)**.

| | Found | Fixed in this fork |
|---|---|---|
| 🔴 High | The debloat list **disabled two Fire OS update components**. | Removed. The debloat script now refuses anything matching `ota`, `update` or `upgrade`, and CI checks it. |
| 🔴 High | The phone page could **run any shell command** on the TV over plain HTTP. | Turned off. |
| 🔴 High | An **in-app adb client** kept a permanently authorized key on the TV. | Turned off. |
| 🔴 High | **Three ways to install APKs** remotely: self-update, followed GitHub repos and Push APK. | All three turned off, and the install permission is removed. |
| 🟠 Medium | Restore wasn't exact; Amazon's launcher could be disabled; the accessibility service could read the screen. | Exact, logged restore. Amazon's launcher is never disabled. Screen reading is off. |
| 🟢 Low | IP geolocation for pond weather; location permission for the Wi-Fi name; phone casting disabled by default. | Weather lookup off; permission removed; casting left on. |

**How it stays safe:**

- 🛡️ **Turned off at build time.** Risky features are off in `Hardening.java`, not hidden behind a setting.
- 🤖 **CI guards it.** The build fails if a removed permission or feature comes back, if the debloat list names an
  update package, or if the app starts talking to an internet host nobody reviewed.
- ↩️ **Every change is reversible.** `snapshot.sh` saves a baseline of the TV, every change goes into a log,
  `restore.sh` puts the TV back exactly (including the permissions Glass was given), and `verify.sh` checks the TV
  against the baseline and confirms Fire OS updates still work.
- 🚫 **Amazon is left alone.** Amazon packages are never uninstalled, only optionally disabled, and never anything
  to do with updates.
- 🌐 **Opt-ins stay opt-in.** Aerial videos and Photos are off until you choose them on the TV. Apple's certificate is trusted
  for Apple's video server only, and every other connection keeps Android's defaults.

Setup, the debloat, and how to undo everything: **[HARDENED-FORK.md](HARDENED-FORK.md)**.

## Tested on

Fire TV Stick 4K (1st generation), Fire OS 6.7.1.1 (Android 7.1). Unit tests and a release build run in CI on every push.

## Credits

- **Glass Pro Launcher** by [kennethlo321](https://github.com/kennethlo321): the original project and almost all of this code.
- **Koi pond** ("nagomi") by Mayank Kadam ([msk1039](https://github.com/msk1039)), PolyForm Noncommercial licence.
- **Aerial videos** are Apple's, streamed from Apple's servers; none are copied into this repo.
- **Photos** belong to their photographers, under free licences, from [Wikimedia Commons](https://commons.wikimedia.org/wiki/Commons:Picture_of_the_Year); apart from the two screenshots above, none are copied into this repo (every photographer and licence: [`photos.txt`](GP-Launcher/launcher/app/src/main/assets/photos.txt)).
- Hardening, audit and the features above: this fork, with help from Claude.

---

## The original README

*Everything below is upstream's README, kept for reference. Features it describes as remote shell, APK install,
GitHub updates and pond weather are **turned off** in this fork; install with this fork's
[HARDENED-FORK.md](HARDENED-FORK.md) instead of the download links below.*


<div align="center">

<img src="docs/banner.png" alt="Glass Pro Launcher icon" width="360">

# Glass Pro Launcher

### The Apple TV feel, on your Android TV / Fire TV.

A calm, minimal home screen in the style of Apple TV, for Fire TV and Android TV.
No ads, no clutter, no computer needed.

**English** · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Français](README.fr.md)

<sub>Built on [Glass TV](https://github.com/R4maa/glass-tv-launcher) and [Fire TV Glass](https://github.com/ivantrj/firetv-glass-launcher) · [credits](#credits-and-licences)</sub>

[![Fire TV](https://img.shields.io/badge/Fire_TV-Stick-FF9900?style=flat-square)](#get-it)
[![Android TV](https://img.shields.io/badge/Android_TV-7.1%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#get-it)
[![No root](https://img.shields.io/badge/root-not_needed-blue?style=flat-square)](#undo)
[![No computer](https://img.shields.io/badge/after_install-no_computer_needed-8A2BE2?style=flat-square)](#why-glass-pro-launcher)

<br>

https://github.com/user-attachments/assets/b48f2536-5b4a-4bda-ad3d-6344dcc808ce

</div>

## Why Glass Pro Launcher

<table>
  <tr>
    <td colspan="2" valign="top">
      <h3>🎬 Your own video behind your apps</h3>
      Send a photo or a short video (up to 4K) from your phone and it becomes the background. Every video is
      test-played on your TV first, so only ones it plays smoothly are used. Leave the remote alone and the dock fades
      away, leaving just the clock and your video; any button brings it back.
      <br><br>
      <img src="docs/live-background-4.6.gif" alt="A video as the background: the dock and buttons fade away, leaving the clock" width="640">
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🪟 Real glass</h3>
      <b>Frosted</b> glass blurs your video live; <b>Clear</b> glass lets it shine through. Keep the big clock, or go
      <b>Compact</b>: the time sits in a small glass pill that bursts into buttons when you reach it, on
      the left or the right, and grows to show the song while music plays. Menus and the focus frame bounce as you move.
    </td>
    <td width="50%" valign="top"><img src="docs/compact-menu-4.6.jpg" alt="Frosted glass and the compact clock's Settings menu over a video background"></td>
  </tr>
  <tr>
    <td colspan="2" valign="top">
      <h3>💎 New in 4.6: glass that catches the light</h3>
      Basic, Frosted and Clear glass, top to bottom. A bright rim catches the light, a soft shadow adds depth, and the edges bend what's behind them like real glass. Set Effects to Quality to see it all.
      <br><br>
      <img src="docs/glass-4.6.jpg" alt="The dock in basic, frosted and clear glass over a colourful picture" width="640">
      <br><br>
      <img src="docs/glass-menus-4.6.jpg" alt="An app menu and the network status in frosted glass" width="640">
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>✨ Clean, like Apple TV</h3>
      Big glassy tiles, a quiet dock and a clock. No sponsored rows, no ads. Press down for every app in a tidy grid.
    </td>
    <td valign="top"><img src="docs/all-apps-4.6.jpg" alt="Every app in a grid under the dock"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📦 Install and update apps from your phone</h3>
      <b>Push APK</b>: pick an .apk, .apks or .xapk on your phone and the TV installs it. No Downloader, no USB.
      <br><br>
      <b>GitHub Subscriptions</b>: link an app to its GitHub page and it stays up to date, even apps that can't update themselves.
    </td>
    <td valign="top"><img src="docs/phone-more-4.6.jpg" alt="Push APK and GitHub Subscriptions on the phone page" width="400"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎨 Make it yours</h3>
      Press Menu on any app to <b>move</b> it, <b>hide</b> it, <b>rename</b> it or give it your own <b>icon</b>.
      Apps you only need now and then go in <b>Shortcuts</b>, behind the 🔗 button.
    </td>
    <td valign="top"><img src="docs/app-menu-4.6.jpg" alt="An app's menu: App Info, Move, Hide, More"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📱 Set it up from your phone</h3>
      Scan the <b>QR</b> button on the TV. On your phone you can:
      <ul>
        <li>change the background, glass, dock and icons</li>
        <li>reorder your apps by dragging them, in and out of the dock</li>
        <li>back up your setup and restore it on another TV</li>
      </ul>
      It all stays on your home network.
    </td>
    <td valign="top"><img src="docs/phone-settings-4.6.jpg" alt="The phone page's Display tab: the Effects setting" width="400"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>💻 No computer needed</h3>
      Works across <b>Android 7 to the latest Android TV, Google TV and Fire TV</b>: set up permissions and run ADB
      commands right from the TV or your phone, via Direct Connection (port 5555) or a 6-digit Wireless Debugging
      pairing code (Android 11+). Once <b>Settings › ADB Shell</b> turns green 🟢, you're all set.
      <br><br>
      <sub>Direct Connection uses a local VPN only while setup runs so nothing leaves the TV; Wireless Debugging runs
      over encrypted TLS with no VPN needed. If self-setup ever fails, you can still give permissions
      <a href="#get-it">from a computer</a>.</sub>
    </td>
    <td valign="top"><img src="docs/settings-4.6.jpg" alt="Settings menu with a green dot next to ADB Shell"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🎏 Koi pond screensaver</h3>
      The pond follows the real sky where you are: sun, sunset, mist, rain and night.
    </td>
    <td valign="top"><img src="docs/pond-4.6.jpg" alt="The koi pond screensaver at night"></td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🌏 Eleven languages</h3>
      English, 繁體中文, 简体中文, Français, 日本語, 한국어, Deutsch, Español, Português (Brasil), Italiano and Русский,
      whatever the TV is set to.
    </td>
    <td valign="top"><img src="docs/language-4.6.jpg" alt="The Language menu"></td>
  </tr>
</table>

**Also:** 🎵 Now Playing in the top bar (a long title slides once so you can read it all), and the remote's rewind / fast-forward skip songs from the home screen · 📶 Wi-Fi, Ethernet and Bluetooth status at a glance · 🏠 Home always opens
Glass Pro Launcher on the dock's first app, on Fire OS 6 too · 🆕 shows what's new after each update · ⬆️ updates itself from GitHub ·
🛡️ falls back to a safe look if a setting ever crashes it · 🪶 about 927 KB, open source, no trackers, no ads

## 🔐 First launch: what Glass Pro Launcher asks for

Thanks for supporting Glass Pro Launcher!

**Two prompts come up next**

1. **Connection request (VPN):** used only once, to reach the TV's own ADB. Nothing goes through any server, and it closes by itself when setup is done.
2. **"Allow USB debugging?":** tick **Always allow**, then press **OK**.

**Permissions it turns on** (all on the TV, no computer needed)

- `WRITE_SECURE_SETTINGS`: keeps the Home button service on
- `ACCESS_FINE_LOCATION`: reads the Wi-Fi name (your location is never read)
- `READ_EXTERNAL_STORAGE`: picks photos in **Change Icon**
- `REQUEST_INSTALL_PACKAGES`: installs updates straight from the app
- Notification access: Now Playing shows the song and controls playback
- Accessibility service: Home goes back to Glass Pro Launcher, and idle time is noticed to show the koi pond
- `BLUETOOTH_CONNECT` (Android 12 and later): the Bluetooth button shows whether it's on
- `ACCESS_RESTRICTED_SETTINGS` (Android 13 and later): allows the Home button service to stay on for sideloaded installs (Google TV often hides the manual "Allow restricted settings" option)
- `GET_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `DUMP` (Fire OS 6 only): Fire OS 6 doesn't support the Home button service, so these stand in for it, and notice idle time for the koi pond

**ADB Shell's green light**

When setup is done, Settings › ADB Shell shows a green light. It turns red if the accessibility service or notification access is switched off, after a major Fire OS update, or after reinstalling the app; Settings › ADB Shell › **Set up permissions again** brings it back.

## Get it

1. **On the TV:** Settings › My Fire TV › About, click the name 7 times. In Developer Options turn on
   **ADB debugging** (Glass Pro Launcher uses it to set itself up) and **Install unknown apps** for Downloader.
2. **Install the APK.** Get **Downloader** from the Appstore and enter the code **7175518**, or this address:

   ```
   https://github.com/kennethlo321/glass-pro-launcher/releases/latest/download/GlassProLauncher.apk
   ```

   Or download it from [Releases](https://github.com/kennethlo321/glass-pro-launcher/releases/latest) on a computer and
   `adb install` it.
3. **Open Glass Pro Launcher**, accept the VPN request (it only lasts while setup runs) and tick **Always allow**. Done: press Home.
   If that fails, use the computer commands below.

Later versions install from **Settings › Updates** on the TV. After an update it shows what's new once; a followed
GitHub app shows its release notes before it updates.

<details>
<summary><b>Build it yourself instead</b></summary>

<br>

Needs **git**, **JDK 17+**, the **Android SDK** and `adb` ([platform-tools](https://developer.android.com/tools/releases/platform-tools)).
Replace `192.168.1.50` with your TV's IP (Settings › My Fire TV › About › Network).

```powershell
git clone https://github.com/kennethlo321/glass-pro-launcher.git
cd glass-pro-launcher\GP-Launcher\launcher
"sdk.dir=$($env:LOCALAPPDATA -replace '\\','/')/Android/Sdk" | Set-Content local.properties -Encoding ascii
mkdir keystore
keytool -genkeypair -keystore keystore\glass.keystore -alias androiddebugkey -storepass android -keypass android -keyalg RSA -validity 10000 -dname "CN=Glass"
.\gradlew.bat assembleDebug
adb connect 192.168.1.50:5555
adb -s 192.168.1.50:5555 install -r app\build\outputs\apk\debug\app-debug.apk
```

Builds are signed with `keystore/glass.keystore` (kept out of git). Keep it: every build signed with it installs over
the last one and keeps your settings.

</details>

<details>
<summary><b>Self-setup didn't work? Give the permissions from the computer</b></summary>

<br>

Self-setup works without a computer on both port 5555 ("ADB debugging" on Fire TV, "Network debugging" on Android TV)
and Android 11+ / Google TV "Wireless debugging" (6-digit pairing code from the phone page). If you ever prefer to
grant permissions from a computer instead:

```bash
adb -s 192.168.1.50:5555 shell appops set com.glassprolauncher ACCESS_RESTRICTED_SETTINGS allow
adb -s 192.168.1.50:5555 shell settings put secure enabled_accessibility_services com.glassprolauncher/com.glassprolauncher.HomeButtonService
adb -s 192.168.1.50:5555 shell settings put secure accessibility_enabled 1
adb -s 192.168.1.50:5555 shell cmd notification allow_listener com.glassprolauncher/com.glassprolauncher.MediaListener
adb -s 192.168.1.50:5555 shell pm grant com.glassprolauncher android.permission.WRITE_SECURE_SETTINGS
adb -s 192.168.1.50:5555 shell pm grant com.glassprolauncher android.permission.ACCESS_FINE_LOCATION
adb -s 192.168.1.50:5555 shell pm grant com.glassprolauncher android.permission.READ_EXTERNAL_STORAGE
adb -s 192.168.1.50:5555 shell appops set com.glassprolauncher REQUEST_INSTALL_PACKAGES allow
```

| Permission | Why |
|---|---|
| Allow restricted settings (Android 13+) | Lets the Home button service stay on for sideloaded installs (Google TV often hides this option in Settings) |
| Glass Pro Launcher Home button (accessibility) | Takes over the Home button: Fire OS and Google TV don't let you pick a launcher |
| Notification access | Now Playing reads what other apps are playing |
| Write secure settings | Switches the Home button service back on if Android stops it |
| Location | Shows your Wi-Fi network's name |
| Photos and media | Change Icon reads pictures from Downloads |
| Install apps | Settings › Update installs new versions of Glass Pro Launcher |
| Usage access (Fire OS 6 only) | Brings Glass Pro Launcher back after Home: Fire OS 6 never runs the Home button service |
| Draw over other apps (Fire OS 6 only) | Covers Amazon's home for the moment after Home, until Glass Pro Launcher is back |
| Dump system state (Fire OS 6 only) | Reads when the remote was last used, to start the koi pond after the idle time |

Settings › ADB Shell shows a green dot once Glass Pro Launcher has them all.

**Setup fails on Fire OS 6?** Fire OS 6 allows one ADB connection at a time. Disconnect anything else using the TV's
ADB (a computer, a phone app like Easy Fire Tools or adbLink, Home Assistant), turn ADB debugging off and on again, then
choose **Settings › ADB Shell › Set up permissions again**. Once the dot is green you can reconnect the others.

</details>

<details>
<summary><b>Use the koi pond as your screensaver</b></summary>

<br>

Pick the idle time in Glass Pro Launcher's **Settings › Screensaver**. If the TV's own screensaver would start first,
the koi pond starts 5 seconds before it. To use your own time, in **Fire TV Settings › Display & Sounds ›
Screensaver** set **Start Time** to **Never**. *Never* also stops Fire OS sleeping; to keep the usual 15-minute sleep:

```bash
adb -s 192.168.1.50:5555 shell settings put system screen_off_timeout 900000
adb -s 192.168.1.50:5555 shell settings put secure contextual_screen_off_timeout 900000
```

</details>

<details>
<summary><b>Debloat Amazon (optional, not part of the app)</b></summary>

<br>

Glass Pro Launcher doesn't remove anything. On a Fire TV the easy way is [Stickman](https://github.com/MohamedNofal/stickman),
right on the TV. This repo also keeps a computer script from Fire TV Glass:
[`GP-Launcher/debloat.sh`](GP-Launcher/debloat.sh) disables the 39 packages in
[`debloat/disable-list.txt`](GP-Launcher/debloat/disable-list.txt) (read it first). It runs from macOS, Linux or
Git Bash and needs Python. Packages are disabled, not removed.

</details>

## Undo

- **Just for now:** the **System Home** tile opens the stock home.
- **Turn Glass Pro Launcher off:** Settings › Accessibility › Glass Pro Launcher Home button › Off. On Fire OS 6, uninstall
  it, or over ADB: `adb shell appops set com.glassprolauncher GET_USAGE_STATS ignore`.
- **Undo a debloat:** `GP-Launcher/restore.sh` (this fork removed the Windows script; see HARDENED-FORK.md) or
  [`GP-Launcher/restore.sh`](GP-Launcher/restore.sh).

<details>
<summary><b>Good to know</b></summary>

<br>

- Tested on a Fire TV Stick 4K Max (2nd gen, Fire OS 8.1). Other Fire TVs (Fire OS 6+) and Android TVs should work
  but are untested.
- The pond gets your rough location from your IP ([ipwho.is](https://ipwho.is)) and the weather from
  [Open-Meteo](https://open-meteo.com). Offline, it follows the clock.
- Amazon's sponsored rows come from Amazon's servers; with Glass Pro Launcher as your home you just don't see them.
- Switch **ADB debugging** off when you're done, unless you use Settings › ADB Shell.

| Path | What it is |
|---|---|
| [`GP-Launcher/`](GP-Launcher) | The launcher (Java, Gradle) and the debloat, install and restore scripts |
| [`screensaver/nagomi/`](screensaver/nagomi) | The koi pond, adapted for TV ([changes](screensaver/nagomi/GLASS-CHANGES.md)) |
| [`CHANGELOG.md`](CHANGELOG.md) · [`RELEASING.md`](RELEASING.md) | What changed, and how a version is built |

</details>

## ☕ Support Glass Pro Launcher

Glass Pro Launcher is free, with no ads and no tracking, and I build it in my own time. If you enjoy it, a coffee helps me keep improving it. Thank you!

<a href="https://buymeacoffee.com/kennethlo1w"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me a Coffee" height="50"></a>

## Also try: BV Pro

<a href="https://github.com/kennethlo321/bv-pro"><img src="https://raw.githubusercontent.com/kennethlo321/bv-pro/master/icon.png" alt="BV Pro" width="120"></a>

[BV Pro](https://github.com/kennethlo321/bv-pro) is a bilibili client for Android TV by the same author, in the same glass style, with steadier
playback and a daily update check.

## Credits and licences

Glass Pro Launcher stands on other people's open-source work. Please go give them a star.

- **[Glass TV](https://github.com/R4maa/glass-tv-launcher)** by [R4maa](https://github.com/R4maa): the version this
  fork started from (1.2.2), with the Now Playing pill, tile moving, the Settings menu, Home handling and the koi pond
  integration. If you like the pond and the Now Playing pill, you can
  [support R4maa on Ko-fi](https://ko-fi.com/rama2019).
- **[Fire TV Glass](https://github.com/ivantrj/firetv-glass-launcher)** by [ivantrj](https://github.com/ivantrj),
  MIT, Copyright (c) 2026 ivantrj ([licence](GP-Launcher/LICENSE)): the original Glass launcher, its design, the
  debloat list and the install and restore scripts. Everything in `GP-Launcher/` started as a fork of it.
- **[nagomi](https://github.com/msk1039/nagomi)** by [Mayank Kadam (msk1039)](https://github.com/msk1039),
  **PolyForm Noncommercial 1.0.0** ([licence](screensaver/nagomi/LICENSE)): the koi pond. The changes made for the TV
  are listed in [GLASS-CHANGES.md](screensaver/nagomi/GLASS-CHANGES.md). The pond, and any build that includes it,
  may only be used for non-commercial purposes.

  Required Notice: Copyright 2026 Mayank Kadam (https://github.com/msk1039)
- **[Stickman](https://github.com/MohamedNofal/stickman)** by [MohamedNofal](https://github.com/MohamedNofal), MIT
  ([licence](GP-Launcher/launcher/app/src/main/java/com/glassprolauncher/adb/LICENSE-stickman.txt)): the on-device
  adb client, the user-space TCP stack and the VPN technique behind ADB without a computer. Also the recommended
  way to debloat a Fire TV.
- **[CleanYourTV](https://github.com/Gathin23/cleanyourtv)** by Gathin23: the inspiration for the debloat list.
- **Outfit** font, SIL Open Font License ([licence](GP-Launcher/launcher/app/src/main/assets/fonts/OFL.txt)).
- Icons based on Google's **Material Icons**, Apache License 2.0.
- Built by Kenneth together with **[Claude Code](https://claude.com/claude-code)** by Anthropic, which wrote and
  tested much of the code, the translations and this README on a real Fire TV.

<div align="center">
<br>
<sub>Not affiliated with Apple, Amazon or Google. Apple TV is a trademark of Apple Inc.; Fire TV is a trademark of Amazon.com, Inc.; Google TV and Android TV are trademarks of Google LLC.</sub>
</div>
