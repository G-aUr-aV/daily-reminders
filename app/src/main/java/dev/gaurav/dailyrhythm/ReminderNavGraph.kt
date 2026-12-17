package dev.gaurav.dailyrhythm

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute

/** The graph is stable across storage updates. Its slots always invoke the latest screen state. */
@Composable
internal fun ReminderSession.ReminderNavGraph(
    dashboard: @Composable (Int, String) -> Unit,
    settingsScreen: @Composable () -> Unit,
    settingsCategoryScreen: @Composable (SettingsCategory) -> Unit,
    editorScreen: @Composable (EditReminderRoute) -> Unit,
    ritualScreen: @Composable (RitualRoute) -> Unit
) {
    val current = currentAlert
    val activeAlarmTitle = remember(current, revision) {
        current?.let { alert -> runCatching { bridge.ringing(alert)?.first?.title }.getOrNull() }
    }
    val dashboardContent by rememberUpdatedState(dashboard)
    val settingsContent by rememberUpdatedState(settingsScreen)
    val settingsCategoryContent by rememberUpdatedState(settingsCategoryScreen)
    val editorContent by rememberUpdatedState(editorScreen)
    val ritualContent by rememberUpdatedState(ritualScreen)
    val readingDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    CompositionLocalProvider(LocalActiveAlarmTitle provides activeAlarmTitle) {
        NavHost(nav, startDestination = TodayRoute,
            enterTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeIn(tween(160)) + if (direction == null) slideInVertically(tween(200)) { it / 20 }
                else slideInHorizontally(tween(200)) { direction * readingDirection * it / 15 }
            },
            exitTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeOut(tween(120)) + if (direction == null) ExitTransition.None
                else slideOutHorizontally(tween(165)) { -direction * readingDirection * it / 22 }
            },
            popEnterTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeIn(tween(150)) + if (direction == null) EnterTransition.None
                else slideInHorizontally(tween(185)) { direction * readingDirection * it / 15 }
            },
            popExitTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeOut(tween(115)) + if (direction == null) slideOutVertically(tween(160)) { it / 20 }
                else slideOutHorizontally(tween(160)) { -direction * readingDirection * it / 22 }
            }) {
            composable<TodayRoute> { dashboardContent(0, it.id) }
            composable<RemindersRoute> { dashboardContent(1, it.id) }
            composable<ReminderImportRoute> {
                ReminderImportScreen(activeSession, { alarmOpen = true }, onBack = { nav.popBackStack() }, onToday = {
                    selection.day = null
                    nav.navigate(TodayRoute) { popUpTo<RemindersRoute>() }
                })
            }
            composable<HistoryRoute> { dashboardContent(2, it.id) }
            composable<SettingsRoute> { settingsContent() }
            composable<SettingsCategoryRoute> { settingsCategoryContent(it.toRoute<SettingsCategoryRoute>().category) }
            composable<EditReminderRoute> { editorContent(it.toRoute()) }
            composable<RitualRoute> { ritualContent(it.toRoute()) }
        }
    }
}

private fun agendaRouteDirection(from: NavDestination, to: NavDestination): Int? {
    fun tab(destination: NavDestination): Int? = when {
        destination.hasRoute<TodayRoute>() -> 0
        destination.hasRoute<RemindersRoute>() -> 1
        destination.hasRoute<HistoryRoute>() -> 2
        else -> null
    }
    val previous = tab(from)
    val next = tab(to)
    return when {
        previous != null && next != null -> next.compareTo(previous)
        from.hasRoute<SettingsRoute>() && to.hasRoute<SettingsCategoryRoute>() -> 1
        from.hasRoute<SettingsCategoryRoute>() && to.hasRoute<SettingsRoute>() -> -1
        else -> null
    }
}
