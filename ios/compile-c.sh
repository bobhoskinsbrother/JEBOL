#!/usr/bin/env bash
set -euo pipefail
generated=$1
own_c=$2
output=$3
jobs=$4
target=${5:-this-machine}
apple_flags=(-O2 -fwrapv -pthread -Dsetjmp=_setjmp -Dlongjmp=_longjmp)
case "$target-$(uname -s)" in
    device-Darwin)
        compiler=(xcrun --sdk iphoneos clang -target arm64-apple-ios17.0 "${apple_flags[@]}")
        libraries=(-lm -liconv)
        ;;
    simulator-Darwin)
        compiler=(xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator "${apple_flags[@]}")
        libraries=(-lm -liconv)
        ;;
    simulator-*|device-*)
        echo "compile-c.sh: iOS targets are built on a Mac" >&2
        exit 2
        ;;
    *-Darwin)
        compiler=(clang "${apple_flags[@]}")
        libraries=(-lm -liconv)
        ;;
    *)
        compiler=(gcc -O2 -fwrapv -fno-optimize-crc -pthread)
        libraries=(-lm -lcrypto -ldl)
        ;;
esac
objects=$output.objects
rm -rf "$objects" && mkdir -p "$objects"
sed -n 's/^#include "\(.*\.c\)"$/\1/p' "$generated/all.c" > "$objects/files.txt"
compile_one() {
    local source=$1
    local object
    local entry_flags=()
    if [ "$source" = main.c ]; then
        entry_flags=(-Dmain=jebol_teavm_main -Dteavm_initHeap=jebol_init_heap)
    fi
    object=$objects/$(echo "$source" | tr '/' '_' | sed 's/\.c$/.o/')
    $compiler_line -c -w -Wno-error=incompatible-pointer-types -iquote . -I "$own_c" -idirafter "$generated" \
        -D_XOPEN_SOURCE -D__USE_XOPEN -D_GNU_SOURCE -D_DARWIN_C_SOURCE -include c/o/t/r/Allocator.h \
        -Werror=implicit-function-declaration -Werror=int-conversion "${entry_flags[@]}" "$source" -o "$object"
}
export -f compile_one
export objects generated own_c
export compiler_line="${compiler[*]}"
cd "$generated"
xargs -P "$jobs" -I{} bash -c 'compile_one "$1"' _ {} < "$objects/files.txt"
"${compiler[@]}" -c "$own_c/jebol_home.c" -o "$objects/jebol_home.o"
"${compiler[@]}" -iquote "$generated" -c "$own_c/jebol_heap.c" -o "$objects/jebol_heap.o"
for source in jebol_mailbox jebol_engine; do
    "${compiler[@]}" -std=c11 -D_GNU_SOURCE -D_DARWIN_C_SOURCE -Wall -Wextra -Werror -pedantic \
        -I "$own_c" -iquote "$generated" -c "$own_c/$source.c" -o "$objects/$source.o"
done
rm -f "$output.a"
ar rcs "$output.a" "$objects"/*.o
"${compiler[@]}" "$own_c/jebol_entry.c" "$output.a" -o "$output" "${libraries[@]}"
