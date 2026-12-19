#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" look shown bash "$0" "$@"
fi
jebol_app=$1
example_app=$2
example_identity=$(plutil -extract CFBundleIdentifier raw -o - "$example_app/Info.plist")
xcrun simctl install "$JEBOL_SIMULATOR_DEVICE" "$jebol_app"
xcrun simctl install "$JEBOL_SIMULATOR_DEVICE" "$example_app"
xcrun simctl launch "$JEBOL_SIMULATOR_DEVICE" "$example_identity"
echo "JEBOL and the example app $example_identity are installed in the simulator jebol-look-kept, which is left open"
echo "with the example in front. Shut it down with: xcrun simctl shutdown $JEBOL_SIMULATOR_DEVICE"
echo "Quit DeviceHub when you are done: the app tests refuse to start while it is open, as it stops the password dialog's answer"
