#!/usr/bin/env bash
#
# Photographs the app in every state worth looking at and puts the pictures
# side by side on one sheet.
#
#   scripts/look.sh OUT_DIR                    every state, on the attached device
#   scripts/look.sh OUT_DIR mid capture win    only these
#
# A name may ask for other conditions: mid@small is a 360 x 640 dp screen,
# mid@text130 and mid@text200 are larger text, mid@tablet a tablet on its side.
#
# Needs ImageMagick. SERIAL picks a device, BUILD=shrunk uses the code as a
# release has it, SKIP_BUILD=1 uses what is already built, KEEP=1 leaves the
# app installed. Whatever is changed on the device is put back, and the app
# that was in front comes back to it.

set -uo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
ADB_BIN=${ADB:-$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")}
PKG=app.ludo.p2p
BUILD=${BUILD:-debug}
OUT=${1:?where to put the pictures}; shift
STATES=("$@")
[ $# -gt 0 ] || STATES=(home count name join howto lobbyhost lobbyguest pass2 pass4 mid myroll theirs two crowd safe capture nearly names away faces bubble notes chat win lesson lessonlines joining refused dicefail ask settings update updating updatefail
    lesson@small lessonlines@small mid@small pass4@small mid@text130 names@text200 mid@tablet home@small home@tablet howto@text130 lobbyhost@small)
SERIAL=${SERIAL:-$(timeout 10 "$ADB_BIN" devices | awk 'NR>1 && $2=="device" {print $1}' | head -1)}
[ -n "$SERIAL" ] || { echo "no device attached"; exit 2; }
adb() { timeout 40 "$ADB_BIN" -s "$SERIAL" "$@"; }
mkdir -p "$OUT"

[ -n "${SKIP_BUILD:-}" ] || (cd "$ROOT" && ./gradlew -q ":app:assemble${BUILD^}") || exit 2
FRONT=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity | sed 's/.* u0 \([^ ]*\) .*/\1/')
SCALE=$(adb shell settings get system font_scale | tr -d '\r')
plain() { adb shell "wm size reset; wm density reset; settings put system font_scale ${SCALE/null/1.0}"; NOW=; }
back() {
    plain
    [ -n "${KEEP:-}" ] || adb uninstall $PKG >/dev/null
    case $FRONT in ""|$PKG/*) ;; *) adb shell am start -n "$FRONT" >/dev/null 2>&1 ;; esac
}
trap back EXIT
adb install -r "$ROOT/app/build/outputs/apk/$BUILD/app-$BUILD.apk" >/dev/null || exit 2
NOW= FRESH=1

for s in "${STATES[@]}"; do
    state=${s%@*}; want=; [ "$state" = "$s" ] || want=${s#*@}
    if [ "$want" != "$NOW" ]; then
        plain
        case $want in
            small) adb shell "wm size 720x1280; wm density 320" ;;
            tablet) adb shell "wm size 2000x1250; wm density 240" ;;
            text*) adb shell "settings put system font_scale $(awk "BEGIN{print ${want#text}/100}")" ;;
        esac
        NOW=$want; FRESH=1; sleep 1
    fi
    # Dialogs outlive the state they were opened in, so those start clean too.
    case $state in home|count|name) FRESH=1 ;; esac
    [ -z "$FRESH" ] || adb shell am force-stop $PKG
    adb shell am start -n $PKG/.MainActivity --es show "${state/ask/mid}" >/dev/null 2>&1
    [ -z "$FRESH" ] || sleep 1.8
    FRESH=; case $state in count|name) FRESH=1 ;; esac
    case $state in count|chat|ask) sleep 1; adb shell "uiautomator dump /sdcard/look.xml >/dev/null; cat /sdcard/look.xml; rm /sdcard/look.xml" | tr '>' '\n' |
            grep -E "=\"$(case $state in count) echo 'Pass and play' ;; ask) echo Leave ;; *) echo Chat ;; esac)" | grep -o 'bounds="[^"]*"' | tail -1 | grep -o '[0-9]*' | paste -sd' ' |
            awk '{print int(($1+$3)/2), int(($2+$4)/2)}' | { read -r x y && adb shell input tap "$x" "$y"; } ;; esac
    sleep "$(case $state in faces|bubble|notes) echo "${SOON:-2.3}" ;; chat) echo 3 ;; *) echo "${WAIT:-3}" ;; esac)"
    adb exec-out screencap -p > "$OUT/$s.png"
done
[ "$(adb logcat -d -s AndroidRuntime:E | grep -c "$PKG")" = 0 ] || echo "the app crashed: see adb logcat -s AndroidRuntime"
magick montage -label '%t' $(for s in "${STATES[@]}"; do printf '%s ' "$OUT/$s.png"; done) -tile 7x -geometry 360x800+8+8 -background '#808080' -pointsize 22 "$OUT/sheet.png"
echo "$OUT/sheet.png"
