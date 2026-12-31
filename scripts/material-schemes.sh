#!/bin/bash
set -euo pipefail

commit=e7dd2e6b54aa20d9a820aa11598a020e04ff9aa1
here=$(cd "$(dirname "$0")" && pwd)
tables="$here/../optional/view/src/testFixtures/resources/material"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

git -C "$work" init -q mcu
git -C "$work/mcu" fetch -q --depth 1 https://github.com/material-foundation/material-color-utilities.git "$commit"
git -C "$work/mcu" checkout -q FETCH_HEAD

mkdir -p "$work/stubs/androidx/annotation" "$work/stubs/com/google/errorprone/annotations"
for name in NonNull Nullable; do
    printf 'package androidx.annotation;\npublic @interface %s {}\n' "$name" > "$work/stubs/androidx/annotation/$name.java"
done
for name in CanIgnoreReturnValue CheckReturnValue Var; do
    printf 'package com.google.errorprone.annotations;\npublic @interface %s {}\n' "$name" > "$work/stubs/com/google/errorprone/annotations/$name.java"
done

find "$work/mcu/java" "$work/stubs" -name '*.java' > "$work/sources"
echo "$here/MaterialSchemes.java" >> "$work/sources"
javac -nowarn -d "$work/classes" @"$work/sources" 2> >(grep -v '^Note:' >&2)

mkdir -p "$tables"
for brightness in light dark; do
    table="$tables/tonal-spot-$brightness.txt"
    {
        echo "# Google material-color-utilities $commit, SchemeTonalSpot, $brightness, contrast 0, spec 2021, phone"
        echo "# seed role colour, each as RRGGBB; written by scripts/material-schemes.sh"
        java -cp "$work/classes" MaterialSchemes "$brightness"
    } > "$table"
    echo "wrote $(grep -vc '^#' "$table") roles to $table"
done
