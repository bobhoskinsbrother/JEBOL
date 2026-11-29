#!/usr/bin/env bash
# Packages examples/an-app-of-ones-own as a macOS .app with jebol-devtools,
# checks it with the Mac's own tools, opens it as Finder would, and writes what
# it found to build/mac-app-report.txt, the file to paste back. Goal 2e.
#
#   scripts/app-on-my-mac.sh
#
# Needs a JDK 21 or newer on the PATH to run Gradle; Gradle fetches the JDK 25
# jpackage comes from. Xcode's command-line tools give codesign, plutil and
# iconutil: xcode-select --install.

set -euo pipefail

cd "$(dirname "$0")/.."

if [ "$(uname -s)" != Darwin ]; then
    echo "This script is for a Mac." >&2
    exit 1
fi

report=build/mac-app-report.txt
mkdir -p build
: > "$report"
say() { printf '%s\n' "$*" | tee -a "$report"; }
check() {
    local what=$1
    shift
    if output=$("$@" 2>&1); then
        say "ok    $what"
    else
        say "FAIL  $what"
    fi
    printf '%s\n' "$output" | sed 's/^/      /' >> "$report"
}

identity=org.jebol.example.notes
example=examples/an-app-of-ones-own
app="$example/build/jebol/macos/package/Notes.app"
store="$HOME/Library/Application Support/$identity"

say "macOS $(sw_vers -productVersion) on $(uname -m), $(date)"
say "commit $(git rev-parse --short HEAD)"

./gradlew :devtools:publishDevtools --console=plain -q
(cd "$example" && ../../gradlew packageMac --console=plain) | tee -a "$report"

check "the .app is there" test -d "$app"
check "its signature verifies (ad hoc)" codesign --verify --deep --strict --verbose=2 "$app"
check "its bundle identifier is the identity" sh -c "plutil -extract CFBundleIdentifier raw '$app/Contents/Info.plist' | grep -x $identity"
check "its version is app.reb's" sh -c "plutil -extract CFBundleShortVersionString raw '$app/Contents/Info.plist' | grep -x 1.0.0"
check "its build is app.reb's" sh -c "plutil -extract CFBundleVersion raw '$app/Contents/Info.plist' | grep -x 1"
check "its category is productivity" sh -c "plutil -extract LSApplicationCategoryType raw '$app/Contents/Info.plist' | grep -x public.app-category.productivity"
iconset=$(mktemp -d)/Notes.iconset
check "iconutil reads the .icns jebol-devtools wrote" iconutil -c iconset "$app/Contents/Resources/Notes.icns" -o "$iconset"
check "the iconset holds every size" sh -c "ls '$iconset' | tee /dev/stderr | wc -l | grep -q -E '^ *(10|[1-9][0-9])$'"

rm -rf "$store"
open -n --stdout "$PWD/build/mac-app-stdout.txt" --stderr "$PWD/build/mac-app-stderr.txt" "$app"
sleep 20
check "the app is running" pgrep -f "Notes.app/Contents/MacOS/Notes"
check "it said its window is open" grep -x open build/mac-app-stdout.txt
check "it keeps a store under its identity" test -d "$store"
screencapture -x build/mac-app.png && say "a screenshot is in build/mac-app.png"
say "--- what the app printed"
cat build/mac-app-stdout.txt build/mac-app-stderr.txt >> "$report" 2>/dev/null || true
osascript -e "quit app id \"$identity\"" >/dev/null 2>&1 || true
pkill -f "jebol/macos/package/Notes.app/Contents/MacOS/Notes" || true
check "the app has quit, so nothing of it answers a later firing" sh -c "! pgrep -f 'jebol/macos/package/Notes.app/Contents/MacOS/Notes'"

say "--- an alarm the packaged app sets starts it again when it fires (goal 2e2)"
alarm_app=examples/an-app-that-sets-an-alarm
rm -rf "$alarm_app"
cp -R "$example" "$alarm_app"
rm -rf "$alarm_app/build"
printf 'REBOL []\nalarm %snote [in 70 s] %%note.reb\nprint "set"\nquit\n' "'" > "$alarm_app/main.reb"
printf 'REBOL []\nwrite %%fired.txt "note ran"\nquit\n' > "$alarm_app/note.reb"
(cd "$alarm_app" && ../../gradlew packageMac --console=plain -q) | tee -a "$report"
agent="$HOME/Library/LaunchAgents/jebol.$identity.note.plist"
mkdir -p "$store"
rm -f "$store/fired.txt"
"$alarm_app/build/jebol/macos/package/Notes.app/Contents/MacOS/Notes" >> "$report" 2>&1 || true
check "the app set its alarm as a launchd agent" test -f "$agent"
for waited in $(seq 1 30); do
    [ -f "$store/fired.txt" ] && break
    sleep 5
done
check "the alarm started the app, which ran the alarm's script" grep -q "note ran" "$store/fired.txt"
check "an alarm that fires once leaves no agent behind" test ! -f "$agent"
say "--- what launchd knows of the alarm"
cat "$agent" >> "$report" 2>&1 || say "(no agent file)"
launchctl print "gui/$(id -u)/jebol.$identity.note" >> "$report" 2>&1 || say "(launchd has no job jebol.$identity.note)"
log show --last 5m --style compact --predicate "eventMessage CONTAINS \"jebol.$identity\"" >> "$report" 2>&1 || true
launchctl unload "$agent" >/dev/null 2>&1 || true
rm -f "$agent"
rm -f "$store/fired.txt"
rm -rf "$alarm_app"

say "--- a packaged service is a .pkg that installs a launchd daemon (goal 2e2)"
(cd "$example" && ../../gradlew packageService --console=plain -q) | tee -a "$report"
service_pkg=$(ls "$example"/build/jebol/macos-service/package/*.pkg 2>/dev/null | head -1)
check "the service's .pkg is there" test -f "$service_pkg"
expanded=$(mktemp -d)/pkg
pkgutil --expand-full "$service_pkg" "$expanded" >/dev/null 2>&1 || true
check "it carries a launchd plist that starts the app's launcher" sh -c "grep -rl --include='*.plist' 'ProgramArguments' '$expanded' | xargs grep -l 'Notes'"
check "its install script puts the plist in /Library/LaunchDaemons and loads it" sh -c "grep -rl 'LaunchDaemons' '$expanded' | xargs grep -l 'launchctl'"
say "--- what the service's .pkg holds"
(cd "$expanded" && find . -type f -not -path '*/runtime/*' -not -path '*/Contents/app/*') >> "$report" 2>&1 || true
find "$expanded" -path '*Scripts*' -type f -exec sh -c 'echo "== $1"; cat "$1"' _ {} \; >> "$report" 2>&1 || true

say "--- done; paste build/mac-app-report.txt back, and attach build/mac-app.png"
