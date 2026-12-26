#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
checkout=$PWD
example=$checkout/examples/an-app-of-ones-own
identity=dev.jebol.example.notes

package() {
    "$checkout/gradlew" -q publishJebol
    "$checkout/gradlew" -q -p "$checkout/tools" publishDevtools
    (cd "$example" && "$checkout/gradlew" -q "$@")
}

on_linux() {
    package packageDeb
    local unpacked=$checkout/build/camera-by-hand
    rm -rf "$unpacked"
    mkdir -p "$unpacked"
    dpkg-deb -x "$example"/build/jebol/linux/package/*.deb "$unpacked"
    echo "Notes is open; close its window to finish."
    "$unpacked/opt/$identity/bin/notes"
}

on_mac() {
    package packageMac
    local installed=$HOME/Applications/Notes.app
    rm -rf "$installed"
    mkdir -p "$HOME/Applications"
    ditto "$example/build/jebol/macos/package/Notes.app" "$installed"
    open -n "$installed"
    echo "Notes is open from $installed. The first Start asks for the camera; to be asked again: tccutil reset Camera $identity"
}

on_the_web() {
    package packageWeb
    local address=http://localhost:8123/
    echo "Serving the web build at $address; press Ctrl-C to stop."
    if command -v xdg-open >/dev/null; then xdg-open "$address"; else open "$address"; fi
    python3 -m http.server 8123 --bind 127.0.0.1 --directory "$example/build/jebol/web/site"
}

on_a_phone() {
    local sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
    for candidate in "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
        [ -z "$sdk" ] && [ -d "$candidate" ] && sdk=$candidate
    done
    [ -n "$sdk" ] || { echo "no Android SDK found; scripts/setup-machine.sh installs one" >&2; exit 1; }
    local adb=("$sdk/platform-tools/adb")
    [ -n "${1:-}" ] && adb+=(-s "$1")
    package packageAndroid
    "${adb[@]}" install -r "$example"/build/jebol/android/package/*-debug.apk
    "${adb[@]}" shell monkey -p "$identity" -c android.intent.category.LAUNCHER 1 >/dev/null
    echo "Notes is open on the phone. The first Start asks for the camera; to be asked again: adb shell pm revoke $identity android.permission.CAMERA"
}

case "${1:-}" in
    --web) on_the_web ;;
    --android) on_a_phone "${2:-}" ;;
    "") if [ "$(uname -s)" = Darwin ]; then on_mac; else on_linux; fi ;;
    *) echo "unknown switch $1; usage: scripts/camera-by-hand.sh [--web | --android [serial]]" >&2; exit 2 ;;
esac
