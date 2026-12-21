# Shared helpers for the hardened fork's scripts. Sourced, not run.
# Reversibility model: snapshot.sh records a baseline ONCE (state/baseline/). Every later change
# (debloat.sh, install.sh) is logged to state/changes.log. restore.sh puts back exactly what was
# changed, using the baseline, and verify.sh proves it.
DIR="$(cd "$(dirname "$0")" && pwd)"
TV="$DIR/tools/tv"
STATE="$DIR/state"
BASE="$STATE/baseline"
CHANGES="$STATE/changes.log"
PKG=com.glassprolauncher

# Settings this project (or its README's steps) can touch. restore.sh puts each back to its baseline
# value, or deletes it if the baseline didn't have it. Format: <namespace> <key>
TRACKED_SETTINGS="secure enabled_accessibility_services
secure accessibility_enabled
secure enabled_notification_listeners
secure screensaver_enabled
secure sleep_timeout
secure contextual_screen_off_timeout
system screen_off_timeout
global private_dns_mode
global private_dns_specifier"

# Fire OS update components. Never disabled by debloat.sh, checked by verify.sh.
UPDATE_PACKAGES="com.amazon.device.software.ota
com.amazon.device.software.ota.override
com.amazon.tv.forcedotaupdater.v2
com.amazon.tv.easyupgrade"
# Anything whose name matches this is refused by debloat.sh, even if someone adds it to the list.
NEVER_DISABLE_RE='(ota|update|upgrade|packageinstaller|webview|systemui|gms|firehomestarter|^com\.amazon\.tv\.launcher$|^com\.android\.settings$|^com\.amazon\.tv\.settings)'

tvsh() { "$TV" shell "$1" | tr -d '\r'; }

need_baseline() {
  if [ ! -f "$BASE/packages-disabled.txt" ]; then
    echo "No baseline yet. Run ./snapshot.sh first, with the TV exactly as Amazon shipped it." >&2
    exit 1
  fi
}

log_change() { # log_change <kind> <detail...>
  mkdir -p "$STATE"
  printf '%s\t%s\t%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$1" "$2" >> "$CHANGES"
}
