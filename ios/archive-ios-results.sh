#!/usr/bin/env bash
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
stages=$1
app_results=$2
suite_results=$3
history=$4
packaging_results=$5
reload_results=$6
keep_junit() {
    [ -d "$1" ] || return 0
    cp "$1"/*.xml "$archive/$stage/" 2>/dev/null
    counted="$(cat "$1"/*.xml 2>/dev/null | grep -o '<testcase ' | wc -l | tr -d ' ') tests"
}
archive=$history/$(date +%Y-%m-%d_%H-%M-%S)-ios
mkdir -p "$archive"
summary=$archive/summary.txt
echo "commit: ${JEBOL_COMMIT:-$(git -C "$here/.." rev-parse HEAD 2>/dev/null || echo unknown)}" > "$summary"
for stage in iosPackagingTests simulatorReloadTests simulatorSuite simulatorTlsTests simulatorAppTests; do
    record=$stages/$stage
    if [ ! -f "$record" ]; then
        echo "$stage: did not run" >> "$summary"
        continue
    fi
    read -r seconds status < "$record"
    verdict=passed
    [ "$status" = 0 ] || verdict="failed, exit $status"
    mkdir -p "$archive/$stage"
    cp "$record.log" "$archive/$stage/console.log"
    counted=""
    case $stage in
        iosPackagingTests) keep_junit "$packaging_results" ;;
        simulatorReloadTests) keep_junit "$reload_results" ;;
        simulatorSuite)
            counted=$(grep -E "of Rebol's suite files run natively|^DIFFERS natively" "$record.log" | tr '\n' ' ')
            [ -d "$suite_results" ] && cp -R "$suite_results" "$archive/$stage/results" ;;
        simulatorTlsTests)
            counted=$(grep -c '^\[' "$record.log") ;;
        simulatorAppTests)
            [ -d "$app_results/samples" ] && cp -R "$app_results/samples" "$archive/$stage/"
            if [ -d "$app_results/Tests.xcresult" ]; then
                cp -R "$app_results/Tests.xcresult" "$archive/$stage/"
                counted=$(python3 "$here/xcresult-junit.py" "$app_results/Tests.xcresult" "$archive/$stage" 2>&1)
            fi ;;
    esac
    echo "$stage: $verdict in ${seconds}s; $counted" >> "$summary"
done
cat "$summary"
