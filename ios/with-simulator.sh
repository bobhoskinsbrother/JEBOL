#!/usr/bin/env bash
set -euo pipefail
name=$1
mode=$2
shift 2
case "$mode" in
    booted|unbooted|shown) ;;
    *)
        echo "with-simulator.sh: expected booted, unbooted or shown, got $mode" >&2
        exit 2
        ;;
esac
runtimes=$(xcrun simctl list runtimes iOS --json)
field() {
    plutil -extract "$1" raw -o - - <<<"$runtimes"
}
runtime_count=$(field runtimes)
if [ "$runtime_count" -eq 0 ]; then
    echo "with-simulator.sh: Xcode has no iOS simulator runtime" >&2
    exit 2
fi
newest_runtime=runtimes.$((runtime_count - 1))
runtime=$(field "$newest_runtime.identifier")
iphone=
type_count=$(field "$newest_runtime.supportedDeviceTypes")
for ((type = 0; type < type_count; type++)); do
    if [ "$(field "$newest_runtime.supportedDeviceTypes.$type.productFamily")" = iPhone ]; then
        iphone=$(field "$newest_runtime.supportedDeviceTypes.$type.identifier")
    fi
done
if [ -z "$iphone" ]; then
    echo "with-simulator.sh: $runtime simulates no iPhone" >&2
    exit 2
fi
if [ "$mode" != unbooted ]; then
    device=$(xcrun simctl list devices | sed -n "s/^ *jebol-$name-kept (\([0-9A-F-]*\)).*/\1/p" | head -n 1)
    if [ -z "$device" ]; then
        device=$(xcrun simctl create "jebol-$name-kept" "$iphone" "$runtime")
    fi
else
    device=$(xcrun simctl create "jebol-$name-$$" "$iphone" "$runtime")
fi
leave_device() {
    if [ "$mode" = shown ]; then
        return
    elif [ "$mode" = booted ]; then
        xcrun simctl shutdown "$device" >/dev/null 2>&1 || true
        rm -rf "${JEBOL_SIMULATOR_ROOT:-/nonexistent}"
    else
        xcrun simctl delete "$device"
    fi
}
trap leave_device EXIT
trap 'exit 143' TERM HUP
trap 'exit 130' INT
if [ "$mode" != unbooted ]; then
    xcrun simctl bootstatus "$device" -b >/dev/null
fi
if [ "$mode" = shown ]; then
    open -b com.apple.dt.Devices
fi
echo "Running JEBOL in a $mode simulator, $iphone on $runtime, $device"
export JEBOL_SIMULATOR_DEVICE=$device
export JEBOL_SIMULATOR_ROOT=$HOME/Library/Developer/CoreSimulator/Devices/$device/data/tmp/jebol-$name
mkdir -p "$JEBOL_SIMULATOR_ROOT"
"$@"
