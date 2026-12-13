#!/usr/bin/env bash
set -euo pipefail

if [ "$(uname -s)" = Darwin ]; then
    sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
else
    sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
fi
case "$(uname -m)" in
arm64 | aarch64) abi=arm64-v8a ;;
*) abi=x86_64 ;;
esac
tablet="jebol-api35-tablet-$abi"
phone="jebol-api37-phone-$abi"
first_port=5584
image="system-images;android-35;google_apis;$abi"
phone_image="system-images;android-37.0;google_apis;$abi"
adb="$sdk/platform-tools/adb"
seconds_a_boot_may_take=420
megabytes_each=1536
count="${2:-1}"
temporary_folder_on_disk="$(cd "$(dirname "$0")" && pwd)/build/emulator-tmp"
export ANDROID_TMP="$temporary_folder_on_disk"

serial_of() {
    echo "emulator-$((first_port - 2 * $1))"
}

avd_of() {
    if [ "$1" = 1 ]; then echo "$phone"; else echo "$tablet"; fi
}

make_avd() {
    if ! "$sdk/cmdline-tools/latest/bin/avdmanager" list avd -c | grep -qx "$1"; then
        echo no | "$sdk/cmdline-tools/latest/bin/avdmanager" create avd -n "$1" -k "$3" -d "$2" --force
    fi
}

booted() {
    [ "$("$adb" -s "$1" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]
}

wait_for_boot() {
    local serial=$1 log=$2 waited=0
    until booted "$serial"; do
        if [ "$waited" -ge "$seconds_a_boot_may_take" ]; then
            echo "$serial did not finish booting in ${seconds_a_boot_may_take}s; its log is $log" >&2
            return 1
        fi
        sleep 2
        waited=$((waited + 2))
    done
    echo "$serial booted"
}

case "${1:-}" in
start)
    make_avd "$tablet" pixel_tablet "$image"
    make_avd "$phone" pixel_7 "$phone_image"
    if ! pgrep -f -- "-avd jebol-" >/dev/null; then
        rm -rf "$temporary_folder_on_disk"
    fi
    mkdir -p "$temporary_folder_on_disk"
    for ((at = 0; at < count; at++)); do
        serial=$(serial_of "$at")
        if booted "$serial"; then
            echo "$serial is already up"
            continue
        fi
        nohup "$sdk/emulator/emulator" -avd "$(avd_of "$at")" -port "$((first_port - 2 * at))" -read-only -no-window \
            -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory "$megabytes_each" \
            -camera-back emulated -camera-front emulated \
            > "$temporary_folder_on_disk/jebol-emulator-$at.log" 2>&1 &
    done
    for ((at = 0; at < count; at++)); do
        wait_for_boot "$(serial_of "$at")" "$temporary_folder_on_disk/jebol-emulator-$at.log"
    done
    ;;
stop)
    for ((at = 0; at < count; at++)); do
        "$adb" -s "$(serial_of "$at")" emu kill >/dev/null 2>&1 || true
    done
    ;;
serials)
    for ((at = 0; at < count; at++)); do
        serial_of "$at"
    done
    ;;
*)
    echo "usage: android/emulator.sh start|stop|serials [N]" >&2
    exit 2
    ;;
esac
