package dev.gaurav.dailyrhythm

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import java.time.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderSession.AppDialogs(tab: Int, history: HistoryBrowser, todayScroll: ScrollState) = with(selection) {
    detail?.takeIf { journalEditor != it }?.let { id ->
        val row = remember(id, date, revision) { planner.occurrences(date).firstOrNull { it.id == id } }
        if (row != null) OccurrenceSheet(row)
    }
    OccurrenceDialogs(onToday = tab == 0, todayScroll)
    if (archive != null || delete != null) RemovalDialog()

    if (showSamples) ModalBottomSheet(onDismissRequest = { showSamples = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            QuietHeading("Sample routines")
            Text("Choose one to edit before saving.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp))
            SampleRoutines(ReminderSample.entries) { sample ->
                showSamples = false
                nav.editReminder(null, if (tab == 0) date.coerceAtLeast(localToday) else localToday, sample)
            }
        }
    }
    journalEditor?.takeIf { id -> tab == 0 && detail == id || tab == 2 && history.record?.id == id }?.let { id ->
        planner.journalOccurrence(id)?.let { occurrence ->
            key(id) {
                JournalEditor(occurrence, planner.state.journalEntries[id], onClose = { journalEditor = null },
                    onSave = { text ->
                        runCatching { planner.saveJournalEntry(id, text, Instant.now()); revision++ }.isSuccess
                    }, onDelete = {
                        runCatching {
                            planner.deleteJournalEntry(id)
                            revision++
                            if (tab == 2 && history.journalMode) history.closeHistoryRecord()
                        }.isSuccess
                    })
            }
        }
    }
    snoozeAlert?.let { alert ->
        ReminderDialog("Snooze reminder", onDismiss = { snoozeAlert = null }, footer = {
            TextButton(onClick = { snoozeAlert = null }) { Text("Cancel") }
        }) {
            SnoozeOptions { until ->
                runCatching { bridge.snooze(alert, until) }.onSuccess {
                    revision++
                    snoozeAlert = null
                }.onFailure { notice = it.message ?: "Couldn’t snooze reminder." }
            }
        }
    }
    if (alarmOpen) AlarmControls(bridge,
        onDismiss = { alarmOpen = false }, onNotice = { notice = it }, onChange = { revision++ },
        onOpen = { alert ->
            planner.refresh()
            val row = planner.occurrences(alert.day).firstOrNull { it.id == alert.id }
            alarmOpen = false
            revision++
            if (row != null) {
                nav.showTab(0)
                if (row.version.kind == ItemKind.RITUAL) openReading(row.id, row.date) else detail = row.id
                day = alert.day
            }
        })
    notice?.let { message ->
        ReminderDialog("Daily Reminders", onDismiss = { notice = null }, footer = {
            TextButton(onClick = { notice = null }) { Text("OK") }
        }) { Text(message) }
    }
    Unit
}

@Composable
private fun ReminderSession.RemovalDialog() = with(selection) {
    val destructiveId = delete ?: archive
    destructiveId?.let { id ->
        val deleting = delete != null
        val item = planner.state.items[id]
        val name = item?.let { it.at(localToday) ?: it.versions.minByOrNull { version -> version.from } }?.title
        val close = { delete = null; archive = null }
        val verb = if (deleting) "Delete" else "Archive"
        ReminderDialog("$verb reminder?", onDismiss = close, footer = {
            TextButton(onClick = close) { Text("Cancel") }
            Button(onClick = {
                if (mutate {
                    if (deleting) planner.delete(id)
                    else planner.archive(id, maxOf(requireNotNull(item).created, localToday))
                }) {
                    close()
                    if (nav.currentDestination?.hasRoute<EditReminderRoute>() == true) nav.popBackStack()
                    detail = null
                    scope.launch { snackbar.showSnackbar(if (deleting) "Reminder deleted" else "Reminder archived") }
                }
            }, colors = if (deleting) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors()) { Text(verb) }
        }) {
            Text(if (deleting) "${name ?: "This reminder"} and its upcoming alerts will be removed. Past activity stays in History."
                else "${name ?: "This reminder"} will leave your active schedules. Logged activity stays in Today and History.")
        }
    }

    Unit
}
