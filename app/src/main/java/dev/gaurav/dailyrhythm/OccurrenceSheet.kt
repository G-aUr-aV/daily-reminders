package dev.gaurav.dailyrhythm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReminderSession.OccurrenceSheet(row: PlannedOccurrence) {
    val id = row.id
    var inOccurrenceActions by rememberSaveable(id) { mutableStateOf(false) }
    val simpleDetails = row.version.note.isBlank() && row.version.checklist.isEmpty()
    // Give the actions page its own anchors. Expanding the details sheet
    // before the actions page is measured can leave it at the halfway anchor.
    val sheet = key(id, inOccurrenceActions) {
        rememberModalBottomSheetState(skipPartiallyExpanded = inOccurrenceActions || simpleDetails)
    }
    val config = live.configs[row.itemId]
    val canEdit = row.itemId in planner.state.items && row.itemId !in planner.state.deleted
    val active = id in live.active
    val completed = row.state in setOf(HistoryState.DONE, HistoryState.LATE)
    val canComplete = row.date == localToday && row.state == HistoryState.UNLOGGED &&
        row.scheduled && row.version.kind == ItemKind.ROUTINE
    val lastChange = planner.state.changes[id]?.lastOrNull()
    val hasOccurrenceActions = canEdit && row.date >= localToday &&
        (row.scheduled || lastChange != null)
    fun closeDetail() {
        inOccurrenceActions = false
        selection.detail = null
    }
    fun editPlacement(kind: OccurrenceEdit) {
        selection.pending = PendingEdit(id, kind, row.date)
    }
    ModalBottomSheet(
        onDismissRequest = { if (inOccurrenceActions) inOccurrenceActions = false else closeDetail() },
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = {
            val expanded = sheet.currentValue == SheetValue.Expanded
            val resize = if (sheet.hasPartiallyExpandedState) {
                Modifier.clickable(role = Role.Button) {
                    scope.launch { if (expanded) sheet.partialExpand() else sheet.expand() }
                }
                .semantics { contentDescription = if (expanded) "Collapse reminder details" else "Expand reminder details" }
            } else Modifier
            Box(Modifier.fillMaxWidth().height(48.dp).then(resize),
                contentAlignment = Alignment.Center) {
                BottomSheetDefaults.DragHandle(width = 34.dp, height = 4.dp)
            }
        }
    ) {
        val detailScroll = key(inOccurrenceActions) { rememberScrollState() }
        Column(Modifier.fillMaxWidth().verticalScroll(detailScroll)
            .padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            if (inOccurrenceActions) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { inOccurrenceActions = false },
                        modifier = Modifier.semantics { contentDescription = "Back" }) {
                        ReminderIcon(ReminderGlyph.BACK)
                    }
                    Text("This occurrence", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
                Text(row.title, style = MaterialTheme.typography.titleMedium)
                if (lastChange != null) {
                    val label = when (lastChange.kind) {
                        ExceptionKind.MOVE -> "Undo move"
                        ExceptionKind.SKIP -> "Restore schedule"
                        ExceptionKind.EXTRA -> "Remove added occurrence"
                    }
                    FilledTonalButton(
                        onClick = { if (mutate { planner.undoItem(id) }) closeDetail() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text(label) }
                }
                OccurrencePlacement(row, if (row.state == HistoryState.SKIPPED) "Skipped" else "Scheduled")
                if (row.scheduled) {
                    AgendaPanel {
                        SettingsRow("Move this occurrence", grouped = true) { editPlacement(OccurrenceEdit.MOVE) }
                        AgendaPanelDivider()
                        SettingsRow("Skip", "Add an optional reason", grouped = true) { editPlacement(OccurrenceEdit.SKIP) }
                        AgendaPanelDivider()
                        SettingsRow("Add another occurrence", grouped = true) { editPlacement(OccurrenceEdit.EXTRA) }
                    }
                }
                TextButton(onClick = ::closeDetail, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                return@ModalBottomSheet
            }
            val status = when {
                active && config?.ringing == true -> "Alarm ringing"
                active -> "Notification active"
                completed || row.state == HistoryState.SKIPPED -> QuietPresentation.stateLabel(row.state)
                config?.enabled == true -> ReminderDraft.label(config)
                else -> null
            }
            val journal = planner.state.journalEntries[id]
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                if (LocalDensity.current.fontScale < 1.35f) {
                    ReminderEmblem(row.title, row.version.category, row.version.kind == ItemKind.RITUAL,
                        row.version.checklist.isNotEmpty(), size = 52.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(listOfNotNull(shortDate(row.date), clockLabel(row.time), status).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(row.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
            }
            row.version.category?.let { CategoryLabel(it, Modifier.padding(top = 12.dp)) }
            if (row.version.checklist.isNotEmpty()) {
                val checked = planner.state.checkedSteps[id].orEmpty()
                val total = row.version.checklist.size
                val progress = if (completed) total else row.version.checklist.count { it in checked }
                FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Checklist", style = MaterialTheme.typography.titleMedium)
                    Text("$progress of $total steps", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(progress = { progress.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                row.version.checklist.forEach { step ->
                    val checkedStep = completed || step in checked
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = checkedStep, enabled = canComplete, role = Role.Checkbox) { value ->
                            mutate { planner.setStep(id, step, value, Instant.now()) }
                        }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checkedStep, enabled = canComplete, onCheckedChange = null)
                        Text(step, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (row.version.note.isNotBlank()) Text(row.version.note, Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            val actionButton = Modifier.fillMaxWidth().heightIn(min = 50.dp)
            val buttonShape = RoundedCornerShape(18.dp)
            when {
                active && config?.ringing == true -> Button(onClick = { closeDetail(); alarmOpen = true },
                    modifier = actionButton, shape = buttonShape) { Text("Alarm controls") }
                row.version.kind == ItemKind.RITUAL -> {
                    val (rounds, target) = QuietPresentation.rounds(planner.state, row, legacyStore.rounds(row.anchor))
                    ReadingProgress(rounds, target)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { openReading(id, row.date) }, modifier = actionButton, shape = buttonShape) {
                        Text(if (rounds in 1 until target) "Continue reading" else "Open reading")
                    }
                }
                canComplete -> Button(onClick = {
                    if (markDone(id) && row.version.checklist.isEmpty()) closeDetail()
                }, modifier = actionButton, shape = buttonShape) { Text("Mark done") }
                completed -> FilledTonalButton(onClick = { mutate { planner.report(id, Entry()) } },
                    modifier = actionButton, shape = buttonShape) { Text("Undo completion") }
            }
            if (journal != null) {
                OccurrenceJournal(journal, preview = true) { selection.journalEditor = id }
            } else if (row.date == localToday && row.state != HistoryState.NOT_SCHEDULED) {
                AgendaPanel(Modifier.padding(top = 18.dp)) {
                    SettingsRow("Journal", "Add entry", grouped = true) { selection.journalEditor = id }
                }
            }
            if (active && config?.ringing != true) {
                AgendaPanel(Modifier.padding(top = 20.dp)) {
                    SettingsRow("Dismiss notification", grouped = true) {
                        if (mutate { bridge.action(id, "stop") }) closeDetail()
                    }
                    AgendaPanelDivider()
                    SettingsRow("Snooze…", grouped = true) {
                        snoozeAlert = live.active[id]
                        closeDetail()
                    }
                }
            }
            val canLog = row.date <= localToday
            if (hasOccurrenceActions || canEdit || canLog) {
                AgendaPanel(Modifier.padding(top = 20.dp)) {
                    if (hasOccurrenceActions) SettingsRow("Move or skip", "Only this occurrence", grouped = true) {
                        snackbar.currentSnackbarData?.dismiss()
                        inOccurrenceActions = true
                    }
                    if (canEdit) {
                        if (hasOccurrenceActions) AgendaPanelDivider()
                        SettingsRow("Edit reminder", "Saved schedule", grouped = true) {
                            scope.launch {
                                sheet.hide()
                                closeDetail()
                                nav.editReminder(row.itemId, localToday)
                            }
                        }
                    }
                    if (canLog) {
                        if (hasOccurrenceActions || canEdit) AgendaPanelDivider()
                        SettingsRow("Log outcome", "Record what happened", grouped = true) {
                            closeDetail()
                            editPlacement(OccurrenceEdit.REPORT)
                        }
                    }
                }
            }
            TextButton(onClick = ::closeDetail,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) {
                Text(if (completed && row.version.checklist.isNotEmpty()) "Back to Today" else "Close")
            }
        }
    }
}
