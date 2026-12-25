#!/usr/bin/env bash
#
# Plays a real four-player network game between the app on one device and three
# players with no screen on this computer, all taking their own turns, and
# checks that everyone holds exactly the same state after every event.
#
#   scripts/table-test.sh                  the one attached device hosts
#   scripts/table-test.sh SERIAL           the same, naming the device
#   PEER_HOSTS=1 scripts/table-test.sh     this computer hosts, the device joins
#
# What it checks, in order:
#   1. one invite seats all four
#   2. the first EVENTS events (default 240) leave the same hash everywhere
#   3. the app goes to the background for a few seconds in the middle of play
#   4. the same for longer than the app keeps its connection open (AWAY seconds, default 20)
#   5. the app is killed in the middle of play and started again
#   6. a player on this computer is killed in the middle of play and started again
# Along the way the players talk, and everyone has to hear each line exactly
# once, whether they were there or only came back later. Two voice notes go
# round, one of them recorded by the device, and have to arrive byte for byte.
# After each, play has to go on, every state has to match, and the counts of
# repairs, refused messages and failed dice checks have to be zero.
#
# The debug build is installed on the device and its saved game is cleared.
# Set SKIP_BUILD=1 to use what is already built. BUILD=shrunk plays with the
# code as a release has it, which is worth doing whenever a library or
# app/keep.pro changes. ABI=arm64-v8a makes an emulator that can run it use the
# library phones use, not its own.

