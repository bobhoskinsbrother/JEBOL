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

if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" suite unbooted bash "$0" "$@"
fi
device=$JEBOL_SIMULATOR_DEVICE
inside=$JEBOL_SIMULATOR_ROOT
mkdir -p "$inside/roots"
cp "$runtime_checks" "$inside/gc-bounds"
cp "$engine_checks" "$inside/engine-checks"
if [ "$runtime_only" = true ]; then
    mkdir -p "$inside/engine-root"
    perl -e 'alarm 60; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
        xcrun simctl spawn --standalone "$device" "$inside/engine-checks" "$inside/engine-root"
    perl -e 'alarm 60; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
        xcrun simctl spawn --standalone "$device" "$inside/gc-bounds"
    exit $?
fi
cp "$binary" "$inside/jebol"
launcher=$inside/spawn
printf '#!/usr/bin/env bash\nexec xcrun simctl spawn --standalone %q %q "$@"\n' "$device" "$inside/jebol" > "$launcher"
chmod +x "$launcher"
checks_launcher=$inside/check-gc-bounds
printf '#!/usr/bin/env bash\nexec xcrun simctl spawn --standalone %q %q "$@"\n' "$device" "$inside/gc-bounds" > "$checks_launcher"
chmod +x "$checks_launcher"
engine_launcher=$inside/check-engine
printf '#!/usr/bin/env bash\nexec xcrun simctl spawn --standalone %q %q "$@"\n' \
    "$device" "$inside/engine-checks" > "$engine_launcher"
chmod +x "$engine_launcher"

JEBOL_NATIVE_SYSTEM_NAME=$(uname -s) JEBOL_SUITE_ROOTS=$inside/roots bash "$here/run-suite.sh" \
    "$launcher" "$tests" "$expected_differences" "$results" "$checks_launcher" "$engine_launcher"
