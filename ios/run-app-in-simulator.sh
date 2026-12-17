#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" app booted bash "$0" "$@"
fi
library=$1
results=$2
rm -rf "$results"
mkdir -p "$results"
perl -e 'alarm 900; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
    xcodebuild -project "$here/app/Jebol.xcodeproj" -scheme Jebol -configuration Debug \
    -sdk iphonesimulator -destination "id=$JEBOL_SIMULATOR_DEVICE" \
    -derivedDataPath "$JEBOL_SIMULATOR_ROOT/DerivedData" \
    -resultBundlePath "$results/Tests.xcresult" \
    -parallel-testing-enabled NO CODE_SIGNING_ALLOWED=NO "JEBOL_NATIVE_LIBRARY=$library" test
