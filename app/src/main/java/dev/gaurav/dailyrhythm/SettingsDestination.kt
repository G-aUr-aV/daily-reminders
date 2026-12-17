package dev.gaurav.dailyrhythm

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun ReminderSession.SettingsDestination(
    category: SettingsCategory, access: AlertAccessState,
    appearance: Appearance, onAppearanceChange: ((Appearance) -> Unit)?
) {
    val storageRevision by preferences.changes.collectAsStateWithLifecycle()
    QuietRoute(category.title, { nav.popBackStack() }, activeSession, { alarmOpen = true }, largeHeader = true) {
        when (category) {
            SettingsCategory.APPEARANCE -> {
                val todayPreview = remember(localToday, revision, storageRevision) {
                    planner.agenda(localToday)
                }
                AppearanceScreen(appearance, todayPreview.progress(false), onAppearanceChange?.let { save ->
                    { mode -> runCatching { save(mode) }.onFailure { notice = "Couldn’t save appearance. Try again." } }
                }) { edition ->
                    runCatching { edition.save(preferences) }.onFailure { notice = "Couldn’t save theme. Try again." }
                }
            }
            SettingsCategory.ALERTS -> AlertSettings(preferences, planner, bridge, access.notificationsAllowed,
                access.exactAllowed, storageRevision, ::mutate)
            SettingsCategory.SCHEDULE -> ScheduleSettings(planner, localToday, revision, ::mutate)
            SettingsCategory.BACKUP -> BackupSettings(::refreshAfterBackupRestore)
        }
    }
}
