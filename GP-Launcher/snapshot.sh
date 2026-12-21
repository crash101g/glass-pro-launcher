#!/bin/sh
# Records the TV's state so everything this project does can be undone exactly.
#   ./snapshot.sh            first run: writes the baseline (state/baseline/). Never overwritten.
#   ./snapshot.sh <name>     any time later: an extra snapshot in state/<name>/ for comparing (a new name each time)
# Run it BEFORE install.sh or debloat.sh. state/ holds device identifiers: it is git-ignored.
set -e
. "$(cd "$(dirname "$0")" && pwd)/tools/common.sh"

OUT="$BASE"
if [ -n "$1" ]; then
  case "$1" in */*|.*|baseline) echo "Pick another name: '$1' (no '/', no leading '.', not 'baseline')." >&2; exit 1 ;; esac
  OUT="$STATE/$1"
  if [ -e "$OUT" ]; then echo "$OUT already exists: pick another name (snapshots are never overwritten)." >&2; exit 1; fi
elif [ -d "$BASE" ]; then
  echo "Baseline already exists ($BASE): it is never overwritten. Pass a name for an extra snapshot." >&2
  exit 1
fi

# Written to a scratch folder first and moved into place only once every part checks out: if the TV stops
# answering half-way (tvsh's output just comes back empty), no empty or partial snapshot is left behind.
TMP="$OUT.partial.$$"
mkdir -p "$TMP"
trap 'rm -rf "$TMP"' EXIT
fail() { echo "Snapshot FAILED: $1. Is the TV on, at $(cat "$DIR/.tv-ip" 2>/dev/null), with ADB debugging on? Nothing was saved." >&2; exit 1; }

echo "== Snapshot -> $OUT"
[ "$(tvsh 'echo ok')" = ok ] || fail "the TV doesn't answer"
tvsh "getprop ro.build.fingerprint; getprop ro.build.display.id; getprop ro.product.model" > "$TMP/build.txt"
[ -n "$(sed -n 2p "$TMP/build.txt")" ] || fail "no Fire OS version came back"
tvsh "pm list packages" | sed 's/^package://' | sort > "$TMP/packages-all.txt"
grep -qx android "$TMP/packages-all.txt" || fail "the package list came back empty or cut short"
tvsh "pm list packages -d" | sed 's/^package://' | sort > "$TMP/packages-disabled.txt"
for ns in global secure system; do
  tvsh "settings list $ns" | sort > "$TMP/settings-$ns.txt"
  [ -s "$TMP/settings-$ns.txt" ] || fail "the $ns settings came back empty"
done
tvsh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME" > "$TMP/home.txt" || true
# One call for all of them, ending in a marker: no marker = the TV stopped answering part-way. (A value can be
# empty for real: Fire OS sets enabled_accessibility_services to '' when it turns accessibility off.)
# shellcheck disable=SC2016 # the $(settings get ...) is meant to run on the TV, not here
cmds=$(echo "$TRACKED_SETTINGS" | while read -r ns key; do printf 'echo "%s %s $(settings get %s %s)"; ' "$ns" "$key" "$ns" "$key"; done)
tvsh "${cmds}echo END-OF-SNAPSHOT" > "$TMP/tracked.raw"
[ "$(tail -1 "$TMP/tracked.raw")" = END-OF-SNAPSHOT ] || fail "the tracked settings were cut short"
sed '$d' "$TMP/tracked.raw" > "$TMP/tracked-settings.txt" && rm "$TMP/tracked.raw"
[ "$(wc -l < "$TMP/tracked-settings.txt")" -eq "$(echo "$TRACKED_SETTINGS" | grep -c .)" ] || fail "some tracked settings are missing"
# Still answering at the end, so nothing in between was cut off
[ "$(tvsh 'echo ok')" = ok ] || fail "the TV stopped answering"

mv "$TMP" "$OUT"
trap - EXIT
echo "   $(wc -l < "$OUT/packages-all.txt") packages, $(wc -l < "$OUT/packages-disabled.txt") already disabled"
echo "   Fire OS: $(sed -n 2p "$OUT/build.txt")"
echo "Done. Keep a copy of $OUT somewhere safe."
