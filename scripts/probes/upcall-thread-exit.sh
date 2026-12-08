#!/bin/bash
set -uo pipefail

host=${WINDOWS_HOST:?the Windows machine as user@address}
jdk=${PROBE_JDK:-jdk-25.0.5.10002-hotspot}
seconds=${1:?seconds to run}
shift
java="C:\\Program Files\\Eclipse Adoptium\\$jdk\\bin\\java.exe"
here=$(cd "$(dirname "$0")" && pwd)
log=$(mktemp)

ssh -o BatchMode=yes "$host" "powershell -NoProfile -Command \"New-Item -ItemType Directory -Force C:\\Users\\\$env:USERNAME\\upcall-probe | Out-Null\"" 2>/dev/null
scp -q "$here/upcall-thread-exit.java" "$host:upcall-probe/UpcallThreadExit.java"
ssh -o BatchMode=yes "$host" "cd upcall-probe && \"$java\" --enable-native-access=ALL-UNNAMED -Xmx256m UpcallThreadExit.java $seconds $*" > "$log" 2>/dev/null &

last=""
quiet=0
while true; do
    sleep 1
    now=$(tail -n 1 "$log")
    if [ "$now" = "$last" ]; then quiet=$((quiet + 1)); else quiet=0; last=$now; fi
    case "$now" in
    *"no hang"*) echo "$(head -n 1 "$log") -- no hang in $seconds seconds"; rm -f "$log"; exit 0 ;;
    *Exception* | *rror*) cat "$log"; rm -f "$log"; exit 2 ;;
    esac
    if [ "$quiet" -ge 15 ]; then
        pid=$(head -n 1 "$log" | awk '{print $2}')
        echo "$(head -n 1 "$log") -- FROZE after: $now"
        ssh -o BatchMode=yes "$host" "taskkill /F /PID $pid" >/dev/null 2>&1
        rm -f "$log"
        exit 1
    fi
done
