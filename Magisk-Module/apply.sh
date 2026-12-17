#!/system/bin/sh
# Lunaris Dolby dax selector.
#
# Safety contract:
#  * The only file ever replaced is /vendor/etc/dolby/dax-default.xml, via a
#    bind mount. audio_effects.xml and every DAP library are left alone.
#  * Payloads are validated against known SHA-256 values before mounting.
#  * On any error the mount is removed, exposing the original vendor file.

MODDIR=${MODDIR:-${0%/*}}
[ -d "$MODDIR/dax" ] || MODDIR=$(pwd)
STATE_DIR=/data/adb/lunaris-dolby
TARGET=/vendor/etc/dolby/dax-default.xml
CHOICE_FILE=/data/media/0/Android/data/dolby.lunaris.pandeyji/files/dax-choice.conf
LEGACY_CHOICE_FILE=/data/media/0/Android/data/org.lunaris.dolby/files/dax-choice.conf
if [ ! -f "$CHOICE_FILE" ] && [ -f "$LEGACY_CHOICE_FILE" ]; then
    CHOICE_FILE=$LEGACY_CHOICE_FILE
fi
LOG=$STATE_DIR/apply.log
ACTIVE=$STATE_DIR/dax-active.xml
STOCK_HASH=eb91b9c0cd38250773c4a1d080c3d749fb2e295d22fe430e741f338cc8178860
GOLDEN_HASH=8b0dbc230c56099bd0e4b04bd375b30aaf704c9ffd565ebae05ccb46718b6270

mkdir -p "$STATE_DIR" 2>/dev/null
if [ -f "$LOG" ] && [ "$(wc -c < "$LOG" 2>/dev/null)" -gt 65536 ]; then
    mv -f "$LOG" "$LOG.old"
fi

say() {
    echo "$(date '+%Y-%m-%d %H:%M:%S' 2>/dev/null) $*" >>"$LOG"
}

fail() {
    say "ERROR: $*"
    echo "ERROR: $*"
    exit 1
}

hash_file() {
    sha256sum "$1" 2>/dev/null | awk '{print $1}'
}

is_mounted() {
    grep -qF " $TARGET " /proc/mounts 2>/dev/null
}

unmount_active() {
    if is_mounted; then
        umount "$TARGET" || return 1
        say "unmounted previous dax bind mount"
    fi
    return 0
}

CHOICE=device
if [ -f "$CHOICE_FILE" ]; then
    parsed=$(grep -m1 '^choice=' "$CHOICE_FILE" 2>/dev/null | cut -d= -f2 | tr -d ' \r')
    case "$parsed" in
        device|golden|stock_a14) CHOICE=$parsed ;;
        *) say "ignoring unknown choice '$parsed'" ;;
    esac
fi

say "start: choice=$CHOICE args=$*"

if [ ! -f "$TARGET" ]; then
    fail "$TARGET does not exist; refusing to create it"
fi

if [ "$CHOICE" = "device" ]; then
    unmount_active || fail "could not remove the previous dax bind mount"
    say "device stock selected; no override active"
    exit 0
fi

if [ "$CHOICE" = "golden" ]; then
    SRC=$MODDIR/dax/golden.xml
    EXPECTED=$GOLDEN_HASH
else
    SRC=$MODDIR/dax/stock_a14.xml
    EXPECTED=$STOCK_HASH
fi

[ -f "$SRC" ] || fail "payload missing: $SRC"
SRC_HASH=$(hash_file "$SRC")
[ "$SRC_HASH" = "$EXPECTED" ] || fail "payload hash mismatch: got '$SRC_HASH' expected '$EXPECTED'"

# Keep the active copy outside /vendor, then label it like a vendor config so
# the 32-bit Dolby HAL can read it through the bind mount.
cp -f "$SRC" "$ACTIVE.new" || fail "could not copy payload"
ACTIVE_HASH=$(hash_file "$ACTIVE.new")
[ "$ACTIVE_HASH" = "$EXPECTED" ] || fail "active copy hash mismatch"
chown 0:2000 "$ACTIVE.new" || fail "chown failed"
chmod 0644 "$ACTIVE.new" || fail "chmod failed"
TARGET_CTX=$(ls -Z "$TARGET" 2>/dev/null | awk '{print $1}')
case "$TARGET_CTX" in
    u:object_r:*) ;;
    *) TARGET_CTX=u:object_r:vendor_configs_file:s0 ;;
esac
if ! chcon "$TARGET_CTX" "$ACTIVE.new" 2>/dev/null; then
    if [ "$(cat /sys/fs/selinux/enforce 2>/dev/null)" = "1" ]; then
        fail "could not apply SELinux context $TARGET_CTX under enforcing SELinux"
    fi
    say "warning: chcon failed while SELinux is permissive"
fi
mv -f "$ACTIVE.new" "$ACTIVE" || fail "could not activate payload"

unmount_active || fail "could not remove the previous dax bind mount"
mount -o bind "$ACTIVE" "$TARGET" || fail "bind mount failed"
POST_HASH=$(hash_file "$TARGET")
if [ "$POST_HASH" != "$EXPECTED" ]; then
    umount "$TARGET" 2>/dev/null
    fail "post-mount verification failed: got '$POST_HASH'"
fi

say "success: $CHOICE mounted (${POST_HASH})"
exit 0
