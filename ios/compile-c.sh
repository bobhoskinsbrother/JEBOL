#!/usr/bin/env bash
set -euo pipefail
generated=$1
own_c=$2
output=$3
jobs=$4
target=${5:-this-machine}
apple_flags=(-O2 -fwrapv -Dsetjmp=_setjmp -Dlongjmp=_longjmp)
case "$target-$(uname -s)" in
    simulator-Darwin)
        compiler=(xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator "${apple_flags[@]}")
        libraries=(-lm -liconv)
        ;;
    simulator-*)
        echo "compile-c.sh: the iOS simulator is built on a Mac" >&2
        exit 2
        ;;
    *-Darwin)
        compiler=(clang "${apple_flags[@]}")
        libraries=(-lm -liconv)
        ;;
    *)
        compiler=(gcc -O2 -fwrapv -fno-optimize-crc)
        libraries=(-lm -lcrypto -ldl)
        ;;
esac
objects=$output.objects
rm -rf "$objects" && mkdir -p "$objects"
sed -n 's/^#include "\(.*\.c\)"$/\1/p' "$generated/all.c" > "$objects/files.txt"
compile_one() {
    local source=$1
    local object
    object=$objects/$(echo "$source" | tr '/' '_' | sed 's/\.c$/.o/')
    $compiler_line -c -w -Wno-error=incompatible-pointer-types -iquote . -I "$own_c" -idirafter "$generated" \
        -D_XOPEN_SOURCE -D__USE_XOPEN -D_GNU_SOURCE -D_DARWIN_C_SOURCE -include c/o/t/r/Allocator.h \
        -Werror=implicit-function-declaration -Werror=int-conversion "$source" -o "$object"
}
export -f compile_one
export objects generated own_c
export compiler_line="${compiler[*]}"
cd "$generated"
xargs -P "$jobs" -I{} bash -c 'compile_one "$1"' _ {} < "$objects/files.txt"
"${compiler[@]}" -c "$own_c/jebol_home.c" -o "$objects/jebol_home.o"
"${compiler[@]}" "$objects"/*.o -o "$output" "${libraries[@]}"
