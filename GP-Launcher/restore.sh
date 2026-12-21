#!/bin/sh
# Puts the TV back to the baseline from ./snapshot.sh.
#   ./restore.sh               re-enable everything debloat.sh disabled, restore tracked settings,
#                              give Home back to Amazon, then run ./verify.sh
#   ./restore.sh <package>     re-enable just one package
#   ./restore.sh --uninstall   all of the above, and uninstall the launcher too
# Only touches what this project changed: packages that were already disabled in the baseline stay disabled.
. "$(cd "$(dirname "$0")" && pwd)/tools/common.sh"
need_baseline

pkg_enable() { printf '%-50s %s\n' "$1" "$(tvsh "pm enable --user 0 $1" | head -1)"; log_change pkg-enabled "$1"; }

if [ -n "$1" ] && [ "$1" != "--uninstall" ]; then pkg_enable "$1"; exit 0; fi

echo "== Packages"
# Everything disabled now that wasn't disabled in the baseline: covers debloat.sh, older upstream
# scripts and manual changes alike.
tvsh "pm list packages -d" | sed 's/^package://' | sort > "$STATE/.disabled-now"
comm -23 "$STATE/.disabled-now" "$BASE/packages-disabled.txt" | while read -r pkg; do pkg_enable "$pkg"; done
rm -f "$STATE/.disabled-now"

# Before the settings: with WRITE_SECURE_SETTINGS, a Glass that stays installed adds itself back to
# enabled_notification_listeners each time it starts (AdbShell.allowListenerOnOldAndroid), so the TV would drift
# from the baseline again. Revoking it first means nothing Glass does can undo the restore. (--uninstall drops it anyway.)
if [ "$1" != "--uninstall" ] && tvsh "dumpsys package $PKG" | grep -q 'WRITE_SECURE_SETTINGS: granted=true'; then
  echo "== Glass: secure-settings access"
  tvsh "pm revoke $PKG android.permission.WRITE_SECURE_SETTINGS"
  echo "   WRITE_SECURE_SETTINGS for $PKG -> revoked"; log_change secure-settings-revoked "$PKG"
fi

echo "== Settings (back to baseline values)"
while read -r ns key value; do
  if [ "$value" = "null" ] || [ -z "$value" ]; then
    tvsh "settings delete $ns $key" >/dev/null; echo "   $ns $key -> (deleted)"
  else
    # values are passed single-quoted: they can hold ':' and '/'
    tvsh "settings put $ns $key '$value'"; echo "   $ns $key -> $value"
  fi
done < "$BASE/tracked-settings.txt"
log_change settings-restored baseline

echo "== Home screen"
HOME_ACT=$(grep '/' "$BASE/home.txt" | tail -1)
[ -n "$HOME_ACT" ] && tvsh "cmd package set-home-activity $HOME_ACT" && echo "   default home -> $HOME_ACT"
tvsh "cmd notification disallow_listener $PKG/$PKG.MediaListener" >/dev/null 2>&1 || true
# Fire OS 6: take back the usage access install.sh gave HomeKeeper (Home then stays on Amazon's launcher)
if tvsh "appops get $PKG GET_USAGE_STATS" | grep -q 'allow'; then
  tvsh "appops set $PKG GET_USAGE_STATS default && appops write-settings"
  echo "   usage access for $PKG -> default"; log_change usage-access-off "$PKG"
fi

if [ "$1" = "--uninstall" ]; then
  echo "== Uninstalling the launcher"
  tvsh "pm uninstall $PKG"; log_change uninstalled "$PKG"
fi

echo
"$DIR/verify.sh"
