package dev.gaurav.dailyrhythm

import android.content.Intent
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import java.time.*

/** Own the navigation controller, cross-tab state, and incoming intents here. Screens own their UI. */
@Composable
internal fun DailyRhythmApp(
    openOccurrence: String? = null,
    openCreator: Intent? = null,
    notificationRequest: Intent? = null,
    onIntentOpened: () -> Unit = {},
    appearance: Appearance = Appearance.SYSTEM,
    onAppearanceChange: ((Appearance) -> Unit)? = null
) {
    val context = LocalContext.current
    val loaded = remember { runCatching { FlexiblePlanner(Preferences(context)) { LocalDate.now() } } }
    if (loaded.isFailure) {
        val message = loaded.exceptionOrNull()?.message ?: "Planning data unavailable. Existing data was not reset."
        LoadError("$message\nClose and reopen after checking device storage. No automatic reset is offered.")
        return
    }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val ringing = RingingService.presentation.collectAsStateWithLifecycle()
    val selection = rememberSaveable(saver = ReminderSelection.Saver) { ReminderSelection() }
    val session = remember(context, nav) {
        ReminderSession(context, loaded.getOrThrow(), nav, scope, selection, ringing)
    }
    session.ObserveReminders()
    session.HandleIntents(openOccurrence, openCreator, notificationRequest, onIntentOpened)
    session.MainScreens(appearance, onAppearanceChange)
}

@Composable
private fun ReminderSession.MainScreens(appearance: Appearance, onAppearanceChange: ((Appearance) -> Unit)?) {
    val currentRoute by nav.currentBackStackEntryAsState()
    val tab = when {
        currentRoute?.destination?.hasRoute<RemindersRoute>() == true -> 1
        currentRoute?.destination?.hasRoute<HistoryRoute>() == true -> 2
        else -> 0
    }
    val schedules = rememberSaveable(saver = ScheduleBrowser.Saver) { ScheduleBrowser() }
    val history = rememberSaveable(saver = HistoryBrowser.Saver) { HistoryBrowser() }
    val historyState = rememberSaveableStateHolder()
    val todayScroll = rememberScrollState()
    val planScroll = rememberScrollState()
    val libraryReorderScroll = rememberScrollState()
    val historyScroll = rememberLazyListState()
    val weeksScroll = rememberLazyListState()
    val access = rememberAlertAccess()
    AppDialogs(tab, history, todayScroll)
    ReminderNavGraph(
        dashboard = { page, entryId ->
            val active = currentRoute?.id == entryId
            if (active) SaveNotice(entryId)
            when (page) {
                0 -> TodayScreen(todayScroll, access, active)
                1 -> ScheduleScreen(schedules, planScroll, libraryReorderScroll, access, active)
                2 -> HistoryScreen(history, historyScroll, weeksScroll, historyState, active)
            }
        },
        settingsScreen = {
            QuietRoute("Settings", { nav.popBackStack() }, activeSession, { alarmOpen = true }, largeHeader = true) {
                SettingsHome(appearance, !legacyStore.remindersEnabled, planner.dayType(localToday)) {
                    nav.navigate(SettingsCategoryRoute(it))
                }
            }
        },
        settingsCategoryScreen = { SettingsDestination(it, access, appearance, onAppearanceChange) },
        editorScreen = { EditorDestination(it, access) },
        ritualScreen = { ReadingDestination(it) }
    )
}

@Composable
private fun ReminderSession.HandleIntents(
    openOccurrence: String?, openCreator: Intent?, notificationRequest: Intent?, onIntentOpened: () -> Unit
) {
    LaunchedEffect(openCreator) {
        if (openCreator != null) {
            if (nav.currentDestination?.hasRoute<EditReminderRoute>() != true) nav.editReminder(null, localToday)
            onIntentOpened()
        }
    }
    LaunchedEffect(openOccurrence, notificationRequest) {
        if (openOccurrence != null && openOccurrence.length < 256) runCatching {
            val (_, anchor) = FlexiblePlanner.parts(openOccurrence)
            val target = planner.state.changes[openOccurrence]?.lastOrNull()?.date ?: anchor
            val occurrence = planner.occurrences(target).firstOrNull { it.id == openOccurrence }
            if (occurrence != null) {
                selection.day = target
                // Preserve any editor draft underneath a notification opened from the system.
                if (nav.currentDestination?.hasRoute<EditReminderRoute>() != true &&
                    nav.currentDestination?.hasRoute<RitualRoute>() != true) nav.showTab(0)
                when {
                    notificationRequest?.action == AndroidLivePlatform.OPEN_SNOOZE -> {
                        snoozeAlert = bridge.state().active[openOccurrence]
                    }
                    bridge.config(occurrence.itemId).ringing && openOccurrence in bridge.state().active -> alarmOpen = true
                    occurrence.version.kind == ItemKind.RITUAL -> openReading(openOccurrence, occurrence.date)
                    else -> selection.detail = openOccurrence
                }
            }
            if (notificationRequest != null) onIntentOpened()
        }
    }
}
