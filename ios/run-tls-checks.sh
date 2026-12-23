#!/usr/bin/env bash
set -euo pipefail
binary=$1
certificates=$2
checks=$3
here=$(cd "$(dirname "$0")" && pwd)

if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" tls unbooted bash "$0" "$@"
fi
root=$JEBOL_SIMULATOR_ROOT/files
mkdir -p "$root"
for name in localhost-rsa.pem test-intermediate.pem localhost-rsa.key other-host.pem self-signed.pem test-root.pem; do
    cp "$certificates/$name" "$root/$name"
done
cp "$binary" "$JEBOL_SIMULATOR_ROOT/jebol"
printed=$(perl -e 'alarm 120; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
    xcrun simctl spawn --standalone "$JEBOL_SIMULATOR_DEVICE" "$JEBOL_SIMULATOR_ROOT/jebol" \
    "$(cat "$checks/checks.r3")" "$root" "$root/test-root.pem" 2>&1) || true
results=$(grep '^\[' <<<"$printed" || true)
if [ "$results" != "$(cat "$checks/checks.txt")" ]; then
    echo "The TLS checks printed:"
    echo "$printed"
    echo "where checks.txt expects:"
    cat "$checks/checks.txt"
    exit 1
fi
echo "The TLS checks printed what checks.txt expects:"
echo "$results"
silent=$(perl -e 'alarm 120; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
    xcrun simctl spawn --standalone "$JEBOL_SIMULATOR_DEVICE" "$JEBOL_SIMULATOR_ROOT/jebol" \
    "$(cat "$checks/silent-client.r3")" "$root" "$root/test-root.pem" 2>&1) || true
if ! grep -qxF '[let-go-of #(true) after-its-time #(true)]' <<<"$silent"; then
    echo "A client that never shakes hands was not let go of in its time:"
    echo "$silent"
    exit 1
fi
echo "A client that never shakes hands is let go of in its time"
