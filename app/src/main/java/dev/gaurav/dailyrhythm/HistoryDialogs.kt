package dev.gaurav.dailyrhythm

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ReminderSession.HistoryDialogs(
    browser: HistoryBrowser, selectedHistory: LocalDate,
    historyCandidates: List<Pair<String, PlanVersion>>, historyItemLabel: String,
    applyHistoryDates: (DateWindow?) -> Unit
) = with(browser) {
    val exportHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val storage = Preferences(context)
                    val snapshot = FlexiblePlanner(storage) { localToday }
                    val records = calendarHistory(snapshot, LiveStore(storage).read()?.events.orEmpty(),
                        storage.legacyReportDates(), localZone, dates)
                    val stream = requireNotNull(context.contentResolver.openOutputStream(uri))
                    stream.bufferedWriter(Charsets.UTF_8).use { CalendarExport.write(it, records, Instant.now()) }
                }
            }
            snackbar.showSnackbar(if (result.isSuccess) "History exported" else "Couldn’t export history")
        }
    }

    if (dialog == HistoryDialog.DATES) {
        DateFilterDialog(dates, if (journalMode) localToday else selectedHistory, localToday,
            onDismiss = { dialog = null }) { range ->
            dialog = null
            applyHistoryDates(range)
        }
    }
    if (dialog == HistoryDialog.FILTERS) {
        ReminderDialog("Filters", onDismiss = { dialog = null }, footer = {
            if (reminder != null || filter != ReminderFilter.ALL || dates != null) {
                TextButton(onClick = {
                    reminder = null
                    filter = ReminderFilter.ALL
                    if (dates != null) applyHistoryDates(null)
                    dialog = null
                }) { Text("Clear filters") }
            }
            TextButton(onClick = { dialog = null }) { Text("Done") }
        }) {
            SettingsRow("Filter by reminder", historyItemLabel) {
                dialog = HistoryDialog.REMINDER
            }
            SettingsRow("Filter by date", dates?.label() ?: "Any date") {
                dialog = HistoryDialog.DATES
            }
            SettingsRow("Filter by type", filter.label) {
                dialog = HistoryDialog.TYPE
            }
        }
    }
    if (dialog == HistoryDialog.REMINDER) {
        val historyChoices = historyCandidates.map { (id, version) ->
            val caption = listOfNotNull("Archived".takeIf { planner.isArchived(id, maxOf(localToday, version.from)) }, ReminderDraft.repeat(version.rule),
                clockLabel(version.time)).joinToString(" · ")
            ReminderChoice<String?>(id, version.title, caption)
        }
        ChoiceSheet("Filter by reminder", reminder,
            listOf(ReminderChoice<String?>(null, "All reminders")) + historyChoices,
            onDismiss = { dialog = null }, onPick = {
                reminder = it
                dialog = null
            })
    }
    if (dialog == HistoryDialog.TYPE) {
        ChoiceSheet("Filter by type", filter,
            ReminderFilter.entries.map { ReminderChoice(it, it.label) },
            groupBreak = ReminderFilter.OFFICE.ordinal, onDismiss = { dialog = null }, onPick = {
                filter = it
                dialog = null
            })
    }
    if (dialog == HistoryDialog.EXPORT) {
        ReminderDialog("Export history", onDismiss = { dialog = null }, footer = {
            TextButton(onClick = { dialog = null }) { Text("Cancel") }
            Button(onClick = {
                dialog = null
                runCatching { exportHistory.launch("Daily Reminders history.ics") }
                    .onFailure { scope.launch { snackbar.showSnackbar("Couldn’t open the file picker") } }
            }) { Text("Choose location") }
        }) {
            Text("Reminder history", style = MaterialTheme.typography.titleMedium)
            Text("Calendar file · iCalendar (.ics)", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(dates?.let { "Export recorded reminder activity for ${it.label()}. Other filters don’t affect the export." }
                ?: "Export all recorded reminder activity. Android’s file picker will ask where to save it.")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderSession.HistoryRecordSheet(browser: HistoryBrowser) = with(browser) {
    record?.id?.takeIf { selection.pending?.kind != OccurrenceEdit.REPORT && selection.journalEditor != it }?.let { id ->
        val recordDay = requireNotNull(record).day
        val events = QuietPresentation.reminderActivity(live.events, recordDay, localZone).filter { it.first.id == id }
        val occurrence = remember(revision, recordDay, id) { planner.occurrences(recordDay).firstOrNull { it.id == id } }
        val journal = planner.state.journalEntries[id]
        val title = if (journalMode) journal?.titleAtSave ?: historyReminderTitle(planner, id, occurrence)
            else historyReminderTitle(planner, id, occurrence)
        val canLog = occurrence != null && recordDay <= localToday
        ModalBottomSheet(onDismissRequest = browser::closeHistoryRecord) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
                QuietHeading(title, dayLabel(recordDay))
                Spacer(Modifier.height(8.dp))
                if (journal != null) OccurrenceJournal(journal) { selection.journalEditor = id }
                val outcome = occurrence?.state?.takeIf { it in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) }
                    ?.let(QuietPresentation::stateLabel)
                LabeledRow("Outcome", outcome ?: "No record")
                planner.entry(id).loggedAt?.atZone(localZone)?.let { logged ->
                    val time = clockLabel(logged.toLocalTime())
                    LabeledRow("Logged at", if (logged.toLocalDate() == recordDay) time else "${shortDate(logged.toLocalDate())} · $time")
                }
                occurrence?.actual?.let { LabeledRow("Completed at", clockLabel(it)) }
                if (events.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Alert activity", Modifier.padding(top = 12.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    events.forEach { (event, label) ->
                        LabeledRow(label, clockLabel(event.at.atZone(localZone).toLocalTime()))
                    }
                }
                if (canLog) {
                    Button(onClick = { selection.pending = PendingEdit(id, OccurrenceEdit.REPORT, recordDay) },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Log outcome") }
                }
                TextButton(onClick = browser::closeHistoryRecord, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showWeekRecords) "Back to day" else "Back to history")
                }
            }
        }
    }
    Unit
}
