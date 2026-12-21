#!/bin/sh
# Records the TV's state so everything this project does can be undone exactly.
#   ./snapshot.sh            first run: writes the baseline (state/baseline/). Never overwritten.
#   ./snapshot.sh <name>     any time later: an extra snapshot in state/<name>/ for comparing
# Run it BEFORE install.sh or debloat.sh. state/ holds device identifiers: it is git-ignored.
set -e
. "$(cd "$(dirname "$0")" && pwd)/tools/common.sh"

OUT="$BASE"
if [ -n "$1" ]; then OUT="$STATE/$1"; elif [ -d "$BASE" ]; then
  echo "Baseline already exists ($BASE): it is never overwritten. Pass a name for an extra snapshot." >&2
  exit 1
fi
mkdir -p "$OUT"
echo "== Snapshot -> $OUT"
tvsh "getprop ro.build.fingerprint; getprop ro.build.display.id; getprop ro.product.model" > "$OUT/build.txt"
tvsh "pm list packages" | sed 's/^package://' | sort > "$OUT/packages-all.txt"
tvsh "pm list packages -d" | sed 's/^package://' | sort > "$OUT/packages-disabled.txt"
for ns in global secure system; do tvsh "settings list $ns" | sort > "$OUT/settings-$ns.txt"; done
tvsh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME" > "$OUT/home.txt" || true
echo "$TRACKED_SETTINGS" | while read -r ns key; do
  printf '%s %s %s\n' "$ns" "$key" "$(tvsh "settings get $ns $key")"
done > "$OUT/tracked-settings.txt"
echo "   $(wc -l < "$OUT/packages-all.txt") packages, $(wc -l < "$OUT/packages-disabled.txt") already disabled"
echo "   Fire OS: $(sed -n 2p "$OUT/build.txt")"
echo "Done. Keep a copy of $OUT somewhere safe."
