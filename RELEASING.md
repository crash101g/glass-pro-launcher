# Building and installing a new version

Glass Pro Launcher checks GitHub Releases for updates automatically (`Updater.java`), and new versions can also be built locally here and installed on the TV over adb.

## The signing key

Every build is signed with `GP-Launcher/launcher/keystore/glass.keystore` (it is this computer's original Android
debug key, the one the Glass on the TV was first installed with). Android only installs a new version over the old one
when both are signed with the same key, so:

- **Keep a backup of `glass.keystore`** somewhere other than this folder (a USB stick, a password manager). It is kept
  out of git on purpose.
- If it's lost, the next install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` and Glass has to be uninstalled first,
  which resets the dock, hidden apps and the permissions granted over adb.
- Its passwords are Android's standard debug ones (`android` / `androiddebugkey` / `android`); what protects it is the
  file itself.

Without the file, `gradlew` stops with an error instead of signing with some other key.

## Building

```powershell
cd GP-Launcher\launcher
.\gradlew.bat assembleDebug
```

- Gradle needs JDK 17 to 21 (Android Studio's bundled JDK 25 can't run Gradle 8.14): set `JAVA_HOME`, or
  `org.gradle.java.home` in your own `%USERPROFILE%\.gradle\gradle.properties`.
- `local.properties` points at the Android SDK (`%LOCALAPPDATA%\Android\Sdk`).
- The APK lands in `app\build\outputs\apk\debug\app-debug.apk` (about 2.9 MB).
- For a GitHub release, build `.\gradlew.bat clean assembleRelease` instead: R8 drops unused code and resources, so
  `app\build\outputs\apk\release\app-release.apk` is about 927 KB. Same key, so it installs over a debug build and back.
  Keep the `clean`: an incremental build rewrites the APK in place and can leave the space of removed files in it
  (a build after the koi pond lost its website files was still 1.66 MB; clean, 1.12 MB).

## Installing on the TV

```powershell
adb connect 192.168.1.50:5555
adb -s 192.168.1.50:5555 install -r GP-Launcher\launcher\app\build\outputs\apk\debug\app-debug.apk
```

`-r` replaces the installed Glass and keeps its settings and permissions, so nothing needs to be granted again.

## A new version

1. Bump the version in `GP-Launcher/launcher/app/build.gradle`: `versionCode` up by 1, `versionName` following
   [semantic versioning](https://semver.org) (`1.4.0` for new features, `1.3.1` for fixes).
2. Add a `## <version without a last ".0"> · <YYYY-MM-DD>` section at the top of [CHANGELOG.md](CHANGELOG.md).
3. Build, install, and commit.

## Notes

- The `release` build type sets `debuggable false` for public GitHub Releases (blocking `run-as` over ADB and allowing full R8 optimization). Use the `debug` build (`assembleDebug`, signed with the same `glass.keystore`) when running `configure.sh` locally with `run-as`.
