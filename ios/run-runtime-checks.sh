#!/usr/bin/env bash
set -euo pipefail
checks=$1
engine_checks=$2
root=$(mktemp -d "$(dirname "$checks")/engine-root.XXXXXX")
trap 'rm -rf "$root" "$root-carried"' EXIT
perl -e 'alarm 60; exec @ARGV or die "cannot run $ARGV[0]: $!"' "$checks"
perl -e 'alarm 60; exec @ARGV or die "cannot run $ARGV[0]: $!"' "$engine_checks" "$root"
