#!/usr/bin/env bash
set -euo pipefail
checks=$1
engine_checks=$2
collecting_often=$3
here=$(cd "$(dirname "$0")" && pwd)
root=$(mktemp -d "$(dirname "$checks")/engine-root.XXXXXX")
trap 'rm -rf "$root" "$root-carried"' EXIT

within_time() {
    perl -e 'alarm shift; exec @ARGV or die "cannot run $ARGV[0]: $!"' "$@"
}

within_time 60 "$checks"
within_time 60 "$engine_checks" "$root"

script=$(cat "$here/src/runtimeTest/collecting-often.reb")
rates=(7 23 61 97 127)
running=()
for rate in "${rates[@]}"; do
    mkdir "$root/every-$rate"
    within_time 120 "$collecting_often" "$rate" "$script" "$root/every-$rate" > "$root/every-$rate.txt" 2>&1 &
    running+=($!)
done
failed=0
for at in "${!rates[@]}"; do
    rate=${rates[$at]}
    status=0
    wait "${running[$at]}" || status=$?
    if [ "$status" -ne 0 ] || [ "$(cat "$root/every-$rate.txt")" != "wrong answers: 0" ]; then
        echo "With a collection at every ${rate}th allocation the program ended with $status and printed:"
        head -20 "$root/every-$rate.txt"
        failed=1
    fi
done
[ "$failed" -eq 0 ] || exit 1
echo "Collecting often passed: starting, and changing a cipher's key, survive a collection at every ${rates[*]} allocations"
