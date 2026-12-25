#!/usr/bin/env bash
set -euo pipefail
runtime_only=false
if [ "$1" = --runtime-checks ]; then
    runtime_only=true
    runtime_checks=$2
    engine_checks=$3
    collecting_often=$4
else
    binary=$1
    tests=$2
    expected_differences=$3
    results=$4
    runtime_checks=$5
    engine_checks=$6
    collecting_often=$7
fi
here=$(cd "$(dirname "$0")" && pwd)

if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" suite unbooted bash "$0" "$@"
fi
device=$JEBOL_SIMULATOR_DEVICE
inside=$JEBOL_SIMULATOR_ROOT
mkdir -p "$inside/roots"

write_launcher() {
    local program=$1 name=$2 launcher=$3
    cp "$program" "$inside/$name"
    printf '#!/usr/bin/env bash\nexec xcrun simctl spawn --standalone %q %q "$@"\n' "$device" "$inside/$name" > "$launcher"
    chmod +x "$launcher"
}

checks_launcher=$inside/check-gc-bounds
engine_launcher=$inside/check-engine
collecting_launcher=$inside/check-collecting-often
write_launcher "$runtime_checks" gc-bounds "$checks_launcher"
write_launcher "$engine_checks" engine-checks "$engine_launcher"
write_launcher "$collecting_often" collecting-often "$collecting_launcher"
if [ "$runtime_only" = true ]; then
    bash "$here/run-runtime-checks.sh" "$checks_launcher" "$engine_launcher" "$collecting_launcher"
    exit $?
fi
launcher=$inside/spawn
write_launcher "$binary" jebol "$launcher"

JEBOL_NATIVE_SYSTEM_NAME=iOS JEBOL_SUITE_ROOTS=$inside/roots bash "$here/run-suite.sh" \
    "$launcher" "$tests" "$expected_differences" "$results" "$checks_launcher" "$engine_launcher" "$collecting_launcher"