set -uo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
ADB_BIN=${ADB:-$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")}
BUILD=${BUILD:-debug}
APK="$ROOT/app/build/outputs/apk/$BUILD/app-$BUILD.apk"
PEER="$ROOT/peer/build/install/peer/bin/peer"
PKG=app.ludo.p2p
EVENTS=${EVENTS:-240}
MORE=${MORE:-160}
AWAY=${AWAY:-20}
WORK=$(mktemp -d)
FAILED=0
declare -A PID
export JAVA_OPTS="-Xmx160m"

say()  { printf '%s\n' "$*"; }
pass() { say "  ok    $*"; }
fail() { say "  FAIL  $*"; FAILED=1; }
die()  { say "error: $*"; exit 2; }
trap 'for p in "${PID[@]}"; do kill "$p" 2>/dev/null; done; rm -rf "$WORK"' EXIT

SERIAL=${1:-$(timeout 10 "$ADB_BIN" devices | awk 'NR>1 && $2=="device" {print $1}' | head -1)}
[ -n "$SERIAL" ] || die "no device attached (see: adb devices)"
adb() { timeout 60 "$ADB_BIN" -s "$SERIAL" "$@"; }
adb get-state >/dev/null 2>&1 || die "device $SERIAL is not attached"

# --------------------------------------------------------- the four players

app_start() { adb shell am start -n "$PKG/.MainActivity" "$@" >/dev/null 2>&1; }

# peer_start N ARGS...: its input is a pipe, its key and saved table are files
peer_start() {
    local n=$1; shift
    [ -p "$WORK/in$n" ] || mkfifo "$WORK/in$n"
    eval "exec $((20 + n))<>'$WORK/in$n'"
    "$PEER" "$@" --name "Player$n" --seed "$n" --key-file "$WORK/key$n" < "$WORK/in$n" >> "$WORK/log$n" 2>&1 &
    PID[$n]=$!
}

pull() { adb logcat -d -s LUDO_TEST:I 2>/dev/null | tr -d '\r' | sed -n 's/.*LUDO_TEST: //p' > "$WORK/logapp"; }
log()  { if [ "$1" = app ]; then cat "$WORK/logapp"; else sed -n 's/^LUDO_TEST //p' "$WORK/log$1"; fi; }
# Everything a player was seen to hold, as "seq hash".
held() { log "$1" | sed -n 's/^\(state\|synced\) seq=\([0-9]*\) hash=\(-\{0,1\}[0-9]*\).*/\2 \3/p'; }
now_at() { held "$1" | tail -1; }

EVERYONE="app 1 2 3"

go() {
    FROM=$(now_at app | cut -d' ' -f1)
    TARGET=$1
    app_start --es test go --ei events "$TARGET"
    for n in 1 2 3; do echo "events $TARGET" >&$((20 + n)); done
}

# settled SECONDS: everyone has reached the target and stands at the same place
settled() {
    local end=$((SECONDS + $1)) places
    while [ $SECONDS -lt $end ]; do
        pull
        places=$(for p in $EVERYONE; do now_at "$p"; done | sort -u)
        if [ "$(printf '%s\n' "$places" | wc -l)" = 1 ] && [ -n "$places" ] && { [ "${places%% *}" -ge "$TARGET" ] || log app | tail -3 | grep -q over=true; }; then
            return 0
        fi
        sleep 0.5
    done
    return 1
}

# Wait until the app has taken in a few of the new events.
underway() {
    for _ in $(seq 100); do
        pull
        [ "$(now_at app | cut -d' ' -f1)" -ge $((FROM + 10)) ] && return
        sleep 0.05
    done
}

# Whatever is about to be interrupted has to be still going.
midway() {
    pull
    local at; at=$(now_at app | cut -d' ' -f1)
    if [ "$at" -gt "$FROM" ] && [ "$at" -lt "$TARGET" ]; then
        pass "interrupted at event $at, between $FROM and $TARGET"
    else
        fail "not interrupted in the middle of play: at event $at, between $FROM and $TARGET"
    fi
}

compare() {
    if ! settled 60; then
        fail "$1: play stopped before event $TARGET, or the players stand apart"
        for p in $EVERYONE; do say "          $p at $(now_at "$p")   $(log "$p" | tail -1)"; done
        return
    fi
    # No event number may ever have been seen with two different hashes.
    local split; split=$(for p in $EVERYONE; do held "$p"; done | sort -u | awk '{print $1}' | uniq -d | head -3)
    [ -z "$split" ] || fail "$1: different states at event $split"
    local bad; bad=$(for p in $EVERYONE; do log "$p" | grep '^state ' | grep -v 'repairs=0 refused=0 dice=0' | head -1; log "$p" | grep -E '^(refused=|dice-alarm|error)' | head -1; done)
    [ -z "$bad" ] || { fail "$1: something was repaired, refused or failed"; say "$bad"; }
    [ -n "$split$bad" ] || pass "$1: all four agree on every event, now at event $(now_at app | cut -d' ' -f1)"
}

# heard WORD: each player got the line once. Those started since cannot know it is news.
heard() {
    local end=$((SECONDS + 10)) p n bad
    while :; do
        pull; bad=
        for p in $EVERYONE; do
            n=$(log "$p" | grep -c "^said seat=[0-3] text=$1\$")
            [ "$n" = 1 ] || bad="$bad $p:$n"
        done
        [ -z "$bad" ] && { pass "everyone heard \"$1\" once"; return; }
        [ $SECONDS -lt $end ] || { fail "\"$1\" was heard this many times:$bad"; return; }
        sleep 0.3
    done
}

# noted WHAT: everyone holds the same sounds, one more than before
NOTES=0
noted() {
    NOTES=$((NOTES + 1))
    local end=$((SECONDS + 15)) p all
    while :; do
        pull
        all=$(for p in $EVERYONE; do log "$p" | sed -n 's/^noted //p' | md5sum; done | sort -u | wc -l)
        if [ "$all" = 1 ] && [ "$(log app | grep -c '^noted ')" = "$NOTES" ]; then
            pass "everyone has $1, the same to the byte: $(log app | grep '^noted ' | tail -1 | cut -d' ' -f2-)"
            return
        fi
        [ $SECONDS -lt $end ] || { fail "$1 did not reach everyone"; for p in $EVERYONE; do say "          $p: $(log "$p" | grep -E '^(noted|not said)' | tr '\n' ' ')"; done; return; }
        sleep 0.3
    done
}

# Six seconds of silence in the frames a recorder writes, 64 ms to a frame.
note_file() {
    local n
    for n in $(seq 93); do printf '\xff\xf1\x60\x40\x01\x7f\xfc\x01\x18\x20\x07'; done > "$1"
}

# ------------------------------------------------------------------- set up

if [ -z "${SKIP_BUILD:-}" ]; then
    say "Building"
    (cd "$ROOT" && ./gradlew -q ":app:assemble${BUILD^}" :peer:installDist) || die "build failed"
fi
[ -f "$APK" ] || die "no $BUILD app at $APK"
[ -x "$PEER" ] || die "no terminal player at $PEER"
adb install -r ${ABI:+--abi "$ABI"} "$APK" >/dev/null || die "could not install on $SERIAL"
adb shell pm clear "$PKG" >/dev/null
adb logcat -c
say "Installed the $BUILD build on $SERIAL (${ABI:+$ABI on }$(adb shell getprop ro.product.cpu.abi | tr -d '\r'), Android $(adb shell getprop ro.build.version.release | tr -d '\r'))"

say "1. One invite, four players"
TICKET=
find_ticket() {
    for _ in $(seq 60); do
        [ "$1" = app ] && pull
        TICKET=$(log "$1" | sed -n 's/^ticket=//p' | tail -1)
        [ -n "$TICKET" ] && return
        sleep 0.5
    done
    die "no invite after 30 seconds (is it online?)"
}
if [ -n "${PEER_HOSTS:-}" ]; then
    peer_start 1 host --players 4 --events "$EVENTS"
    find_ticket 1
    app_start --es test join --es ticket "$TICKET" --ei events "$EVENTS" --el seed 9
    HOST_ARGS=(host --players 4)
else
    app_start --es test host --ei players 4 --ei events "$EVENTS" --el seed 9
    find_ticket app
    HOST_ARGS=(join "$TICKET")
    peer_start 1 join "$TICKET" --events "$EVENTS"
fi
peer_start 2 join "$TICKET" --events "$EVENTS"
peer_start 3 join "$TICKET" --events "$EVENTS"

TARGET=$EVENTS
say "2. $EVENTS events"
compare "straight play"
app_start --es test say --es text from-the-app
echo "say from-player-2" >&22
heard from-the-app
heard from-player-2
note_file "$WORK/note.aac"
echo "note $WORK/note.aac" >&21
noted "a note from player 1"
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO
app_start --es test record --ei ms 2500
noted "a note recorded by the app"

say "3. The app in the background for 4 seconds"
before=$(pull; log app | grep -c '^synced')
go $((TARGET + MORE)); underway
adb shell input keyevent KEYCODE_HOME; midway; sleep 4; app_start
compare "after a glance away"
[ "$(log app | grep -c '^synced')" = "$before" ] && pass "the connection stayed up" || fail "the connection dropped during a short stay in the background"

say "4. The app in the background for $AWAY seconds"
go $((TARGET + MORE)); underway
adb shell input keyevent KEYCODE_HOME; midway; sleep "$AWAY"
# With the host away there is no table to speak at, only to come back to.
[ -n "${PEER_HOSTS:-}" ] && { echo "say while-away" >&23; sleep 0.5; }
app_start
compare "after a long time away"
[ -n "${PEER_HOSTS:-}" ] && heard while-away

say "5. The app killed and started again"
go $((TARGET + MORE)); underway
adb shell am force-stop "$PKG"; midway; sleep 1; app_start; sleep 1
go "$TARGET"
compare "after the app was killed"

say "6. Player 1 on this computer killed and started again"
go $((TARGET + MORE)); underway
kill -9 "${PID[1]}"; wait "${PID[1]}" 2>/dev/null; midway
peer_start 1 "${HOST_ARGS[@]}" --events "$TARGET"
compare "after a player was killed"

say
if [ $FAILED -eq 0 ]; then say "PASS"; else say "FAIL"; fi
exit $FAILED
