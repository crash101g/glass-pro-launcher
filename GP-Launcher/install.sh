#!/bin/sh
# Build the Glass launcher from source, install it on the Fire TV and make it the home screen.
#   ./install.sh             build + install + set as default home + disable Amazon launcher
#   ./install.sh --no-home   build + install + open it, leave the default home alone
# Needs: JDK 17+, Android SDK (sdk.dir in launcher/local.properties), Python venv in .venv
# (see README). TV address: .tv-ip file or TV_IP env var.
set -e
HOME_MODE=1
for arg in "$@"; do
  case "$arg" in
    --no-home) HOME_MODE= ;;
    *) echo "Unknown option: $arg"; exit 1 ;;
  esac
done
DIR="$(cd "$(dirname "$0")" && pwd)"
TV="$DIR/tools/tv"
PKG=com.glassprolauncher
APK="$DIR/launcher/app/build/outputs/apk/debug/app-debug.apk"

echo "== Building"
(cd "$DIR/launcher" && ./gradlew -q assembleDebug)

echo "== Pushing APK (base64 chunks, md5 verified)"
"$TV" push "$APK" /data/local/tmp/glass.apk

echo "== Installing"
OUT=$("$TV" shell "pm install -r -g /data/local/tmp/glass.apk" 2>&1) || true
echo "$OUT"
case "$OUT" in
  *Success*) ;;
  *INSTALL_FAILED_UPDATE_INCOMPATIBLE*)
    echo "The Glass on the TV is signed with a different key (for example the glass.apk release)."
    echo "Uninstall it first ($TV shell 'pm uninstall $PKG'; its settings start fresh), then run this again."
    exit 1 ;;
  *) echo "Install failed."; exit 1 ;;
esac
"$TV" shell "rm /data/local/tmp/glass.apk"
# Android 11 only shows the Wi-Fi name to apps with location permission (-g grants it, this makes sure)
"$TV" shell "pm grant $PKG android.permission.ACCESS_FINE_LOCATION" || true

if [ -n "$HOME_MODE" ]; then
  echo "== Setting default home"
  "$TV" shell "cmd package set-home-activity $PKG/.HomeActivity"
  # One pm command per shell call: chained pm commands can silently stop after the first.
  # Fire OS 8 refuses this ("protected package"); the accessibility service below covers it.
  if "$TV" shell "pm disable-user --user 0 com.amazon.tv.launcher 2>&1" | grep -q "new state: disabled"; then
    echo "Amazon launcher disabled"
  else
    echo "Amazon launcher is protected on this Fire OS build (expected); using the Home redirect"
  fi

  echo "== Enabling the Home button redirect (accessibility service)"
  # Android 13+ blocks accessibility for sideloaded apps until restricted settings are allowed
  "$TV" shell "[ \"\$(getprop ro.build.version.sdk)\" -lt 33 ] || appops set $PKG ACCESS_RESTRICTED_SETTINGS allow"
  SVC="$PKG/$PKG.HomeButtonService"
  CUR=$("$TV" shell "settings get secure enabled_accessibility_services" | tr -d '\r\n')
  case "$CUR" in
    *"$SVC"*) ;;
    null|"") "$TV" shell "settings put secure enabled_accessibility_services $SVC" ;;
    *) "$TV" shell "settings put secure enabled_accessibility_services '$CUR:$SVC'" ;;
  esac
  "$TV" shell "settings put secure accessibility_enabled 1"
  # Lets Glass switch the service back on by itself when Fire OS kills Glass (WebView updates do)
  "$TV" shell "pm grant $PKG android.permission.WRITE_SECURE_SETTINGS"
fi

"$TV" shell "am start -n $PKG/.HomeActivity" >/dev/null
echo "Done."
