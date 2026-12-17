#!/usr/bin/env bash
set -euo pipefail
runtime_only=false
if [ "$1" = --runtime-checks ]; then
    runtime_only=true
    runtime_checks=$2
    engine_checks=$3
else
    binary=$1
    tests=$2
    expected_differences=$3
    results=$4
    runtime_checks=$5
    engine_checks=$6
fi
here=$(cd "$(dirname "$0")" && pwd)

runtimes=$(xcrun simctl list runtimes iOS --json)
field() {
    plutil -extract "$1" raw -o - - <<<"$runtimes"
}
runtime_count=$(field runtimes)
if [ "$runtime_count" -eq 0 ]; then
    echo "run-suite-in-simulator.sh: Xcode has no iOS simulator runtime" >&2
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
    echo "run-suite-in-simulator.sh: $runtime simulates no iPhone" >&2
    exit 2
fi
device=$(xcrun simctl create "jebol-suite-$$" "$iphone" "$runtime")
delete_device() {
    xcrun simctl shutdown "$device" >/dev/null 2>&1 || true
    xcrun simctl delete "$device"
}
trap delete_device EXIT
trap 'exit 143' TERM HUP
trap 'exit 130' INT
xcrun simctl bootstatus "$device" -b >/dev/null
echo "Running JEBOL in a new simulator, $iphone on $runtime, $device"

inside=$HOME/Library/Developer/CoreSimulator/Devices/$device/data/tmp/jebol-suite
mkdir -p "$inside/roots"
cp "$runtime_checks" "$inside/gc-bounds"
cp "$engine_checks" "$inside/engine-checks"
if [ "$runtime_only" = true ]; then
    mkdir -p "$inside/engine-root"
    perl -e 'alarm 60; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
        xcrun simctl spawn "$device" "$inside/engine-checks" "$inside/engine-root"
    perl -e 'alarm 60; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
        xcrun simctl spawn "$device" "$inside/gc-bounds"
    exit $?
fi
cp "$binary" "$inside/jebol"
launcher=$inside/spawn
printf '#!/usr/bin/env bash\nexec xcrun simctl spawn %q %q "$@"\n' "$device" "$inside/jebol" > "$launcher"
chmod +x "$launcher"
checks_launcher=$inside/check-gc-bounds
printf '#!/usr/bin/env bash\nexec xcrun simctl spawn %q %q "$@"\n' "$device" "$inside/gc-bounds" > "$checks_launcher"
chmod +x "$checks_launcher"
engine_launcher=$inside/check-engine
printf '#!/usr/bin/env bash\nexec xcrun simctl spawn %q %q "$@"\n' \
    "$device" "$inside/engine-checks" > "$engine_launcher"
chmod +x "$engine_launcher"

JEBOL_NATIVE_SYSTEM_NAME=$(uname -s) JEBOL_SUITE_ROOTS=$inside/roots bash "$here/run-suite.sh" \
    "$launcher" "$tests" "$expected_differences" "$results" "$checks_launcher" "$engine_launcher"
