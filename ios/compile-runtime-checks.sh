#!/usr/bin/env bash
set -euo pipefail
generated=$1
output=$2
target=${3:-this-machine}
library=$4
expectations=$5
here=$(cd "$(dirname "$0")" && pwd)
checked_memory=()
case "$target-$(uname -s)" in
    simulator-Darwin)
        compiler=(xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator)
        discard=("-Wl,-dead_strip")
        libraries=(-lm -liconv -framework Network -framework Security -framework CoreFoundation)
        ;;
    simulator-*)
        echo "compile-runtime-checks.sh: the iOS simulator is built on a Mac" >&2
        exit 2
        ;;
    *-Darwin)
        compiler=(clang)
        discard=("-Wl,-dead_strip")
        libraries=(-lm -liconv -framework Network -framework Security -framework CoreFoundation)
        ;;
    *)
        compiler=(gcc)
        discard=("-Wl,--gc-sections")
        libraries=(-lm -lcrypto -ldl)
        checked_memory=(-O1 -g -fsanitize=address,undefined -fno-sanitize-recover=all)
        ;;
esac
mkdir -p "$(dirname "$output")"
objects=$output.objects
mkdir -p "$objects"
bridge=()
if [ ${#checked_memory[@]} -gt 0 ]; then
    for part in jebol_engine jebol_mailbox jebol_tls; do
        "${compiler[@]}" -std=c11 "${checked_memory[@]}" -D_GNU_SOURCE -Wall -Wextra -Werror -pedantic -pthread \
            -I "$here/src/main/c" -c "$here/src/main/c/$part.c" -o "$objects/$part.checked.o"
        bridge+=("$objects/$part.checked.o")
    done
fi
cd "$generated"
"${compiler[@]}" -std=c11 -O2 -Wall -Wextra -Werror -pedantic -pthread -I "$here/src/main/c" \
    -Dpthread_cond_wait=jebol_test_cond_wait -c "$here/src/main/c/jebol_mailbox.c" -o "$objects/mailbox.o"
"${compiler[@]}" -O2 -fwrapv -ffunction-sections -fdata-sections -iquote . \
    -pthread -I "$here/src/main/c" \
    -include c/o/t/r/Allocator.h -D_XOPEN_SOURCE -D__USE_XOPEN -D_GNU_SOURCE -D_DARWIN_C_SOURCE \
    c/o/t/r/GC.c "$here/src/runtimeTest/c/gc-bounds.c" "$here/src/runtimeTest/c/mailbox.c" \
    "$objects/mailbox.o" "${discard[@]}" -o "$output"
"${compiler[@]}" -O2 -fwrapv -w -iquote . -I "$here/src/main/c" -include c/o/t/r/Allocator.h \
    -Dteavm_gc_collectFull=jebol_test_collect_full -c c/o/t/r/GC.c -o "$objects/engine-gc.o"
"${compiler[@]}" -std=c11 -O2 ${checked_memory[@]+"${checked_memory[@]}"} \
    -Wall -Wextra -Werror -pedantic -pthread -I "$here/src/main/c" -I "$expectations" \
    "$here/src/runtimeTest/c/engine.c" ${bridge[@]+"${bridge[@]}"} "$objects/engine-gc.o" "$library" "${libraries[@]}" \
    -o "$(dirname "$output")/engine-checks"
python3 -I "$here/unheld-allocations.py" "$generated"
"${compiler[@]}" -O2 -fwrapv -w -iquote . -I "$here/src/main/c" -include c/o/t/r/Allocator.h \
    -Dmeth_otr_GC_alloc=jebol_allocate_without_collecting -Dteavm_gc_collectFull=jebol_collect_when_asked \
    -c c/o/t/r/GC.c -o "$objects/collecting-often-gc.o"
"${compiler[@]}" -std=c11 -O2 -Wall -Wextra -Werror -pedantic -pthread \
    "$here/src/runtimeTest/c/collecting-often.c" "$objects/collecting-often-gc.o" "$library" "${libraries[@]}" \
    -o "$(dirname "$output")/collecting-often"
