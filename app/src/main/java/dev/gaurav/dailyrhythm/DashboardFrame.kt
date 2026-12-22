package dev.gaurav.dailyrhythm

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Only the top entry may present a save action. It expires as soon as the user leaves. */
@Composable
internal fun ReminderSession.SaveNotice(entryId: String) {
    val feedback = saveFeedback?.takeIf { it.entryId == entryId }
    LaunchedEffect(feedback) {
        if (feedback == null) return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(feedback)
        if (nav.currentBackStackEntry?.id != entryId || saveFeedback !== feedback) return@LaunchedEffect
        saveFeedback = null
        if (result != SnackbarResult.ActionPerformed) return@LaunchedEffect
        val reminderId = feedback.reminderId
        if (reminderId !in planner.state.items || reminderId in planner.state.deleted) return@LaunchedEffect
        when (feedback.notice) {
            ReminderSaveNotice.CREATED -> {
                val next = planner.nextDates(reminderId, feedback.starts, count = 1).firstOrNull()
                val occurrence = next?.let { day -> planner.occurrences(day).firstOrNull { it.itemId == reminderId && it.scheduled } }
                if (occurrence != null) {
                    selection.day = occurrence.date.takeUnless { it == localToday }
                    selection.detail = occurrence.id
                } else {
                    nav.editReminder(reminderId, feedback.starts)
                }
            }
            ReminderSaveNotice.UPDATED -> nav.editReminder(reminderId, feedback.starts)
            ReminderSaveNotice.NEEDS_SETUP, ReminderSaveNotice.CHECK_ALERTS -> Unit
        }
    }
}

@Composable
internal fun ReminderSession.DashboardFrame(
    tab: Int, activeDashboard: Boolean, onCreate: (() -> Unit)? = null,
    finishReorder: (() -> Unit)? = null, content: @Composable (shortWithKeyboard: Boolean) -> Unit
) {
    val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
    val shortWithKeyboard = keyboardHeight > 0 && with(LocalDensity.current) {
        LocalConfiguration.current.screenHeightDp.dp - keyboardHeight.toDp() < 400.dp
    }
    val configuration = LocalConfiguration.current
    val useRail = configuration.screenWidthDp >= 600 && configuration.screenHeightDp >= 500 &&
        !shortWithKeyboard && finishReorder == null
    val selectTab: (Int) -> Unit = { next ->
        if (next == 0 && tab != 0) selection.day = selection.quick?.day?.takeUnless { it == localToday }
        if (next != tab) {
            selection.added = null
            nav.showTab(next)
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = { if (activeDashboard) AgendaSnackbarHost(snackbar) },
        bottomBar = {
            if (finishReorder != null) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Button(onClick = finishReorder, modifier = Modifier.navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
                }
            } else if (!shortWithKeyboard && !useRail) {
                AgendaDock(tab, onCreate, selectTab)
            }
        }
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (useRail) AgendaRail(tab, onCreate, selectTab)
            Column(Modifier.weight(1f).fillMaxHeight().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (activeSession) AlertAccess { alarmOpen = true }
                content(shortWithKeyboard)
            }
        }
    }
}
