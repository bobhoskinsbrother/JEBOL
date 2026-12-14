#!/usr/bin/env bash
set -uo pipefail
native=$1
tests=$2
expected_differences=$3
results=$4
here=$(cd "$(dirname "$0")" && pwd)
selected=$here/../src/testFixtures/resources/rebol-suite
network=$selected/needs-the-network.txt
rm -rf "$results" && mkdir -p "$results/native" "$results/jvm" "$results/roots"

listed_in() {
    sed -n 's/^\([A-Za-z0-9_.-]*\.r3\).*/\1/p' "$1" | sed 's/\.r3$//'
}

expected=$(listed_in "$expected_differences")
reaches_the_network=$(listed_in "$network")

run_one() {
    local runtime=$1 name=$2 root
    root=$(mktemp -d -p "$results/roots" "$name-$runtime-XXXX")
    cp -r "$tests/." "$root/"
    local script="change-dir %/ import %quick-test-module.r3 ***start-run*** \"$name\" wrap load %units/$name.r3 ***end-run***"
    if [ "$runtime" = native ]; then
        (cd "$root" && timeout 600 "$native" "$script" "$root") > "$results/native/$name.txt" 2>&1
    else
        (cd "$root" && timeout 600 "$JEBOL_JAVA" -cp "$JEBOL_JVM_CLASSPATH" org.jebol.ios.RunScriptOnJvm \
            "$script" "$root") > "$results/jvm/$name.txt" 2>&1
    fi
    echo "exit $?" >> "$results/$runtime/$name.txt"
    rm -rf "$root"
}

unexpected=()
stale=()
compared=0
for file in "$selected"/*.r3; do
    name=$(basename "$file" .r3)
    if grep -qx "$name" <<<"$reaches_the_network"; then
        continue
    fi
    run_one native "$name"
    run_one jvm "$name"
    compared=$((compared + 1))
    if cmp -s "$results/native/$name.txt" "$results/jvm/$name.txt"; then
        if grep -qx "$name" <<<"$expected"; then
            stale+=("$name")
        fi
    elif ! grep -qx "$name" <<<"$expected"; then
        unexpected+=("$name")
    fi
done

echo "$compared of Rebol's suite files run natively and on the JVM, results in $results"
status=0
for name in "${unexpected[@]}"; do
    echo "DIFFERS natively: $name"
    diff "$results/jvm/$name.txt" "$results/native/$name.txt" | head -20
    status=1
done
for name in "${stale[@]}"; do
    echo "SAME natively, so it leaves $(basename "$expected_differences"): $name"
    status=1
done
exit $status
