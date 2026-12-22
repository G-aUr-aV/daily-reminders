# Daily Reminders

<img src="docs/screenshots/icon.png" width="72" height="72" alt="Daily Reminders cat clock icon" />

[![Android checks](https://github.com/G-aUr-aV/daily-reminders/actions/workflows/android.yml/badge.svg?branch=main&event=push)](https://github.com/G-aUr-aV/daily-reminders/actions/workflows/android.yml)
[![Ask DeepWiki](https://img.shields.io/badge/Ask-DeepWiki-4B32C3)](https://deepwiki.com/G-aUr-aV/daily-reminders)

Daily Reminders is an offline Android app for recurring reminders, alarms, readings, and completion history. Version **2.1.1** supports Android 8.0 and later.

Choose from **16 alarm tracks and 10 notification sounds** in **Settings → Alerts & sounds**. In a reminder, use the play button to listen, then tap a title and **Done** to choose it. The [sound guide](docs/sounds.md) covers suggestions, the new recordings and how to change an existing Android notification.

<p>
  <a href="docs/screenshots/today-dark.png"><img src="docs/screenshots/today-dark.png" width="24%" alt="Rooftops at dusk with two completed and four upcoming reminders" /></a>
  <a href="docs/screenshots/christmas.png"><img src="docs/screenshots/christmas.png" width="24%" alt="Christmas with a fox beneath a glowing tree" /></a>
  <a href="docs/screenshots/lagoon.png"><img src="docs/screenshots/lagoon.png" width="24%" alt="Lagoon in daylight with turquoise water and a lighthouse" /></a>
  <a href="docs/screenshots/blossom.png"><img src="docs/screenshots/blossom.png" width="24%" alt="Blossom at night with a crane over a garden bridge" /></a>
</p>

## Using Daily Reminders

- **Settings → Appearance** previews today's progress in Rooftops, Christmas, Lagoon or Blossom. Pick a theme independently of Follow system, Light, Dark or Pure black. All eight scenes are bundled in the app.
- **Today** shows the day's progress and remaining reminders. Tap the illustration or completion count for a week of progress rings. Tap the date for the calendar. Check off a reminder in place, open it to work through its steps or swipe for available actions. Stopping an alarm leaves the routine pending.
- **Reminders** supports one-time and recurring schedules, including schedules based on office days, work-from-home days, leave, and weekends. Use **Reminder options → Import reminders** to add schedules from an encrypted backup to your existing reminders. Select **Include alarms with built-in sounds** during review to keep ringing alarms and their tones. Sample routines are editable drafts with alerts off.
- **Simple, Checklist and Reading** are available in the editor. Choose **Checklist** to add up to 20 steps. Checking the final step logs completion.
- **Reading** lets you save a note or quote as one or more passages. Under **Reading settings**, adjust text size or turn on **One passage at a time**. Use **Add passage** for a separate card. Each round includes all passages. Tap **Mark done** after the final round to log the time. Undo keeps your reading progress.
- **Duration** sets the calendar event length and the time allowed to finish a timed reminder, even with calendar sync off. A 9 AM reminder with a 15-minute duration counts as late after 9:15 AM. Anytime reminders have no deadline.
- **Alerts** include notifications, ringing alarms, and full-screen alarms. Choose **Full-screen alarm** to open the alarm in Daily Reminders and on the lock screen when Android allows it. To open it automatically over other apps while unlocked, open **Settings → Alerts & sounds → Android alarm permissions → Display over other apps** and grant access to Daily Reminders. Leave access off to keep the banner. You can still tap a ringing notification to open its alarm. Choose a bundled sound, a device tone, or an audio file.
- **History** includes weekly completion charts, outcome corrections, iCalendar export, and a searchable **Journal** for entries saved on individual reminders. Choose **Date range** in the date menu to filter recorded activity, weekly charts, Journal and export together. Optional Calendar integration publishes occurrences and outcomes to a calendar you choose. To exclude a reminder, open it in **Reminders**, turn off **Sync to calendar** and save.
- **Home screen widget** shows the day’s progress and upcoming reminders. Tap a title to open it or use the checkmark to finish a routine. A short widget keeps the next reminder visible whenever a row fits. The smallest size shows the count and an Add button.
- **Settings → Data & backup** saves encrypted backup files to Google Drive or a local folder. You can also opt in to Android’s automatic encrypted backup, then review recovered reminders and history on Today after reinstalling.

A fresh install starts with an empty plan and Calendar integration off. To start, tap **Add reminder** on Today, enter a title, choose a time and tap **Create reminder**. Set your usual office days in **Settings → Schedule & calendar** if you use day-type schedules.

## Screenshots

<p>
  <a href="docs/screenshots/today.png"><img src="docs/screenshots/today.png" width="23%" alt="Today with two of six reminders completed in light mode" /></a>
  <a href="docs/screenshots/editor.png"><img src="docs/screenshots/editor.png" width="23%" alt="Reminder editor with time, schedule, alert, and Save changes" /></a>
  <a href="docs/screenshots/history.png"><img src="docs/screenshots/history.png" width="23%" alt="History with a seven-day completion chart" /></a>
  <a href="docs/screenshots/appearance.png"><img src="docs/screenshots/appearance.png" width="23%" alt="Theme gallery with a Christmas preview" /></a>
</p>

<p>
  <a href="docs/screenshots/reading.png"><img src="docs/screenshots/reading.png" width="23%" alt="One passage per page in the reading view" /></a>
  <a href="docs/screenshots/week.png"><img src="docs/screenshots/week.png" width="23%" alt="Week strip with a selected day and progress rings" /></a>
  <a href="docs/screenshots/alarm.png"><img src="docs/screenshots/alarm.png" width="23%" alt="Ringing reminder with its name, time, Done, Snooze, and slide to stop" /></a>
  <a href="docs/screenshots/diagnostics.png"><img src="docs/screenshots/diagnostics.png" width="23%" alt="Alarm diagnostics showing a late alarm that was completed and a second alarm that timed out" /></a>
</p>

<p>
  <a href="docs/screenshots/widget.png"><img src="docs/screenshots/widget.png" width="40%" alt="Rooftops widget with three pending reminders and a progress bar" /></a>
  <a href="docs/screenshots/widget-christmas.png"><img src="docs/screenshots/widget-christmas.png" width="40%" alt="Christmas widget with the next reminder and a shortcut to Today" /></a>
</p>

These Compose and Android widget renders use sample reminders from the test suite.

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
| `tools` | Packaged APK verifier, policy fixtures, development signing helper and original music scores |
| `.github/workflows` | Android CI for pushes to `main` and pull requests |

## Project resources

- [Changelog](docs/Changelog.md)
- [Design system](DESIGN.md) and [adding themes](docs/themes.md)
- [Artwork, icon and type credits](docs/artwork.md)
- [Sounds, instrument credits and rendering](docs/sounds.md)
- [Contributing](.github/CONTRIBUTING.md)
- [Security policy and private reporting](.github/SECURITY.md)

## License

Project-owned source is available under the [MIT License](LICENSE). Third-party dependencies retain their own licenses.
