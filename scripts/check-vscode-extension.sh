#!/usr/bin/env bash
# Usage: scripts/check-vscode-extension.sh path-to-vscode/code
# Debugs a script, an app and a running app in a real VS Code, with the extension
# and the jebol-dev.jar of the distribution. It shows no window, and VS Code has a
# profile of its own. Download VS Code's archive from code.visualstudio.com.
set -euo pipefail

cd "$(dirname "$0")/.."
root=$PWD
code=$(realpath "${1:?the path of VS Code\'s own program, code, in the folder its archive makes}")
port=4711

./gradlew -q --console=plain publishJebol
./gradlew -q --console=plain -p tools installDist
jebol=$root/tools/build/install/jebol-tools
dev_tools=$(ls "$jebol"/lib/jebol-dev-*.jar)
extension=$(ls "$jebol"/editors/jebol-vscode-*.vsix)

work=$(mktemp -d)
running=
clear_up() {
    if [ -n "$running" ]; then kill "$running" 2>/dev/null || true; fi
    rm -rf "$work"
}
trap clear_up EXIT

mkdir -p "$work/profile/User"
cp -r scripts/vscode-check/app "$work/app"
cat > "$work/profile/User/settings.json" <<J
{
  "jebol.devTools": "$dev_tools",
  "telemetry.telemetryLevel": "off",
  "update.mode": "none",
  "extensions.autoUpdate": false,
  "extensions.autoCheckUpdates": false,
  "workbench.enableExperiments": false,
  "chat.disableAIFeatures": true,
  "security.workspace.trust.enabled": false
}
J
own=(--user-data-dir "$work/profile" --extensions-dir "$work/extensions")
"$(dirname "$code")/bin/code" "${own[@]}" --install-extension "$extension" > "$work/install.log" 2>&1 \
    || { cat "$work/install.log"; exit 1; }

mkfifo "$work/says"
(cd "$work/app" && exec java -jar "$dev_tools" --debug-port $port .) > "$work/says" 2>&1 &
running=$!
exec 3< "$work/says"
while read -r line <&3; do
    case $line in "Debugging at"*) break ;; esac
done
cat <&3 > "$work/running.log" &

export JEBOL_CHECK_REPORT=$work/report.txt
: > "$JEBOL_CHECK_REPORT"
timeout 150 "$code" --ozone-platform=headless --disable-gpu --no-sandbox "${own[@]}" \
    --extensionDevelopmentPath="$root/scripts/vscode-check" \
    --extensionTestsPath="$root/scripts/vscode-check/driver.js" \
    --skip-welcome --skip-release-notes --disable-updates "$work/app" > "$work/vscode.log" 2>&1 || true

cat "$JEBOL_CHECK_REPORT"
if grep -q "^  FAIL" "$JEBOL_CHECK_REPORT" || ! grep -q "^finished" "$JEBOL_CHECK_REPORT"; then
    tail -n 20 "$work/vscode.log"
    exit 1
fi
kill -0 "$running" && echo "  ok    letting go of the app leaves it running"
