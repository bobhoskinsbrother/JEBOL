#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" app booted bash "$0" "$@"
fi
gradle=$1
"$gradle" -p "$here/../tools" :devtools:iosSimulatorTests "-Psimulator=$JEBOL_SIMULATOR_DEVICE" --console=plain
