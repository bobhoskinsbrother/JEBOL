#!/usr/bin/env bash
set -euo pipefail

project="$1"
simulator_library="$2"
device_library="$3"
out="$4"

archives="$(dirname "$out")/archives"
rm -rf "$archives" "$out"
mkdir -p "$archives"

archive() {
    local destination="$1" library="$2" named="$3"
    xcodebuild archive -project "$project" -scheme JebolRuntime -configuration Release \
        -destination "$destination" -archivePath "$archives/$named.xcarchive" \
        -derivedDataPath "$archives/$named-derived" \
        SKIP_INSTALL=NO BUILD_LIBRARY_FOR_DISTRIBUTION=YES CODE_SIGNING_ALLOWED=NO \
        JEBOL_NATIVE_LIBRARY="$library" -quiet
}

archive "generic/platform=iOS Simulator" "$simulator_library" simulator
archive "generic/platform=iOS" "$device_library" device

xcodebuild -create-xcframework \
    -framework "$archives/simulator.xcarchive/Products/Library/Frameworks/JebolRuntime.framework" \
    -framework "$archives/device.xcarchive/Products/Library/Frameworks/JebolRuntime.framework" \
    -output "$out"

for slice in "$out"/*/JebolRuntime.framework; do
    compgen -G "$slice/Modules/JebolRuntime.swiftmodule/*.swiftinterface" > /dev/null \
        || { echo "no Swift interface in $slice: the runtime was not built for distribution" >&2; exit 1; }
    for font in NotoSans-Regular.ttf NotoSansMono-Regular.ttf; do
        test -f "$slice/$font" || { echo "no $font in $slice" >&2; exit 1; }
    done
done
echo "assembled $out"
