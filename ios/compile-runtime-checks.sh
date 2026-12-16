#!/usr/bin/env bash
set -euo pipefail
generated=$1
output=$2
target=${3:-this-machine}
here=$(cd "$(dirname "$0")" && pwd)
case "$target-$(uname -s)" in
    simulator-Darwin)
        compiler=(xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator)
        discard=("-Wl,-dead_strip")
        ;;
    simulator-*)
        echo "compile-runtime-checks.sh: the iOS simulator is built on a Mac" >&2
        exit 2
        ;;
    *-Darwin)
        compiler=(clang)
        discard=("-Wl,-dead_strip")
        ;;
    *)
        compiler=(gcc)
        discard=("-Wl,--gc-sections")
        ;;
esac
mkdir -p "$(dirname "$output")"
cd "$generated"
"${compiler[@]}" -O2 -fwrapv -ffunction-sections -fdata-sections -iquote . \
    -include c/o/t/r/Allocator.h -D_XOPEN_SOURCE -D__USE_XOPEN -D_GNU_SOURCE -D_DARWIN_C_SOURCE \
    c/o/t/r/GC.c "$here/src/runtimeTest/c/gc-bounds.c" "${discard[@]}" -o "$output"
