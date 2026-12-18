#!/usr/bin/env bash
set -uo pipefail
record=$1
shift
mkdir -p "$(dirname "$record")"
start=$(date +%s)
"$@" 2>&1 | tee "$record.log"
status=${PIPESTATUS[0]}
echo "$(( $(date +%s) - start )) $status" > "$record"
exit "$status"
