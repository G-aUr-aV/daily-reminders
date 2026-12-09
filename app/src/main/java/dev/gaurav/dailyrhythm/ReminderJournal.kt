package dev.gaurav.dailyrhythm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal data class JournalRecord(
    val id: String, val reminderId: String, val date: LocalDate, val time: LocalTime?, val entry: JournalEntry
)

internal fun journalRecords(planner: FlexiblePlanner): List<JournalRecord> =
    planner.state.journalEntries.mapNotNull { (id, entry) ->
        planner.journalOccurrence(id)?.let { row -> JournalRecord(id, row.itemId, row.date, row.time, entry) }
    }.sortedWith(compareByDescending<JournalRecord> { it.date }.thenByDescending { it.time }
        .thenByDescending { it.entry.createdAt }.thenBy { it.id })

internal fun searchJournal(records: List<JournalRecord>, query: String, reminderId: String?, date: LocalDate?): List<JournalRecord> {
    val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
    return records.filter { record ->
        (reminderId == null || record.reminderId == reminderId) && (date == null || record.date == date) &&
            terms.all { term ->
                record.entry.titleAtSave.contains(term, ignoreCase = true) || record.entry.text.contains(term, ignoreCase = true)
            }
    }
}

private fun journalDate(date: LocalDate, today: LocalDate): String =
    if (date.year == today.year) shortDate(date) else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryMode(journal: Boolean, onSelect: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        SegmentedButton(selected = !journal, onClick = { onSelect(false) },
            shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Activity") }
        SegmentedButton(selected = journal, onClick = { onSelect(true) },
            shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Journal") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JournalHistory(
    records: List<JournalRecord>, today: LocalDate, onActivity: () -> Unit, onSettings: () -> Unit,
    onToday: () -> Unit, onOpen: (JournalRecord) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var reminderId by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var chooseReminder by rememberSaveable { mutableStateOf(false) }
    val date = day?.let(LocalDate::parse)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pickDay = LocalPickDay.current
    val keyboard = LocalSoftwareKeyboardController.current
    val reminders = remember(records) {
        records.distinctBy { it.reminderId }.sortedBy { it.entry.titleAtSave.lowercase() }.map {
            ReminderChoice<String?>(it.reminderId, it.entry.titleAtSave)
        }
    }
    val visible = remember(records, query, reminderId, date) { searchJournal(records, query, reminderId, date) }
    fun chooseDate() = pickDay(date ?: today) {
        day = it.toString()
        scope.launch { listState.scrollToItem(0) }
    }

    LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxSize(), state = listState,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 20.dp)) {
        item {
            AgendaMasthead(2, date ?: today, today, onDate = ::chooseDate, onSettings = onSettings, onExport = null)
            HistoryMode(journal = true) { if (!it) onActivity() }
            ReminderSearch(query, { query = it }, "Search journal")
            FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { keyboard?.hide(); chooseReminder = true },
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(reminders.firstOrNull { it.value == reminderId }?.label ?: "All reminders",
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(16.dp))
                }
                OutlinedButton(onClick = { keyboard?.hide(); chooseDate() },
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(date?.let { journalDate(it, today) } ?: "Any date")
                    Spacer(Modifier.width(6.dp))
                    ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(16.dp))
                }
                if (query.isNotEmpty() || reminderId != null || date != null) {
                    TextButton(onClick = { query = ""; reminderId = null; day = null },
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear filters") }
                }
            }
            val count = visible.size
            Text(if (count == 1) "1 entry" else "$count entries", Modifier.padding(top = 10.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (visible.isEmpty()) {
                if (records.isEmpty()) {
                    EmptyLabel("No journal entries yet", "Open a reminder on Today to write your first entry.")
                    TextButton(onClick = onToday) { Text("Go to Today") }
                } else EmptyLabel("No matching entries", "Try another search or clear the filters.")
            }
        }
        items(visible, key = JournalRecord::id) { record ->
            Surface(onClick = { keyboard?.hide(); onOpen(record) }, modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${journalDate(record.date, today)} · ${clockLabel(record.time)}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(record.entry.titleAtSave, style = MaterialTheme.typography.titleMedium)
                    Text(record.entry.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (chooseReminder) {
        ChoiceSheet("Filter by reminder", reminderId, listOf(ReminderChoice<String?>(null, "All reminders")) + reminders,
            onDismiss = { chooseReminder = false }, onPick = {
                reminderId = it
                chooseReminder = false
                scope.launch { listState.scrollToItem(0) }
            })
    }
}

@Composable
internal fun OccurrenceJournal(entry: JournalEntry?, preview: Boolean = false, onEdit: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 12.dp), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Journal", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(entry?.text ?: "Record something about this occurrence.", Modifier.testTag("journal-entry-body"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (preview) 3 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis)
            if (entry == null) {
                FilledTonalButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add entry") }
            } else {
                OutlinedButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit entry") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun JournalEditor(
    occurrence: PlannedOccurrence, entry: JournalEntry?, onClose: () -> Unit,
    onSave: (String) -> Boolean, onDelete: () -> Boolean
) {
    val original = entry?.text.orEmpty()
    var draft by rememberSaveable { mutableStateOf(original) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val dirty by rememberUpdatedState(draft != original)
    fun close() {
        if (dirty) confirmDiscard = true else onClose()
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = {
        if (it == SheetValue.Hidden && dirty) {
            confirmDiscard = true
            false
        } else true
    })
    ModalBottomSheet(onDismissRequest = ::close, sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (entry == null) "Add journal entry" else "Edit journal entry",
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(entry?.titleAtSave ?: occurrence.title, style = MaterialTheme.typography.titleMedium)
                Text("${shortDate(occurrence.date)} · ${clockLabel(occurrence.time)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = draft, onValueChange = {
                    if (it.length <= JournalEntry.MAX_LENGTH || it.length < draft.length) {
                        draft = it
                        error = null
                    } else error = "Entries can contain up to 4,000 characters."
                }, label = { Text("Journal entry") }, modifier = Modifier.fillMaxWidth().testTag("journal-entry-editor"),
                    minLines = 4, maxLines = 7, isError = error != null,
                    supportingText = error?.let { message -> { Text(message) } })
            }
            FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(enabled = draft.isNotBlank() && draft.trim() != original, onClick = {
                    if (onSave(draft)) {
                        keyboard?.hide()
                        onClose()
                    } else error = "Couldn’t save your entry. Your draft is still here."
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Save entry") }
                TextButton(onClick = { keyboard?.hide(); close() },
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                if (entry != null) {
                    TextButton(onClick = { keyboard?.hide(); confirmDelete = true },
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete entry") }
                }
            }
        }
    }
    if (confirmDiscard) {
        ReminderDialog("Discard changes?", onDismiss = { confirmDiscard = false }, footer = {
            TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            Button(onClick = onClose) { Text("Discard changes") }
        }) { Text("Changes to this entry haven’t been saved.") }
    }
    if (confirmDelete) {
        ReminderDialog("Delete journal entry?", onDismiss = { confirmDelete = false }, footer = {
            TextButton(onClick = { confirmDelete = false }) { Text("Keep entry") }
            Button(onClick = {
                if (onDelete()) onClose() else {
                    confirmDelete = false
                    error = "Couldn’t delete your entry."
                }
            }) { Text("Delete") }
        }) { Text("This removes the saved entry from this occurrence and from History.") }
    }
}
