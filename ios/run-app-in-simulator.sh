#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if pgrep -x DeviceHub >/dev/null; then
    echo "DeviceHub is open on this Mac, and with it open the password dialog's answer never reaches the script:" >&2
    echo "quit DeviceHub, then run the app tests again" >&2
    exit 1
fi
if [ -z "${JEBOL_SIMULATOR_DEVICE:-}" ]; then
    exec bash "$here/with-simulator.sh" app booted bash "$0" "$@"
fi
library=$1
results=$2
certificates=$3
web_build=$4
runner_page=$5
site_app=$6
packaged_app=${7:-}
apps_not_from_apple() {
    xcrun simctl listapps "$JEBOL_SIMULATOR_DEVICE" | plutil -convert json -o - - | python3 -I -c '
import json, sys
print("\n".join(name for name, app in json.load(sys.stdin).items() if app.get("ApplicationType") == "User"))'
}
uninstalled_any=false
installed_apps=$(apps_not_from_apple)
for installed in $installed_apps; do
    echo "uninstalling $installed, which an earlier run left in the simulator"
    xcrun simctl uninstall "$JEBOL_SIMULATOR_DEVICE" "$installed"
    uninstalled_any=true
done
if [ -n "$(apps_not_from_apple)" ]; then
    echo "run-app-in-simulator.sh: the simulator still has apps of an earlier run: $(apps_not_from_apple)" >&2
    exit 1
fi
if [ "$uninstalled_any" = true ]; then
    echo "restarting the simulator, so its notification service starts without the apps just uninstalled and what was refused them"
    simulator_data=$(xcrun simctl getenv "$JEBOL_SIMULATOR_DEVICE" SIMULATOR_SHARED_RESOURCES_DIRECTORY)
    xcrun simctl shutdown "$JEBOL_SIMULATOR_DEVICE"
    rm -f "$simulator_data/Library/BulletinBoard/VersionedSectionInfo.plist"
    xcrun simctl bootstatus "$JEBOL_SIMULATOR_DEVICE" -b >/dev/null
    mkdir -p "$JEBOL_SIMULATOR_ROOT"
fi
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
if [ -n "$packaged_app" ]; then
    xcrun simctl install "$JEBOL_SIMULATOR_DEVICE" "$packaged_app"
fi
script_log_ports=$JEBOL_SIMULATOR_ROOT/script-log-port
rm -f "$script_log_ports"
mkfifo "$script_log_ports"
python3 -I "$here/script-log-server.py" "$JEBOL_SIMULATOR_DEVICE" >"$script_log_ports" &
script_log_server=$!
trap 'kill "$script_log_server" 2>/dev/null || true' EXIT
read -r script_log_port <"$script_log_ports"
export TEST_RUNNER_JEBOL_HOST_LOG="http://127.0.0.1:$script_log_port"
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
choice_of_packaged_app_tests=-skip-testing
if [ -n "$packaged_app" ]; then
    choice_of_packaged_app_tests=-only-testing
fi
for test in $(sed -nE 's/^ *func (testTheExampleApp[A-Za-z]*)\(.*/\1/p' "$here/app/UITests/JebolAppUITests.swift"); do
    only_these+=("$choice_of_packaged_app_tests:JebolUITests/JebolAppUITests/$test")
done
end_run_that_starts_no_test() {
    local tests_process=$1 process
    sleep 600
    if grep -q "^Test Case " "$results/xcodebuild.log"; then return; fi
    echo "no test has started in ten minutes, so the run is ended; what each process was doing is in $results/samples"
    mkdir -p "$results/samples"
    ps -axo pid,ppid,etime,stat,command >"$results/samples/processes.txt"
    for process in "$tests_process" $(pgrep -x 'Jebol|DTServiceHub|debugserver|testmanagerd'); do
        sample "$process" 2 -mayDie -file "$results/samples/$process.txt" >/dev/null 2>&1 || true
    done
    kill "$tests_process"
}
status=0
started=$(date '+%Y-%m-%d %H:%M:%S')
: >"$results/xcodebuild.log"
perl -e 'alarm 1800; exec @ARGV or die "cannot run $ARGV[0]: $!"' \
    xcodebuild -project "$here/app/Jebol.xcodeproj" -scheme Jebol -configuration Debug ${only_these[@]+"${only_these[@]}"} \
    -sdk iphonesimulator -destination "id=$JEBOL_SIMULATOR_DEVICE" \
    -derivedDataPath "$JEBOL_SIMULATOR_ROOT/DerivedData" \
    -resultBundlePath "$bundle_on_the_simulators_drive" \
    -parallel-testing-enabled NO CODE_SIGNING_ALLOWED=NO "JEBOL_NATIVE_LIBRARY=$library" test \
    > >(tee "$results/xcodebuild.log") 2>&1 &
tests_process=$!
end_run_that_starts_no_test "$tests_process" &
watch=$!
wait "$tests_process" || status=$?
pkill -P "$watch" 2>/dev/null || true
kill "$watch" 2>/dev/null || true
if [ -e "$bundle_on_the_simulators_drive" ]; then
    mv "$bundle_on_the_simulators_drive" "$results/Tests.xcresult"
fi
xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --start "$started" \
    --predicate 'subsystem == "dev.jebol.ios.app" AND category != "script"' >"$results/app.log" 2>&1 || true
echo "the app's own log during the tests, but for what scripts printed:"
sed 's/^/app log: /' "$results/app.log"
xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --start "$started" \
    --predicate 'subsystem == "dev.jebol.example.notes"' >"$results/example-app.log" 2>&1 || true
echo "the packaged example app's log during the tests:"
sed 's/^/example app log: /' "$results/example-app.log"
xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --info --start "$started" \
    --predicate 'process == "SpringBoard" AND subsystem == "com.apple.UserNotifications" AND composedMessage CONTAINS "dev.jebol" AND (messageType == error OR messageType == fault OR composedMessage CONTAINS "Authorization granted" OR composedMessage CONTAINS "local client")' \
    >"$results/notifications.log" 2>&1 || true
echo "iOS's notification service's errors and authorisations during the tests, $(wc -l <"$results/notifications.log") lines:"
sed 's/^/notifications: /' "$results/notifications.log"
refused_at=$(grep -m1 'iOS refused the alarm' "$results/app.log" | awk '{ print $1 " " substr($2, 1, 8) }' || true)
if [ -n "$refused_at" ]; then
    from=$(date -j -v-30S -f '%Y-%m-%d %H:%M:%S' "$refused_at" '+%Y-%m-%d %H:%M:%S')
    to=$(date -j -v+2S -f '%Y-%m-%d %H:%M:%S' "$refused_at" '+%Y-%m-%d %H:%M:%S')
    echo "iOS refused an alarm at $refused_at; everything its notification service logged from $from to $to:"
    xcrun simctl spawn "$JEBOL_SIMULATOR_DEVICE" log show --style compact --info --debug --start "$from" --end "$to" \
        --predicate 'process == "SpringBoard" AND subsystem == "com.apple.UserNotifications" AND composedMessage CONTAINS "dev.jebol"' \
        2>&1 | sed 's/^/notifications around the refusal: /' || true
fi
exit "$status"
