#!/bin/sh
# Build the Glass launcher from source, install it on the Fire TV and make it the home screen.
#   ./install.sh             build + install + Home redirect (Amazon launcher is never disabled)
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
. "$(cd "$(dirname "$0")" && pwd)/tools/common.sh"

# Hardened fork: a baseline must exist before anything on the TV changes, so ./restore.sh can undo it all
if [ ! -f "$BASE/packages-disabled.txt" ]; then
  echo "== No baseline yet: taking one now (state/baseline/)"
  "$DIR/snapshot.sh"
fi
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
log_change installed "$PKG"
# Hardened fork: no location grant (the manifest no longer asks for it).
# Now Playing: notification access (the in-app adb setup that used to do this is turned off)
"$TV" shell "cmd notification allow_listener $PKG/$PKG.MediaListener" || true

if [ -n "$HOME_MODE" ]; then
  echo "== Setting default home"
  "$TV" shell "cmd package set-home-activity $PKG/.HomeActivity"
  # Hardened fork: Amazon's launcher is never disabled (it hosts parts of the update and settings UI);
  # the accessibility service below redirects Home instead.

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
  log_change home-redirect-on "$PKG"

  # Fire OS 6 (Android 7.1) never binds the Home button service. HomeKeeper brings Glass back after Home instead,
  # which needs usage access (sees which app is in front; nothing leaves the TV). write-settings: 7.1 keeps app-op
  # changes in memory for 30 minutes, so a power cut would lose it. Undone by ./restore.sh.
  if [ "$(tvsh 'getprop ro.build.version.sdk')" -le 25 ]; then
    echo "== Fire OS 6: usage access for HomeKeeper (Home brings Glass back)"
    "$TV" shell "appops set $PKG GET_USAGE_STATS allow && appops write-settings"
    log_change usage-access-on "$PKG"
  fi
fi

"$TV" shell "am start -n $PKG/.HomeActivity" >/dev/null
echo "Done."
