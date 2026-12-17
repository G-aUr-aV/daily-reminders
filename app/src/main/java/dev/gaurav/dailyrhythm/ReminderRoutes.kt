package dev.gaurav.dailyrhythm

import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable

@Serializable internal object TodayRoute
@Serializable internal object RemindersRoute
@Serializable internal object ReminderImportRoute
@Serializable internal object HistoryRoute
@Serializable internal object SettingsRoute
@Serializable internal data class SettingsCategoryRoute(val category: SettingsCategory)
@androidx.annotation.Keep
@Serializable internal enum class SettingsCategory(val title: String) {
    APPEARANCE("Appearance"),
    ALERTS("Alerts & sounds"),
    SCHEDULE("Schedule & calendar"),
    BACKUP("Data & backup")
}
@Serializable internal data class EditReminderRoute(
    val item: String?, val date: String, val sample: String? = null,
    val draftTitle: String? = null, val draftTime: String? = null, val draftAnytime: Boolean = false,
    val cloneOf: String? = null
)
@Serializable internal data class RitualRoute(val occurrence: String, val day: String? = null)

internal fun NavHostController.showTab(index: Int) {
    // View Today after an import keeps the library underneath so Back restores it.
    if (currentDestination?.hasRoute<TodayRoute>() == true &&
        previousBackStackEntry?.destination?.hasRoute<RemindersRoute>() == true) {
        if (index == 0) return
        popBackStack()
        if (index == 1) return
    }
    val options: androidx.navigation.NavOptionsBuilder.() -> Unit = {
        popUpTo<TodayRoute>()
        launchSingleTop = true
    }
    when (index) {
        0 -> navigate(TodayRoute, options)
        1 -> navigate(RemindersRoute, options)
        2 -> navigate(HistoryRoute, options)
    }
}

internal fun NavHostController.editReminder(id: String?, date: LocalDate, sample: ReminderSample? = null) {
    navigate(EditReminderRoute(id, date.toString(), sample?.name)) { launchSingleTop = true }
}

internal fun NavHostController.editInlineReminder(date: LocalDate, title: String, time: LocalTime?, anytime: Boolean) {
    navigate(EditReminderRoute(null, date.toString(), draftTitle = title, draftTime = time?.toString(), draftAnytime = anytime)) {
        launchSingleTop = true
    }
}
