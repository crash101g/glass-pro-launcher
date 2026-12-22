# Hardened fork (crash101g)

A security-reviewed fork of [kennethlo321/glass-pro-launcher](https://github.com/kennethlo321/glass-pro-launcher)
for one Fire TV Stick, maintained by one person. Three rules:

1. **Nothing on the network can run code on the TV.** No in-app adb, no phone-page shell, no APK installs from the app.
2. **Everything is reversible.** A baseline is recorded before the first change; `restore.sh` returns the TV to it and `verify.sh` proves it.
3. **Fire OS updates always work.** Update components are never disabled and are checked on every `verify.sh`.

What changed and why: [SECURITY-AUDIT.md](SECURITY-AUDIT.md). All feature switches: `Hardening.java`.

## One-time setup (Pop!_OS / Linux)

```sh
sudo apt install openjdk-17-jdk adb python3-venv     # Android SDK: install command-line tools or Android Studio
cd GP-Launcher
python3 -m venv .venv && .venv/bin/pip install adb-shell
echo "sdk.dir=$HOME/Android/Sdk" > launcher/local.properties
echo 192.168.x.x > .tv-ip                             # Fire TV: Settings › My Fire TV › About › Network
# Your own signing key. Back it up (password manager / USB stick); never commit it.
mkdir -p launcher/keystore && keytool -genkeypair -keystore launcher/keystore/glass.keystore \
  -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=crash101g"
```

On the TV: Settings › My Fire TV › Developer Options › **ADB Debugging: On**. Accept the prompt for your PC the first time.

## Install, step by step

| Step | Command | Changes the TV? |
|---|---|---|
| 1. Baseline (do this first, with the TV untouched) | `./snapshot.sh` | No |
| 2. Optional: see what debloat would do | `./debloat.sh --dry-run` | No |
| 3. Install the launcher | `./install.sh` | Yes, logged |
| 4. Optional: debloat (30 packages, disabled not removed) | `./debloat.sh` | Yes, logged |
| 5. Check | `./verify.sh` | No |

Back up `GP-Launcher/state/baseline/` somewhere safe: it's what makes restore exact.

## Undo

```sh
./restore.sh               # everything back to baseline: packages, settings, Amazon's home screen
./restore.sh --uninstall   # same, and uninstall the launcher
./restore.sh <package>     # re-enable one package
./verify.sh                # exit 0 = matches baseline and updates OK
```

Last resort: Settings › My Fire TV › Reset to Factory Defaults. Nothing was uninstalled, so this always fully restores the stick.

Also, after any upstream-app use: Developer Options › **Revoke USB debugging authorizations**, and turn ADB Debugging off when you're done working on the TV.

## After a Fire OS update

Updates install as normal. Afterwards:

```sh
./verify.sh          # updates OK? anything Fire OS re-enabled shows up here
./debloat.sh         # re-applies only what's needed; already-disabled packages are skipped
```

If the Home button lands on Amazon's home, re-run `./install.sh` (it re-grants the accessibility service).

## Updating the launcher

There's no in-app updater by design. To update: `git pull`, read the diff, then `./install.sh`. Same key = keeps your settings.

**Fire OS 6 (Fire TV Stick 4K 1st gen, AFTMM) notes**

- Amazon's launcher shows a sideloaded app by its square `android:icon`, centred with grey bars either side (every
  sideloaded app looks like that there; the 16:9 banner isn't used). The icon is drawn by `GP-Launcher/tools/draw_icon.py`.
- **Amazon's launcher keeps the first tile picture it saw for each sideloaded app, by package name.** Updates and
  uninstall + reinstall don't replace it (tested 2026-12-21: Glass's tile still showed the squeezed 16:9 banner from
  its first install, when `android:icon` was the banner, even with a build that had no banner at all). So a new icon
  for Glass, or any sideloaded app (e.g. WyzeCam), won't show on Amazon's home by itself, and changing the manifest
  doesn't help. adb can't clear it either: `pm trim-caches` needs `CLEAR_APP_CACHE`, and Fire OS 6 refuses component
  enable/disable from the shell.
  - Clear cache isn't available: Fire OS 6's Settings › Applications › Manage Installed Applications doesn't list
    Amazon's home app (`com.amazon.tv.launcher`), and its Show filter offers only All Applications / Internal Only
    (checked 2026-12-21).
  - The only remaining option is clearing its data (`pm clear com.amazon.tv.launcher`). That resets Amazon's home
    layout (pinned apps and their order), and it isn't certain to fix the tile. Ask first. Never uninstall or
    disable Amazon's home app.
  - An in-place update (`pm install -r`, path `-1` to `-2`) has also left Glass's tile as a grey broken image; a fresh
    install brings the saved picture back, but still the saved one. Fresh install: `tools/tv shell 'pm uninstall
    com.glassprolauncher'`, then `./install.sh`; Glass's settings reset (dock, order and hidden apps fall back to the
    built-in defaults; set the screensaver again).
- Home: Fire OS 6 never binds the Home button service, so `install.sh` gives Glass usage access (`GET_USAGE_STATS`)
  instead. Glass's HomeKeeper then brings Glass back whenever Amazon's home comes up (after Home, and at boot); Amazon's
  home may flash for a split second first. `./restore.sh` takes the access back; `verify.sh` lists it while it's on.
  Fire OS NS6711 hides the Home press itself from Glass (it needs `com.amazon.permission.ENABLE_KEYGUARD_FLAGS`), so
  a visit from the Amazon Home Launcher tile ends when Amazon's home comes up a second time or Glass is opened again.
- Settings › Home Button chooses where Home goes: Glass Pro Launcher (default) or Amazon's home. With Amazon's home
  chosen, Glass doesn't open by itself after Home, app exits or a restart; open it from Amazon's apps.

## Pulling in upstream changes

```sh
git remote add upstream https://github.com/kennethlo321/glass-pro-launcher   # once
git fetch upstream && git log --oneline hardened..upstream/main                 # what's new
git merge upstream/main                                                          # conflicts are usually in the gated methods
```

Review checklist before installing a merge (CI checks the starred ones automatically):

- ★ `AndroidManifest.xml`: no `REQUEST_INSTALL_PACKAGES`, `ACCESS_FINE_LOCATION`, `AdbVpnService`, `AdbTlsRepairReceiver`; no new permissions you haven't read.
- ★ `Hardening.java`: every flag still `false`; `HardeningTest` passes.
- ★ `debloat/disable-list.txt`: nothing matching ota/update/upgrade.
- ★ No new hard-coded URLs in `app/src/main/java` (CI fails and lists them).
- New `/api/...` routes in `WebApi.route`: anything that runs commands or installs must go through `blocked()`.
- New `pm`/`settings`/`appops` commands in scripts or `AdbShell.buildSetupScript`: add any new setting to `TRACKED_SETTINGS` in `tools/common.sh` so restore covers it.
- `gradle/wrapper/gradle-wrapper.jar` changed? CI's wrapper validation must pass.

Dependabot opens monthly PRs for Gradle dependencies and GitHub Actions.

## Licence

Personal use. `GP-Launcher/` is MIT (Fire TV Glass, ivantrj); the koi pond is PolyForm Noncommercial; upstream's own
additions have no stated licence. See SECURITY-AUDIT.md.
