#!/bin/sh
set -eu

package=org.icegram.messenger
command -v adb >/dev/null 2>&1 || { echo 'adb is required; no device measurement was made' >&2; exit 1; }
adb get-state >/dev/null
if [ "${1:-}" = reset ]; then
    adb shell dumpsys gfxinfo "$package" reset
    exit 0
fi
output=${1:-"$HOME/storage/shared/Download/IceGram-xray-measurements-$(date -u +%Y%m%dT%H%M%SZ)"}
mkdir "$output"
adb shell dumpsys gfxinfo "$package" framestats > "$output/gfxinfo.txt"
adb shell dumpsys meminfo "$package" > "$output/meminfo-main.txt"
if adb shell pidof "$package:xray" > "$output/pid-xray.txt"; then
    adb shell dumpsys meminfo "$package:xray" > "$output/meminfo-xray.txt"
else
    printf '%s\n' 'Xray process not running; no Xray memory result' > "$output/meminfo-xray.txt"
fi
if adb shell pidof "$package:xray_probe" > "$output/pid-probe.txt"; then
    adb shell dumpsys meminfo "$package:xray_probe" > "$output/meminfo-probe.txt"
else
    printf '%s\n' 'Probe process not running (expected between checks)' > "$output/meminfo-probe.txt"
fi
if ! adb shell dumpsys batterystats --charged "$package" > "$output/batterystats.txt"; then
    printf '%s\n' 'batterystats unavailable; no battery claim' > "$output/batterystats.txt"
fi
printf 'Captured raw device measurements: %s\n' "$output"
