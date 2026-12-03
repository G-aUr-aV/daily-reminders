#!/usr/bin/env bash
# Run on a fresh Android 16 AOSP emulator before installing the upgrade/alarm fixtures.
set -euo pipefail

app_apk=${1:?Path to the disposable hardened APK}
test_apk=${2:?Path to its same-signed instrumentation APK}
evidence=${3:?Directory for Backup Manager and instrumentation logs}
package=dev.gaurav.dailyrhythm
test_package=$package.test
transport_settings=backup_local_transport_parameters

[[ $(adb shell getprop ro.boot.qemu | tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.build.version.sdk | tr -d '\r') == 36 ]]
for target in "$package" "$test_package"; do
    if adb shell pm path "$target" | grep -q '^package:'; then
        printf 'Refusing to change a preinstalled package: %s\n' "$target" >&2
        exit 1
    fi
done

mkdir -p "$evidence"
transports=$(adb shell bmgr list transports | tr -d '\r')
local_transport=$(awk '/com\.android\.localtransport|android\/com\.android\.internal\.backup\.LocalTransport/ {print $NF; exit}' <<< "$transports")
prior_transport=$(awk '$1 == "*" {print $NF; exit}' <<< "$transports")
prior_parameters=$(adb shell settings get secure "$transport_settings" | tr -d '\r')
prior_enabled=$(adb shell bmgr enabled | tr -d '\r')
[[ -n $local_transport && -n $prior_transport ]]
case $prior_enabled in
    'Backup Manager currently enabled') prior_enabled=true ;;
    'Backup Manager currently disabled') prior_enabled=false ;;
    *) printf 'Could not read Backup Manager state: %s\n' "$prior_enabled" >&2; exit 1 ;;
esac

backup_attempted=false
cleanup() {
    local status=$?
    adb logcat -d -t 8000 > "$evidence/device.log" || true
    if "$backup_attempted"; then
        adb shell bmgr wipe "$local_transport" "$package" || status=1
    fi
    for target in "$test_package" "$package"; do
        if adb shell pm path "$target" | grep -q '^package:'; then
            adb uninstall "$target" || status=1
        fi
    done
    if [[ $prior_parameters == null ]]; then
        adb shell settings delete secure "$transport_settings" || status=1
    else
        adb shell settings put secure "$transport_settings" "$prior_parameters" || status=1
    fi
    adb shell bmgr transport "$prior_transport" || status=1
    adb shell bmgr enable "$prior_enabled" || status=1
    exit "$status"
}
trap cleanup EXIT

run_stage() {
    local stage=$1
    adb shell am instrument -w -e class "$package.AndroidCloudBackupDeviceTest" \
        -e backupStage "$stage" "$test_package/androidx.test.runner.AndroidJUnitRunner" |
        tee "$evidence/$stage.log"
    grep -Fq 'OK (1 test)' "$evidence/$stage.log"
}

# Instrumentation stops the target after each phase. Launch and background it
# again so Android can bind the backup agent without treating it as stopped.
background_target() {
    adb shell am start -W -n "$package/.MainActivity"
    adb shell input keyevent KEYCODE_HOME
}

adb shell bmgr transport "$local_transport"
adb shell settings put secure "$transport_settings" 'is_encrypted=true,is_device_transfer=false'
adb shell bmgr enable true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install "$app_apk"
adb install "$test_apk"

run_stage source
background_target
backup_attempted=true
adb shell bmgr backupnow "$package" | tee "$evidence/backupnow.log"
grep -Fq "Package $package with result: Success" "$evidence/backupnow.log"
adb shell bmgr list sets | tee "$evidence/restore-sets.log"
token=$(awk '$1 ~ /^[[:xdigit:]]+$/ && $2 == ":" {print $1; exit}' "$evidence/restore-sets.log")
[[ -n $token ]]

adb shell pm clear "$package" | tee "$evidence/clear.log"
grep -Fq Success "$evidence/clear.log"
run_stage target
background_target
adb shell bmgr restore "$token" "$package" | tee "$evidence/restore.log"
grep -Fq 'restoreFinished: 0' "$evidence/restore.log"
run_stage verify
