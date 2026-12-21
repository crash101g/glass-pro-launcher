#!/bin/sh
# Read-only health check. Changes nothing on the TV.
#   1. Fire OS update components are enabled (updates will keep working)
#   2. What differs from the baseline: packages disabled/removed, tracked settings, default home
# Exit code 0 = updates OK and no differences; 1 = updates at risk; 2 = differences from baseline.
. "$(cd "$(dirname "$0")" && pwd)/tools/common.sh"
need_baseline
rc=0

echo "== Fire OS updates"
ALL=$(tvsh "pm list packages" | sed 's/^package://')
OFF=$(tvsh "pm list packages -d" | sed 's/^package://')
echo "$UPDATE_PACKAGES" | while read -r p; do
  if ! echo "$ALL" | grep -qx "$p"; then printf '   %-45s not on this model\n' "$p"
  elif echo "$OFF" | grep -qx "$p"; then printf '   %-45s DISABLED  <-- run: ./restore.sh %s\n' "$p" "$p"; echo x >> "$STATE/.upd-bad"
  else printf '   %-45s enabled\n' "$p"; fi
done
[ -f "$STATE/.upd-bad" ] && { rm -f "$STATE/.upd-bad"; rc=1; echo "   UPDATES AT RISK"; } || echo "   OK"
echo "   Fire OS now: $(tvsh 'getprop ro.build.display.id')   (baseline: $(sed -n 2p "$BASE/build.txt"))"

echo "== Differences from baseline"
d=0
echo "$OFF" | sort > "$STATE/.off"; echo "$ALL" | sort > "$STATE/.all"
x=$(comm -23 "$STATE/.off" "$BASE/packages-disabled.txt"); [ -n "$x" ] && { echo "   disabled since baseline:"; echo "$x" | sed 's/^/     /'; d=1; }
x=$(comm -13 "$STATE/.all" "$BASE/packages-all.txt"); [ -n "$x" ] && { echo "   missing since baseline (uninstalled):"; echo "$x" | sed 's/^/     /'; d=1; }
x=$(comm -23 "$STATE/.all" "$BASE/packages-all.txt"); [ -n "$x" ] && echo "   installed since baseline (info only):" && echo "$x" | sed 's/^/     /'
rm -f "$STATE/.off" "$STATE/.all"
while read -r ns key value; do
  now=$(tvsh "settings get $ns $key")
  [ "$now" = "$value" ] || { echo "   setting $ns $key: baseline '$value', now '$now'"; d=1; }
done < "$BASE/tracked-settings.txt"
home_now=$(tvsh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME" | grep '/' | tail -1)
home_base=$(grep '/' "$BASE/home.txt" | tail -1)
[ "$home_now" = "$home_base" ] || { echo "   default home: baseline '$home_base', now '$home_now'"; d=1; }
# Fire OS 6: usage access for HomeKeeper (install.sh); ./restore.sh takes it back
tvsh "appops get $PKG GET_USAGE_STATS" | grep -q 'allow' && { echo "   usage access: $PKG allowed (Home brings Glass back)"; d=1; }
# install.sh grants it for the Home redirect; ./restore.sh revokes it (Glass would otherwise re-add itself to settings)
tvsh "dumpsys package $PKG" | grep -q 'WRITE_SECURE_SETTINGS: granted=true' && { echo "   secure-settings access: $PKG granted (Home redirect)"; d=1; }
if [ $d = 0 ]; then echo "   none: the TV matches the baseline"; elif [ $rc = 0 ]; then rc=2; fi
exit $rc
