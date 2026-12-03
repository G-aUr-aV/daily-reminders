#!/usr/bin/env bash
# Run on a fresh Android 16 AOSP emulator before installing the upgrade/alarm fixtures.
set -euo pipefail

app_apk=${1:?Path to the disposable hardened APK}
test_apk=${2:?Path to its same-signed instrumentation APK}
evidence=${3:?Directory for Backup Manager and instrumentation logs}
package=dev.gaurav.dailyrhythm
test_package=$package.test
transport_settings=backup_local_transport_parameters
local_transport_name=com.android.localtransport/.LocalTransport

mkdir -p "$evidence"
exec > >(tee "$evidence/runner.log") 2>&1
backup_configured=false
backup_attempted=false

fail() {
    printf '%s\n' "$*" >&2
    exit 1
}

package_installed() {
    local paths
    paths=$(adb shell pm path "$1") || return 1
    [[ $paths == package:* ]]
}

cleanup() {
    local status=$?
    if "$backup_configured"; then
        if "$backup_attempted"; then
            adb shell bmgr wipe "$local_transport" "$package" || status=1
        fi
        for target in "$test_package" "$package"; do
            if package_installed "$target"; then
                adb uninstall "$target" || status=1
            fi
        done
        if [[ $prior_parameters == null ]]; then
            adb shell settings delete secure "$transport_settings" || status=1
        else
            printf '%s\n' "$prior_parameters" |
                adb shell 'read -r value; settings put secure backup_local_transport_parameters "$value"' || status=1
        fi
        adb shell bmgr transport "$prior_transport" || status=1
        adb shell bmgr enable "$prior_enabled" || status=1
    fi
    timeout 20 adb logcat -d -t 8000 > "$evidence/device.log" || true
    exit "$status"
}
trap cleanup EXIT

qemu=$(adb shell getprop ro.boot.qemu | tr -d '\r')
sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
printf 'Emulator properties: ro.boot.qemu=%s, sdk=%s\n' "$qemu" "$sdk"
[[ $qemu == 1 && $sdk == 36 ]] || fail 'The backup fixture requires a disposable Android 16 emulator.'
for target in "$package" "$test_package"; do
    if package_installed "$target"; then
        fail "Refusing to change a preinstalled package: $target"
    fi
done

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
# Backup Manager starts its per-user service after user unlock. The transport
# may still be registering when the emulator reports that it has booted.
for (( attempt = 1; attempt <= 30; attempt++ )); do
    transports=$(timeout 8 adb shell bmgr list transports | tr -d '\r' || true)
    local_transport=$(awk -v name="$local_transport_name" '
        $NF == name || $NF == "com.android.localtransport/com.android.localtransport.LocalTransport" {
            print $NF
            exit
        }' <<< "$transports")
    prior_transport=$(awk '$1 == "*" {print $NF; exit}' <<< "$transports")
    if [[ -n $local_transport && -n $prior_transport ]]; then
        break
    fi
    sleep 2
done
printf 'Named backup transports:\n%s\n' "$transports"
printf 'LocalTransport=%s, selected transport=%s\n' "${local_transport:-<unregistered>}" "${prior_transport:-<unset>}"
timeout 12 adb shell 'dumpsys user; bmgr activated; bmgr list transports -c; settings get secure backup_transport; cmd package query-services --brief -a android.backup.TRANSPORT_HOST' > "$evidence/transport-state.log" 2>&1 || true
[[ -n $local_transport ]] || fail "Android did not register $local_transport_name. See transport-state.log."
[[ -n $prior_transport ]] || fail 'Android has no selected transport to restore after testing. See transport-state.log.'
prior_parameters=$(adb shell settings get secure "$transport_settings" | tr -d '\r')
prior_enabled=$(adb shell bmgr enabled | tr -d '\r')
case $prior_enabled in
    'Backup Manager currently enabled') prior_enabled=true ;;
    'Backup Manager currently disabled') prior_enabled=false ;;
    *) fail "Could not read Backup Manager state: $prior_enabled" ;;
esac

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

backup_configured=true
adb shell bmgr transport "$local_transport"
adb shell settings put secure "$transport_settings" 'is_encrypted=true,is_device_transfer=false'
adb shell bmgr enable true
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
