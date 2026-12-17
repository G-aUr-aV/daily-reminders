#!/usr/bin/env bash
# Run on a fresh disposable emulator. The test configures a PIN and installs two same-signed apps.
set -euo pipefail

previous_apk=${1:?Path to the same-signed 0.7.0 APK}
evidence=${2:?Directory for screenshots and device logs}
mkdir -p "$evidence"

collect_evidence() {
    adb pull /sdcard/Android/data/dev.gaurav.dailyrhythm/files/. "$evidence/" >/dev/null 2>&1 || true
    adb logcat -d -t 8000 > "$evidence/device.log" || true
}
trap collect_evidence EXIT

run_device_test() {
    local name=$1
    local count=$2
    local noun=test
    if ((count != 1)); then noun=tests; fi
    shift 2
    adb shell am instrument -w "$@" dev.gaurav.dailyrhythm.test/androidx.test.runner.AndroidJUnitRunner | tee "$evidence/$name.log"
    grep -Fxq "OK ($count $noun)" "$evidence/$name.log"
}

adb shell wm size 720x1280
adb shell wm density 280
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -g "$previous_apk"
adb install app/build/outputs/apk/androidTest/hardened/app-hardened-androidTest.apk
upgrade_ok=true
run_device_test seed 1 -e class dev.gaurav.dailyrhythm.AgendaUpgradeTest -e upgradeStage seed || upgrade_ok=false
if "$upgrade_ok"; then
    adb shell am start -W -n dev.gaurav.dailyrhythm/.MainActivity
    for attempt in {1..5}; do
        if adb exec-out uiautomator dump /dev/tty | grep -F 'Morning reset' >/dev/null; then
            adb exec-out screencap -p > "$evidence/today-baseline-0.7.0.png"
            break
        fi
    done
fi
adb install -r -g app/build/outputs/apk/hardened/app-hardened.apk
if "$upgrade_ok"; then
    run_device_test upgrade 1 -e class dev.gaurav.dailyrhythm.AgendaUpgradeTest -e upgradeStage verify || upgrade_ok=false
fi
adb shell appops set dev.gaurav.dailyrhythm SCHEDULE_EXACT_ALARM allow
adb shell appops set dev.gaurav.dailyrhythm USE_FULL_SCREEN_INTENT allow
journeys_ok=$upgrade_ok
screen_timeout=$(adb shell settings get system screen_off_timeout)
adb shell settings put system screen_off_timeout 600000
if "$upgrade_ok"; then
    run_device_test today-draft 1 -e class dev.gaurav.dailyrhythm.TodayDraftFlowTest -e agendaScenario true || journeys_ok=false
    run_device_test routine-reading 1 -e class dev.gaurav.dailyrhythm.RoutineReadingJourneyTest -e routineReading true || journeys_ok=false
    run_device_test redesign-journeys 5 -e class dev.gaurav.dailyrhythm.RedesignJourneysTest -e redesignJourneys true || journeys_ok=false
    run_device_test library-management 1 -e class dev.gaurav.dailyrhythm.LibraryManagementJourneyTest -e libraryManagement true || journeys_ok=false
    run_device_test reminder-journal 2 -e class dev.gaurav.dailyrhythm.ReminderJournalJourneyTest -e reminderJournalScenario true || journeys_ok=false
fi
if [[ $(adb shell getprop ro.build.version.sdk | tr -d '\r') == 35 ]]; then
    run_device_test calendar-preservation 1 -e class dev.gaurav.dailyrhythm.CalendarPreservationTest -e calendarPreservation true || journeys_ok=false
    if "$upgrade_ok"; then
        run_device_test reminder-import 3 -e class dev.gaurav.dailyrhythm.ReminderImportFlowTest -e reminderImportScenario true || journeys_ok=false
    fi
fi
run_device_test sound-playback 3 -e class dev.gaurav.dailyrhythm.SoundPlaybackDeviceTest -e soundScenario true || journeys_ok=false
adb shell appops set dev.gaurav.dailyrhythm SYSTEM_ALERT_WINDOW deny
run_device_test alarm-banner 1 -e class dev.gaurav.dailyrhythm.AlarmOverlayTest -e overlayAllowed false || journeys_ok=false
adb shell appops set dev.gaurav.dailyrhythm SYSTEM_ALERT_WINDOW allow
run_device_test alarm-overlay 1 -e class dev.gaurav.dailyrhythm.AlarmOverlayTest -e overlayAllowed true || journeys_ok=false
run_device_test foreground 1 -e class dev.gaurav.dailyrhythm.ForegroundReminderTest || journeys_ok=false
if [[ $screen_timeout == null ]]; then
    adb shell settings delete system screen_off_timeout
else
    adb shell settings put system screen_off_timeout "$screen_timeout"
fi
adb shell settings put secure lock_screen_lock_after_timeout 0
adb shell locksettings set-pin 2468
run_device_test locked 1 -e class dev.gaurav.dailyrhythm.LockedReminderTest || journeys_ok=false
"$journeys_ok"
