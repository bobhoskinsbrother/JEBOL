#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" look shown bash "$0" "$@"
fi
for app in "$@"; do
    xcrun simctl install "$JEBOL_SIMULATOR_DEVICE" "$app"
    in_front=$(plutil -extract CFBundleIdentifier raw -o - "$app/Info.plist")
done
xcrun simctl launch "$JEBOL_SIMULATOR_DEVICE" "$in_front"
echo "$# app(s) are installed in the simulator jebol-look-kept, which is left open with $in_front in front."
echo "Shut it down with: xcrun simctl shutdown $JEBOL_SIMULATOR_DEVICE"
echo "Quit DeviceHub when you are done: the app tests refuse to start while it is open, as it stops the password dialog's answer"
