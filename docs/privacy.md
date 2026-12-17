# Privacy and permissions

Daily Reminders keeps reminders, completion history, settings, and imported sounds in Android app-private storage. The app has no Internet permission, built-in account, telemetry, or server. Automatic backup is off by default. Android’s standard file and database backup rules exclude all domains. If you opt in, the app supplies one password-encrypted archive to Android Backup.

| Android access | Use |
| --- | --- |
| Notifications | Reminder alerts and controls for a ringing alarm |
| Alarms & reminders | Exact scheduling for alerts configured to use it |
| Full-screen notifications | Present a configured ringing alarm on the lock screen where Android allows it |
| Display over other apps | Optional access to show controls for a ringing full-screen alarm over other apps while unlocked |
| Calendar read and write | Select a calendar, reconcile app-owned events, and publish planned times and outcomes when enabled |
| Boot broadcasts, foreground audio service, wake lock, vibration | Restore future schedules and deliver and control configured ringing alarms |

**Display over other apps** applies to all reminders set to **Full-screen alarm** on this device. Manage it in **Settings → Alerts & sounds → Android alarm permissions**. Without this access, Android handles the alarm notification while you use another app.

The full-screen alarm shows the current reminder name by default. To hide it, turn off **Settings → Alerts & sounds → Show alarm names on lock screen**. Checklist contents stay private while locked. Android’s lock-screen settings control notification visibility. The redacted notification uses a generic title. A person holding the locked phone can complete or snooze the currently displayed routine if Android shows its controls.

Sound suggestions use the reminder’s title, category and format on this device. The Android file picker grants access to the selected sound, backup or export file. Imported audio stays in private app storage.

**Save to phone** copies one bundled notification tone to shared storage. Android 10 and later use the Notifications folder. On Android 8 and 9 you choose the destination in the file picker. Other apps with access to that location can read the WAV file. Its name and contents contain only the bundled sound. Removing the app can leave this copy on the phone.

Calendar integration writes to Android's Calendar Provider. If the selected calendar is attached to a synced account, its provider can upload the events to that account. Calendar integration is off on a fresh install.

Once you connect a calendar, reminders sync by default. In **Reminders**, open a reminder and use **Sync to calendar**. Saving with the switch off removes upcoming events for that reminder on the next successful sync and preserves events that already started. Local alerts, history and manual exports are independent of this switch.

When you turn sync back on, the next scheduled start after you save is included. An Anytime reminder starts at local midnight. Dates missed while sync was off stay out of the calendar. Backups and reminder imports preserve each reminder’s sync choice. Older backups default to on.

## Exports and restore

**History → Export** creates an unencrypted iCalendar file at the location you choose. It can contain reminder titles, planned times, and outcomes. Treat it as personal data.

**Settings → Data & backup → Export encrypted backup** creates a password-protected `.drbackup` using AES-GCM. In Android’s file picker, choose Google Drive to keep a copy in your account, or choose another location. After reinstalling, pick that file under **Restore from backup**, enter its password, then review the contents and confirm. The manual file includes reminders, repeat rules, reports, backed-up app settings and imported sounds.

**Reminders → Reminder options (⋮) → Import reminders** opens the same encrypted files and adds the schedules you select. A timed reminder can start today if its time is still ahead and its repeat rule matches. Imported schedules use the calendar already connected on the phone. Alerts start off unless you select **Include alarms with built-in sounds** during review. This option copies ringing alarms with bundled tones for selected reminders. Notifications, device tones, private audio, snoozes and history stay out of the import.

**Automatic encrypted backup** uses Android’s backup service on supported devices. It requires an encryption-capable cloud backup service, such as Google Backup on a supported phone with a screen lock. Android chooses when it runs and which snapshot it offers on reinstall. Restore depends on the account, backup set, and app signing identity Android recognizes. If Android delivers a snapshot, Today shows **Restore recovered backup**. Enter the password you set and confirm after reviewing the contents. Store the password somewhere accessible after a reinstall. The app uses Android Keystore to wrap the local password used to prepare future snapshots. The password and its wrapping key stay on the source device.

Automatic backups cover reminders, history, and backed-up app settings. They use a built-in alarm tone in place of imported audio to fit Android’s backup quota. Use a manual file to keep imported audio. Restore replaces reminders and history after confirmation and keeps existing sound files within the library limit. Recheck Android alarm and notification permissions, device tones, and Calendar connections on the restored installation. Upcoming alarms are scheduled again based on the restored plan. In-flight alarm sessions and snoozes belong to the original installation. These backups provide recovery snapshots. Edits on one device do not update another live installation.

Uninstalling or clearing storage deletes the app's local data. Files you exported and events already written to a calendar can remain outside app storage.
