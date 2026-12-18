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
bundle_on_the_simulators_drive=$JEBOL_SIMULATOR_ROOT/Tests.xcresult
rm -rf "$bundle_on_the_simulators_drive"
status=0
perl -e 'alarm 900; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
    xcodebuild -project "$here/app/Jebol.xcodeproj" -scheme Jebol -configuration Debug \
    -sdk iphonesimulator -destination "id=$JEBOL_SIMULATOR_DEVICE" \
    -derivedDataPath "$JEBOL_SIMULATOR_ROOT/DerivedData" \
    -resultBundlePath "$bundle_on_the_simulators_drive" \
    -parallel-testing-enabled NO CODE_SIGNING_ALLOWED=NO "JEBOL_NATIVE_LIBRARY=$library" test || status=$?
if [ -e "$bundle_on_the_simulators_drive" ]; then
    mv "$bundle_on_the_simulators_drive" "$results/Tests.xcresult"
fi
exit "$status"
