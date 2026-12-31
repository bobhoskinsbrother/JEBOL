#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)

destinations=$(xcodebuild -project "$here/app/Jebol.xcodeproj" -scheme JebolRuntime -showdestinations 2>/dev/null)
offered=$(grep -v 'error:' <<< "$destinations")
grep -q '{ platform:iOS,' <<< "$offered"
grep -q '{ platform:iOS Simulator,' <<< "$offered"
