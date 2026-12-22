# Development and sideloading

The project uses Gradle 9.9.3, Android Gradle Plugin 9.5.3, Kotlin, Compose, and Room. The application ID is `dev.gaurav.dailyrhythm` and version 2.1.1 has version code 39. Follow the [README](../README.md#develop-and-verify) to set up the SDK and run the source checks.

## Changing a sound

The [sound guide](sounds.md) lists the score files, recording sources, render commands and Android playback checks. Android builds use the checked-in masters. Keep saved alarm keys and notification resource names stable across updates.

## Changing a screen

The main package is `app/src/main/java/dev/gaurav/dailyrhythm`. Start with the narrowest owner below. The product and interaction principles live in [DESIGN.md](../DESIGN.md).

| Change | Starting point | Regression check |
| --- | --- | --- |
| Theme, preview or art | [Theme guide](themes.md), `ThemeCatalog`, `SceneArt` | `ThemeCatalogTest`, `DailyRemindersWidgetTest` |
| Launcher mark and monochrome mask | `res/mipmap-anydpi/ic_launcher.xml`, `ic_daytide_mark`, `ic_agenda_mono` | `LauncherIconTest` on Android 8 and 13 |
| Today and widget totals, launcher sizing | `DayProgress`, `DailyRemindersWidget`, `res/layout/reminder_widget*.xml` | `DailyRemindersWidgetTest`, `HorizonNativeScreenTest` |
| Back behavior, intent routing, restored state | `DailyRhythmApp`, `ReminderNavGraph`, `ReminderSelection` | `QuietActiveWindowTest`, `RedesignJourneysTest` |
| Today, week browsing, quick entry | `TodayScreen`, `DayOverview`, `AgendaTimeline`, `QuickCapture` | `HorizonNativeScreenTest`, `TodayDraftFlowTest` |
| Search, time labels, reordering and row actions | `ScheduleScreen`, `ReminderBoard` | `HorizonNativeScreenTest`, `RedesignJourneysTest`, `LibraryManagementJourneyTest` |
| Editing a series or an occurrence | `EditorDestination`, `ReminderEditorScreen`, `ReminderFormat`, `OccurrenceSheet` | `ReminderPresentationTest`, `QuietNativeScreenTest`, `OccurrenceRegressionTest` |
| Retaining dates, filters and scroll | `ScheduleScreen`, `HistoryScreen`, `HistoryBrowser` | `ReminderJournalVisualTest`, `RedesignJourneysTest` |
| Reading, checklist progress | `ReadingScreen`, `OccurrenceSheet`, `FlexiblePlan` | `RoutineReadingJourneyTest`, `HorizonNativeScreenTest` |
| Completion and alerts | `ReminderSession`, `FlexiblePlan`, `LiveReminders`, `RingingService` | `FlexiblePlannerTest`, `LiveRemindersTest`, `RingingServiceTest` |

`ReminderSession` is scoped to the activity's composition. Its mutation helper refreshes the planner before a write, updates the UI and requests synchronization. Keep persisted rules in the planner. Preserve each screen’s draft and filter state through navigation separately. Test the change with a compact phone, large text, a tablet and landscape. The screenshot tests write native Android frames to `app/build/reports/quiet-native/`. The real-device journey script changes system settings and belongs on a disposable emulator.

## Build an APK

Use a Linux or macOS shell for the APK verification commands. Install **Android SDK Command-line Tools (latest)** using SDK Manager. The verifier uses `cmdline-tools/latest/bin/apkanalyzer` and Build Tools 36.0.0 under `ANDROID_HOME`. The packaging task builds the non-debuggable `hardened` variant and requires an explicit opt-in and signing credentials.

For a clean install on a test device, create a development key in a new private directory outside the checkout. In a Bash shell:

```sh
python3 tools/new_development_key.py "$HOME/.daily-rhythm-test-signing"
source "$HOME/.daily-rhythm-test-signing/signing.env"
./gradlew --no-daemon --console=plain -PallowFreshDevelopmentApk=true :app:verifyHardenedApk
```

If you already have the development key for an installed copy, use its existing private environment file. The build reads four variables:

| Variable | Purpose |
| --- | --- |
| `DAILY_RHYTHM_KEYSTORE` | Absolute path to the existing keystore |
| `DAILY_RHYTHM_STORE_PASSWORD` | Keystore password |
| `DAILY_RHYTHM_KEY_ALIAS` | Key alias |
| `DAILY_RHYTHM_KEY_PASSWORD` | Key password |

Keep these values and the keystore in private storage outside the checkout. Back up the signing identity securely if you need to issue future updates. GitHub Actions uses a temporary key per build and runs the package checks without uploading an APK. See the [Android signing guide](https://developer.android.com/studio/publish/app-signing).

The APK is at `app/build/outputs/apk/hardened/app-hardened.apk`. The verifier checks the compiled manifest, exact permission allowlist, exposed components, backup and network rules, signature, ZIP integrity, and alignment. It writes reports to `app/build/reports/offline-verification/`. For signer comparison, use the SDK tools:

```sh
apk=app/build/outputs/apk/hardened/app-hardened.apk
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs "$apk"
```

## Update and recover

Android requires the same signing identity and a compatible version code for an in-place update. Compare signing certificate SHA-256 fingerprints with the APK already installed. With the correct signer and Android Platform-Tools available, install the update with `adb install -r "$apk"`.

Before upgrading, create an encrypted backup in **Settings → Data & backup** if the installed version offers it. Version 0.7.0 imports older reminder data into Room on first use. Clearing app storage or uninstalling erases the local copy. Restore from a saved `.drbackup` or review the encrypted snapshot offered by Android Backup after reinstalling. Use a separate test device for an APK signed with a new key.

## Release checks

Use an emulator or spare phone for fresh-install testing, and use a physical phone for behavior that depends on device policy:

1. On a fresh install, create a reminder and confirm that alarms and Calendar access are requested when needed.
2. Upgrade a same-signed test installation containing reminders, history, and imported audio. Check that the records survive and that future alarms are scheduled.
3. Test ringing on a locked phone, Doze, reboot, and notification or exact-alarm access changes. Check that Stop, Snooze, and Done have distinct effects.
4. Verify audio from the phone's picker, backup round-trip with imported audio, and Calendar updates in a dedicated test calendar, including propagation to the linked provider if enabled.
5. Check dark and light themes, large text, gesture navigation, and the widget on representative Android versions.

### Diagnosing an emulator alarm timeout

On a slow emulator, automatic time correction can jump past an alarm while a test is waiting. Compare the time-change counter and timestamps in `adb shell dumpsys alarm` before and after the run. On Android 11 the relevant fields are `Num time change events`, `mLastTimeChangeClockTime` and `mLastTimeChangeRealtime`. Check the app's alarm diagnostics at the same time.

If a time change crossed the trigger, repeat the same test on the disposable emulator with automatic date and time temporarily off. Restore the original setting afterward. A clock change deliberately rebuilds future alarms and skips elapsed triggers. [LiveRemindersTest](../app/src/test/java/dev/gaurav/dailyrhythm/LiveRemindersTest.kt) checks that rule separately from delivery.

## Play App Bundle

From the checkout, run the release task with its explicit opt-in.

```sh
./gradlew -PallowPlayBundle=true :app:bundleRelease
```

The unsigned bundle at `app/build/outputs/bundle/release/app-release.aab` targets API 36. Sign it with your registered Play upload key using Android Studio or JDK jarsigner. Keep your upload key outside the checkout. The disposable test APK uses a separate identity.

Use a Play Console internal test track to verify delivery and an update under Play App Signing. Complete the store listing, privacy and Data safety declarations, full-screen intent and foreground service declarations, and any account-specific testing requirements before production submission. [Android app signing](https://developer.android.com/studio/publish/app-signing) · [Play target requirements](https://support.google.com/googleplay/android-developer/answer/11926878)

Commit source, tests, and Room schema changes together. When preparing an update, set the release version name, increment the version code, and update both values in the APK verifier and its fixtures. Name the verified sideload file `Daily-Reminders-<versionName>.apk`. Use pull requests and check the Android workflow before merging future changes.
