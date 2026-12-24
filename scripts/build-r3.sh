#!/bin/zsh
set -e
here=${0:a:h}
jebol=${here:h}
rebol=$jebol/rebol3-source
bootstrap=$jebol/r3-head

shows_coverage=
for_gdb=
default_out=$jebol/r3-head
if [[ $1 == --coverage ]]; then
  shows_coverage=yes
  default_out=$jebol/build/r3/r3-coverage
  shift
elif [[ $1 == --debug ]]; then
  for_gdb=yes
  default_out=$jebol/r3-head-debug
  shift
fi
product=${1:-bulk}
out=${${2:-$default_out}:a}
spec=$jebol/build/r3/spec-$product.reb
part_built=$out.part

case $(uname -s) in
  Darwin) os=macos ;;
  Linux)  os=linux ;;
  *) echo "$0 builds on macOS and Linux, not $(uname -s)" >&2; exit 1 ;;
esac
case $(uname -m) in
  arm64|aarch64) arch=arm64; rebol_arch=arm64 ;;
  x86_64)        arch=x86_64; rebol_arch=x86_64 ;;
  *) echo "$0 builds for arm64 and x86_64, not $(uname -m)" >&2; exit 1 ;;
esac

if [[ -x $bootstrap ]]; then
  rebol_command=($bootstrap)
else
  jar=$jebol/build/libs/jebol-full-3.22.5.jar
  if [[ ! -f $jar ]]; then
    echo "no ./r3-head and no $jar to bootstrap with: run ./gradlew jar first" >&2
    exit 1
  fi
  echo "no ./r3-head: bootstrapping with JEBOL's jar" >&2
  rebol_command=(java -jar $jar)
fi

mkdir -p ${spec:h}
$rebol_command $here/resolve-nest.r3 $rebol/make/ $product $spec $rebol_arch $os

(cd $rebol/make && $rebol_command pre-make.r3 $spec > /dev/null)

sources=$(python3 - $spec <<'PY'
import re, sys
text = open(sys.argv[1]).read()
def listed(key):
    return re.findall(r'%(\S+)', re.search(key + r':\s*\[(.*?)\]', text, re.S).group(1))
print(' '.join('src/' + name for name in listed('core-files') + listed('host-files')))
PY
)

cd $rebol
common_defines=(-DENDIAN_LITTLE -DREB_EXE -DUNICODE
  -D_FILE_OFFSET_BITS=64 -D__LP64__
  -DREBOL_OPTIONS_FILE='"gen-config.h"')
includes=(-Isrc/include -Isrc/core/lz4 -Isrc/include/brotli)

if [[ -n $shows_coverage$for_gdb && $os != linux ]]; then
  echo "$0 --coverage and --debug build on Linux alone, with gcc" >&2
  exit 1
elif [[ -n $for_gdb ]]; then
  gcc -O0 -g3 -w -no-pie \
    -DTO_LINUX $common_defines $includes \
    ${=sources} src/os/host-main.c \
    -lm -ldl -lpthread \
    -o $part_built
elif [[ -n $shows_coverage ]]; then
  gcc -O1 -g -w -no-pie -fsanitize-coverage=trace-pc -Wl,--wrap=write \
    -DTO_LINUX $common_defines $includes \
    ${=sources} src/os/host-main.c $here/r3-coverage.c \
    -lm -ldl -lpthread \
    -o $part_built
elif [[ $os == macos ]]; then
  clang -O2 -w \
    -arch $arch -mmacosx-version-min=10.9 \
    -DTO_MACOS -DUSE_OLD_PIPE $common_defines $includes \
    ${=sources} src/os/host-main.c \
    -framework AppKit -framework Foundation -framework CoreFoundation \
    -framework CoreGraphics -framework CoreImage -framework ImageIO \
    -framework CoreServices -framework CoreMIDI -framework AudioToolbox \
    -lm -liconv \
    -o $part_built
else
  gcc -O2 -w -fPIC \
    -DTO_LINUX $common_defines $includes \
    ${=sources} src/os/host-main.c \
    -lm -ldl -lpthread \
    -o $part_built
fi

mv $part_built $out
echo "built $out"
$out --version | head -1
