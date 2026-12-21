#!/bin/sh
# Disables (never uninstalls) the packages in debloat/disable-list.txt.
#   ./debloat.sh             disable the list (needs a baseline from ./snapshot.sh)
#   ./debloat.sh --dry-run   show what would change, touch nothing
# Safe to re-run after a Fire OS update re-enables things. Every package it actually changes is
# logged to state/changes.log so ./restore.sh can put back exactly that and nothing else.
# Refuses anything update-related, so Fire OS updates keep working.
. "$(cd "$(dirname "$0")" && pwd)/tools/common.sh"
DRY=; [ "$1" = "--dry-run" ] && DRY=1
need_baseline

ALL=$(tvsh "pm list packages" | sed 's/^package://')
NOW_OFF=$(tvsh "pm list packages -d" | sed 's/^package://')

grep -v '^\s*#' "$DIR/debloat/disable-list.txt" | grep -v '^\s*$' | while read -r pkg; do
  printf '%-50s ' "$pkg"
  if echo "$pkg" | grep -Eqi "$NEVER_DISABLE_RE" || echo "$UPDATE_PACKAGES" | grep -qx "$pkg"; then
    echo "REFUSED (protected: updates/system)"; continue
  fi
  if ! echo "$ALL" | grep -qx "$pkg"; then echo "not installed"; continue; fi
  if echo "$NOW_OFF" | grep -qx "$pkg"; then echo "already disabled"; continue; fi
  if [ -n "$DRY" ]; then echo "would disable"; continue; fi
  out=$(tvsh "pm disable-user --user 0 $pkg 2>&1")
  case "$out" in
    *"new state: disabled"*) echo "disabled"; log_change pkg-disabled "$pkg" ;;
    *) echo "skipped: $(echo "$out" | head -1)" ;;
  esac
done
[ -n "$DRY" ] || { echo; echo "Undo any time with ./restore.sh"; }
