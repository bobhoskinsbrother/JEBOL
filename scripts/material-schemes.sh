#!/bin/bash
# Writes the colour roles of Google's own Tonal Spot light scheme, from
# material-color-utilities' Java compiled here at a pinned commit, for the
# seeds in MaterialSchemes.java. JEBOL's port is held to the table exactly
# (decision 84).
set -euo pipefail

commit=e7dd2e6b54aa20d9a820aa11598a020e04ff9aa1
here=$(cd "$(dirname "$0")" && pwd)
table="$here/../src/testFixtures/resources/material/tonal-spot-light.txt"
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

mkdir -p "$(dirname "$table")"
{
    echo "# Google material-color-utilities $commit, SchemeTonalSpot, light, contrast 0, spec 2021, phone"
    echo "# seed role colour, each as RRGGBB; written by scripts/material-schemes.sh"
    java -cp "$work/classes" MaterialSchemes
} > "$table"
echo "wrote $(grep -vc '^#' "$table") roles to $table"
