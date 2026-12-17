# Daily Reminders

<img src="docs/screenshots/icon.png" width="72" height="72" alt="Daily Reminders sunrise alarm icon" />

[![Android checks](https://github.com/G-aUr-aV/daily-reminders/actions/workflows/android.yml/badge.svg?branch=main&event=push)](https://github.com/G-aUr-aV/daily-reminders/actions/workflows/android.yml)

Daily Reminders is an offline Android app for recurring reminders, alarms, readings, and completion history. Version **1.5.9** supports Android 8.0 and later.

- **Today** shows the day's progress and remaining reminders. Mark a routine done, check off its steps, or skip an occurrence. Stopping an alarm leaves the routine pending.
- **Reminders** supports one-time and recurring schedules, including schedules based on office days, work-from-home days, leave, and weekends. Use **Schedule options → Import reminders** to add schedules from an encrypted backup to your existing reminders. Select **Include alarms with built-in sounds** during review to keep ringing alarms and their tones. Sample routines are editable drafts with alerts off.
- **Reading** lets you save a note or quote as one or more passages. Use **Add passage** for a separate card. Each round includes all passages. Tap **Mark done** after the final round to log the time. Undo keeps your reading progress.
- **Duration** sets the calendar event length and the time allowed to finish a timed reminder, even with calendar sync off. A 9 AM reminder with a 15-minute duration counts as late after 9:15 AM. Anytime reminders have no deadline.
- **Alerts** include notifications, ringing alarms, and full-screen alarms. Choose **Full-screen alarm** to open the alarm in Daily Reminders and on the lock screen when Android allows it. To open it automatically over other apps while unlocked, open **Settings → Alerts & sounds → Android alarm permissions → Display over other apps** and grant access to Daily Reminders. Leave access off to keep the banner. You can still tap a ringing notification to open its alarm. Choose a bundled sound, a device tone, or an audio file.
- **History** includes weekly completion charts, outcome corrections, iCalendar export, and a searchable **Journal** for entries saved on individual reminders. Choose **Date range** in the date menu to filter recorded activity, weekly charts, Journal and export together. Optional Calendar integration publishes occurrences and outcomes to a calendar you choose. To exclude a reminder, open it in **Reminders**, turn off **Sync to calendar** and save.
- **Settings → Data & backup** saves encrypted backup files to Google Drive or a local folder. You can also opt in to Android’s automatic encrypted backup, then review recovered reminders and history on Today after reinstalling.

A fresh install starts with an empty plan and Calendar integration off. To start, tap **Add reminder** on Today, enter a title, choose a time and tap **Create reminder**. Set your usual office days in **Settings → Schedule & calendar** if you use day-type schedules.

## Screenshots

<p>
  <a href="docs/screenshots/today.png"><img src="docs/screenshots/today.png" width="23%" alt="Today with two of six reminders completed in light mode" /></a>
  <a href="docs/screenshots/editor.png"><img src="docs/screenshots/editor.png" width="23%" alt="Reminder editor with time, schedule, alert, and Save changes" /></a>
  <a href="docs/screenshots/history.png"><img src="docs/screenshots/history.png" width="23%" alt="History with a seven-day completion chart" /></a>
  <a href="docs/screenshots/today-dark.png"><img src="docs/screenshots/today-dark.png" width="23%" alt="Today in dark mode with two of six reminders completed" /></a>
</p>

<p>
  <a href="docs/screenshots/alarm.png"><img src="docs/screenshots/alarm.png" width="30%" alt="Ringing reminder with its name, time, Done, Snooze, and slide to stop" /></a>
  <a href="docs/screenshots/diagnostics.png"><img src="docs/screenshots/diagnostics.png" width="40%" alt="Alarm diagnostics showing a late alarm that was completed and a second alarm that timed out" /></a>
</p>

These native Compose renders use sample reminders from the Android test suite.

## Develop and verify

Install Android Studio or the Android SDK command-line tools, JDK 21, and Python 3. Select JDK 21 for Gradle, set `ANDROID_HOME` to the SDK location, and install Android SDK Platform 36 and Build Tools 36.0.0.

```sh
sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0"
python3 -m unittest discover -s tools -p 'test_*.py'
./gradlew --no-daemon --console=plain :app:testHardenedUnitTest :app:lintHardened
```

If SDK Manager prompts for licenses, review them with `sdkmanager --licenses`. The checked-in Gradle Wrapper downloads Gradle 9.9.3. Initial build and test setup needs access to the Gradle distribution and dependency repositories. For the Gradle source checks on Windows, use `gradlew.bat`.

Run the two Gradle tasks above for a source-only check. [Development and sideloading](docs/development.md) covers building a signed test APK, preparing a Play App Bundle, and updating an existing installation. [Privacy and permissions](docs/privacy.md) describes local data, Calendar sharing, and Android access.

## Project layout

| Path | Contents |
| --- | --- |
| `app/src/main` | Kotlin, Jetpack Compose UI, Room storage, alarms, Calendar integration, and widget |
| `app/src/test`, `app/src/testHardened` | JVM and Robolectric tests |
| `app/schemas` | Exported Room schemas for migration review |
| `tools` | Packaged APK verifier, policy fixtures, and development signing helper |
| `.github/workflows` | Android CI for pushes to `main` and pull requests |

## Project resources

- [Changelog](docs/Changelog.md)
- [Contributing](.github/CONTRIBUTING.md)
- [Security policy and private reporting](.github/SECURITY.md)

## License

Project-owned source is available under the [MIT License](LICENSE). Third-party dependencies retain their own licenses.
