#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" app booted bash "$0" "$@"
fi
library=$1
results=$2
certificates=$3
web_build=$4
runner_page=$5
site_app=$6
rm -rf "$results"
mkdir -p "$results"
host_tls=$JEBOL_SIMULATOR_ROOT/host-tls
rm -rf "$host_tls"
mkdir -p "$host_tls"
cp "$certificates/test-root.pem" "$host_tls/test-root.pem"
openssl pkcs12 -export -in "$certificates/localhost-rsa.pem" -inkey "$certificates/localhost-rsa.key" \
    -certfile "$certificates/test-intermediate.pem" -passout pass:jebol -out "$host_tls/localhost.p12"
export TEST_RUNNER_JEBOL_HOST_TLS=$host_tls
host_site=$JEBOL_SIMULATOR_ROOT/host-site
rm -rf "$host_site"
mkdir -p "$host_site"
cp -R "$web_build/." "$host_site/"
cp "$runner_page" "$host_site/index.html"
cp "$site_app/main.reb" "$host_site/main.reb"
printf '%s' '{"files":[],"entry":"main.reb"}' >"$host_site/app.json"
export TEST_RUNNER_JEBOL_HOST_SITE=$host_site
if xcrun simctl get_app_container "$JEBOL_SIMULATOR_DEVICE" org.jebol.ios.app >/dev/null 2>&1; then
    xcrun simctl uninstall "$JEBOL_SIMULATOR_DEVICE" org.jebol.ios.app
fi
local_files=$(xcrun simctl get_app_container "$JEBOL_SIMULATOR_DEVICE" com.apple.DocumentsApp groups 2>/dev/null \
    | awk '$1 == "group.com.apple.FileProvider.LocalStorage" { $1 = ""; sub(/^ /, ""); print }')
if [ -n "$local_files" ] && [ -d "$local_files/File Provider Storage" ]; then
    echo "emptying the simulator's On My iPhone files: $local_files/File Provider Storage"
    find "$local_files/File Provider Storage" -mindepth 1 -maxdepth 1 -exec rm -rf {} +
    mkdir "$local_files/File Provider Storage/jebol-tests"
else
    echo "no On My iPhone files found for the simulator (group path: '${local_files}')"
fi
bundle_on_the_simulators_drive=$JEBOL_SIMULATOR_ROOT/Tests.xcresult
rm -rf "$bundle_on_the_simulators_drive"
only_these=()
if [ -n "${JEBOL_ONLY_TESTING:-}" ]; then
    IFS=: read -r -a named <<<"$JEBOL_ONLY_TESTING"
    for test in "${named[@]}"; do only_these+=("-only-testing:${test//.//}"); done
fi
status=0
started=$(date '+%Y-%m-%d %H:%M:%S')
perl -e 'alarm 900; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
    xcodebuild -project "$here/app/Jebol.xcodeproj" -scheme Jebol -configuration Debug ${only_these[@]+"${only_these[@]}"} \
    -sdk iphonesimulator -destination "id=$JEBOL_SIMULATOR_DEVICE" \
    -derivedDataPath "$JEBOL_SIMULATOR_ROOT/DerivedData" \
    -resultBundlePath "$bundle_on_the_simulators_drive" \
    -parallel-testing-enabled NO CODE_SIGNING_ALLOWED=NO "JEBOL_NATIVE_LIBRARY=$library" test || status=$?
if [ -e "$bundle_on_the_simulators_drive" ]; then
    mv "$bundle_on_the_simulators_drive" "$results/Tests.xcresult"
fi
xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --start "$started" \
    --predicate 'subsystem == "org.jebol.ios.app" AND category != "script"' >"$results/app.log" 2>&1 || true
echo "the app's own log during the tests, but for what scripts printed:"
sed 's/^/app log: /' "$results/app.log"
xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --info --start "$started" \
    --predicate 'process == "usernoted" AND (messageType == error OR messageType == fault OR composedMessage CONTAINS[c] "authoriz")' \
    >"$results/usernoted.log" 2>&1 || true
echo "iOS's notification service's errors and authorisations during the tests, $(wc -l <"$results/usernoted.log") lines:"
sed 's/^/usernoted: /' "$results/usernoted.log"
refused_at=$(grep -m1 'iOS refused the alarm' "$results/app.log" | awk '{ print $1 " " substr($2, 1, 8) }' || true)
if [ -n "$refused_at" ]; then
    from=$(date -j -v-30S -f '%Y-%m-%d %H:%M:%S' "$refused_at" '+%Y-%m-%d %H:%M:%S')
    to=$(date -j -v+2S -f '%Y-%m-%d %H:%M:%S' "$refused_at" '+%Y-%m-%d %H:%M:%S')
    echo "iOS refused an alarm at $refused_at; everything its notification service logged from $from to $to:"
    xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --info --debug --start "$from" --end "$to" \
        --predicate 'process == "usernoted"' 2>&1 | sed 's/^/usernoted around the refusal: /' || true
fi
exit "$status"
