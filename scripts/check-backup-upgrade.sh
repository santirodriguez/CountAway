#!/usr/bin/env bash
# Run on a fresh, disposable API 33 emulator before search tests.
set -euo pipefail
package=com.santiagorodriguez.countaway
previous="$RUNNER_TEMP/countaway-backup-predecessor"
out=backup-upgrade-evidence
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 33

snapshot() {
    local stage="$1" code="$2" version="$3"
    adb shell dumpsys package "$package" > "$out/$stage-package.txt"
    grep -Eq "versionCode=$code([[:space:]]|$)" "$out/$stage-package.txt"
    awk -v expected="versionName=$version" '$1 == expected { found=1 } END { exit !found }' "$out/$stage-package.txt"
    adb shell am instrument -w -e class "$package.data.BackupUpgradeInstrumentedTest" \
        -e upgradeStage "$stage" "$package.test/androidx.test.runner.AndroidJUnitRunner" \
        | tee "$out/$stage.txt"
    grep -Eq '^OK \(1 test\)' "$out/$stage.txt"
    adb exec-out run-as "$package" cat "files/export-$stage.json" > "$out/$stage.json"
}

adb install "$previous/app/build/outputs/apk/debug/app-debug.apk"
adb install "$previous/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
snapshot before 20 1.3.1
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
snapshot after 21 1.3.2
python3 -B scripts/upgrade-v124-fixture.py verify "$out/before.json" "$out/after.json" \
    --schema 11 --predecessor 1.3.1 | tee "$out/verified.txt"

# Isolate the subsequent search suite only after both exports were verified.
adb uninstall "$package.test"
adb uninstall "$package"
