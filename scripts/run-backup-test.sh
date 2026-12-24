#!/usr/bin/env bash
set -euo pipefail

root="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
cd "$root"
adb="${ANDROID_HOME:?Set ANDROID_HOME with scripts/env.sh}/platform-tools/adb"
serial="${1:?Usage: run-backup-test.sh SERIAL}"

"$adb" -s "$serial" install -r \
    controller/build/outputs/apk/debug/controller-debug.apk >/dev/null
"$adb" -s "$serial" install -r \
    controller/build/outputs/apk/androidTest/debug/controller-debug-androidTest.apk >/dev/null
output="$(timeout --signal=TERM --kill-after=5s 180s "$adb" -s "$serial" \
    shell am instrument -r -w -e backupOnly true \
    dev.smallwright.controller.test/dev.smallwright.controller.ArtifactPolicyInstrumentation \
    | tr -d '\r')"
printf '%s\n' "$output"
if [ "$(grep -c '^INSTRUMENTATION_CODE: -1$' <<< "$output")" != 1 ] ||
   ! grep -Fq 'Backup: deleted project restored with its source, key and version' \
        <<< "$output"; then
    echo 'Backup Android runtime probe failed.' >&2
    exit 1
fi
