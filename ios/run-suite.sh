#!/usr/bin/env bash
set -uo pipefail
native=$1
tests=$2
expected_differences=$3
results=$4
runtime_checks=$5
engine_checks=$6
collecting_often=$7
here=$(cd "$(dirname "$0")" && pwd)
selected=$here/../src/testFixtures/resources/rebol-suite
network=$selected/needs-the-network.txt
roots=${JEBOL_SUITE_ROOTS:-$results/roots}
seconds_for_one_file=600
export JEBOL_NATIVE_SYSTEM_NAME=${JEBOL_NATIVE_SYSTEM_NAME:-$(uname -s)}
rm -rf "$results" && mkdir -p "$results/native" "$results/jvm" "$roots"

within_time() {
    perl -e 'alarm shift; exec @ARGV or die "cannot run $ARGV[0]: $!"' "$seconds_for_one_file" "$@"
}

bash "$here/run-runtime-checks.sh" "$runtime_checks" "$engine_checks" "$collecting_often" || exit $?

listening=$here/../src/testFixtures/resources/tls/listening
echo_root=$roots/network-echo
rm -rf "$echo_root" && mkdir -p "$echo_root"
cp "$listening/echo.r3" "$echo_root/"
(cd "$echo_root" && within_time "$native" "do %/echo.r3" "$echo_root") > "$results/network-echo.txt" 2>&1
if ! grep -qxF "$(cat "$listening/echo.txt")" "$results/network-echo.txt"; then
    echo "A tcp server and client in one script did not print what R3 prints:"
    cat "$listening/echo.txt"
    echo "It printed:"
    head -20 "$results/network-echo.txt"
    exit 1
fi
(cd "$echo_root" && within_time "$native" "here: open udp://:0 there: open join udp://127.0.0.1: query here 'local-port
    write there {hello udp} read here got: to string! here/data close here close there
    print rejoin [{datagram } got]" "$echo_root") > "$results/network-datagram.txt" 2>&1
if ! grep -qx "datagram hello udp" "$results/network-datagram.txt"; then
    echo "A datagram written at one end did not arrive at the other. It printed:"
    head -20 "$results/network-datagram.txt"
    exit 1
fi
rm -rf "$echo_root"
echo "Native network checks passed: a tcp server and client in one script print what R3 prints, and a datagram arrives"

listed_in() {
    sed -n 's/^\([A-Za-z0-9_.-]*\.r3\).*/\1/p' "$1" | sed 's/\.r3$//'
}

expected=$(listed_in "$expected_differences")
reaches_the_network=$(listed_in "$network")

run_one() {
    local runtime=$1 name=$2 root
    root=$roots/$name-$runtime
    rm -rf "$root" && mkdir -p "$root"
    cp -R "$tests/." "$root/"
    local script="change-dir %/ import %quick-test-module.r3 ***start-run*** \"$name\" wrap load %units/$name.r3 ***end-run***"
    if [ "$runtime" = native ]; then
        (cd "$root" && within_time "$native" "$script" "$root") > "$results/native/$name.txt" 2>&1
    else
        (cd "$root" && within_time "$JEBOL_JAVA" -cp "$JEBOL_JVM_CLASSPATH" dev.jebol.ios.RunScriptOnJvm \
            "$script" "$root") > "$results/jvm/$name.txt" 2>&1
    fi
    echo "exit $?" >> "$results/$runtime/$name.txt"
    rm -rf "$root"
}

without_clock_times() {
    sed -E 's#[0-9]{1,2}-[A-Z][a-z]{2}-[0-9]{4}/[0-9]{1,2}:[0-9]{2}(:[0-9]{2}(\.[0-9]+)?)?#<clock>#g' \
        "$results/$1/$2.txt" > "$results/$1/$2.compared"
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
    without_clock_times native "$name"
    without_clock_times jvm "$name"
    if cmp -s "$results/native/$name.compared" "$results/jvm/$name.compared"; then
        if grep -qx "$name" <<<"$expected"; then
            stale+=("$name")
        fi
    elif ! grep -qx "$name" <<<"$expected"; then
        unexpected+=("$name")
    fi
done

echo "$compared of Rebol's suite files run natively and on the JVM, results in $results"
status=0
for name in ${unexpected[@]+"${unexpected[@]}"}; do
    echo "DIFFERS natively: $name"
    diff "$results/jvm/$name.compared" "$results/native/$name.compared" | head -20
    status=1
done
for name in ${stale[@]+"${stale[@]}"}; do
    echo "SAME natively, so it leaves $(basename "$expected_differences"): $name"
    status=1
done
exit $status
