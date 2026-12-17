#!/system/bin/sh
# Runs before zygote at boot. Never abort boot on failure: apply.sh leaves the
# installed vendor file untouched when anything goes wrong.
MODDIR=${MODDIR:-${0%/*}}
sh "$MODDIR/apply.sh" >>/dev/null 2>&1 || true
