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
objects=$output.objects
mkdir -p "$objects"
cd "$generated"
"${compiler[@]}" -std=c11 -O2 -Wall -Wextra -Werror -pedantic -pthread -I "$here/src/main/c" \
    -Dpthread_cond_wait=jebol_test_cond_wait -c "$here/src/main/c/jebol_mailbox.c" -o "$objects/mailbox.o"
"${compiler[@]}" -O2 -fwrapv -ffunction-sections -fdata-sections -iquote . \
    -pthread -I "$here/src/main/c" \
    -include c/o/t/r/Allocator.h -D_XOPEN_SOURCE -D__USE_XOPEN -D_GNU_SOURCE -D_DARWIN_C_SOURCE \
    c/o/t/r/GC.c "$here/src/runtimeTest/c/gc-bounds.c" "$here/src/runtimeTest/c/mailbox.c" \
    "$objects/mailbox.o" "${discard[@]}" -o "$output"
