package dev.gaurav.dailyrhythm

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*
import kotlinx.coroutines.launch

@Composable
internal fun ReminderSession.OccurrenceDialogs(onToday: Boolean, todayScroll: ScrollState) {
    selection.pending?.let { (id, kind, actionDay) ->
        fun closeAction() { selection.pending = null }
        ItemActionDialog(planner, id, actionDay, kind, onDismiss = ::closeAction, onApply = { block ->
            mutate(block).also { saved ->
                if (saved) {
                    closeAction()
                    if (kind != OccurrenceEdit.REPORT) {
                        val changes = planner.state.changes[id].orEmpty()
                        selection.detail = null
                        scope.launch {
                            if (kind == OccurrenceEdit.MOVE && onToday && planner.occurrences(date).none { row ->
                                    row.visibleOnAgenda(planner.state.deleted[row.itemId])
                                }) {
                                todayScroll.scrollTo(0)
                            }
                            snackbar.currentSnackbarData?.dismiss()
                            val result = when (kind) {
                                OccurrenceEdit.MOVE -> "Occurrence moved"
                                OccurrenceEdit.SKIP -> "Occurrence skipped"
                                else -> "Occurrence added"
                            }
                            val reversal = when (kind) {
                                OccurrenceEdit.MOVE -> "Undo move"
                                OccurrenceEdit.SKIP -> "Restore schedule"
                                else -> null
                            }
                            if (snackbar.showSnackbar(result, reversal, duration = SnackbarDuration.Long) ==
                                SnackbarResult.ActionPerformed) {
                                mutate {
                                    if (planner.state.changes[id].orEmpty() == changes) planner.undoItem(id)
                                }
                            }
                        }
                    }
                }
            }
        })
    }
}

@Composable
internal fun OccurrencePlacement(row: PlannedOccurrence, label: String, supporting: String? = null) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 10.dp), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(dayLabel(row.date), style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(clockLabel(row.time), supporting).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ItemActionDialog(planner: FlexiblePlanner, id: String, date: LocalDate, kind: OccurrenceEdit,
                             onDismiss: () -> Unit, onApply: (() -> Unit) -> Boolean) {
    val occurrence = planner.occurrences(date).firstOrNull { it.id == id }
    var target by rememberSaveable { mutableStateOf(date.toString()) }
    val prior = planner.entry(id)
    var time by rememberSaveable {
        mutableStateOf((if (kind == OccurrenceEdit.REPORT) prior.actual else occurrence?.time)?.toString().orEmpty())
    }
    var reason by rememberSaveable { mutableStateOf("") }
    val initialOutcome = if (prior.outcome == Outcome.LATE) Outcome.DONE else prior.outcome
    val logged = prior.loggedAt?.takeIf { initialOutcome == Outcome.DONE }?.atZone(ZoneId.systemDefault())
    var outcome by rememberSaveable { mutableStateOf(initialOutcome) }
    var clear by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    val pickDay = LocalPickDay.current
    val title = when (kind) {
        OccurrenceEdit.MOVE -> "Move occurrence"
        OccurrenceEdit.EXTRA -> "Add occurrence"
        OccurrenceEdit.SKIP -> "Skip occurrence"
        OccurrenceEdit.REPORT -> "Log outcome"
    }
    val confirmLabel = when (kind) {
        OccurrenceEdit.SKIP -> "Skip this occurrence"
        OccurrenceEdit.REPORT -> "Save outcome"
        else -> title.substringBefore(' ')
    }
    ReminderDialog(title, onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text(if (kind == OccurrenceEdit.SKIP) "Keep scheduled" else "Cancel") }
        val unchangedPlacement = kind == OccurrenceEdit.MOVE && target == date.toString() &&
            time == occurrence?.time?.toString().orEmpty()
        Button(enabled = !unchangedPlacement && (kind != OccurrenceEdit.REPORT || outcome != Outcome.UNLOGGED), onClick = {
            val actual = time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
            onApply {
                when (kind) {
                    OccurrenceEdit.SKIP -> planner.skip(id, reason)
                    OccurrenceEdit.MOVE -> planner.move(id, LocalDate.parse(target), actual)
                    OccurrenceEdit.EXTRA -> planner.addExtra(FlexiblePlanner.parts(id).first, LocalDate.parse(target), actual)
                    OccurrenceEdit.REPORT -> {
                        val completedAt = actual.takeIf { outcome == Outcome.DONE }
                        if (outcome != initialOutcome || completedAt != prior.actual) {
                            val loggedAt = prior.loggedAt.takeIf { outcome == initialOutcome } ?: Instant.now()
                            planner.report(id, Entry(outcome, completedAt, loggedAt))
                        }
                    }
                }
            }
        }) { Text(confirmLabel) }
    }) {
        if (kind != OccurrenceEdit.REPORT && occurrence != null) {
            Text(occurrence.title, style = MaterialTheme.typography.titleLarge)
            when (kind) {
                OccurrenceEdit.MOVE -> OccurrencePlacement(occurrence, "Currently scheduled")
                OccurrenceEdit.SKIP -> OccurrencePlacement(occurrence, "This occurrence")
                OccurrenceEdit.EXTRA -> OccurrencePlacement(occurrence, "Original occurrence", "Stays scheduled")
                OccurrenceEdit.REPORT -> Unit
            }
        }
        if (kind == OccurrenceEdit.REPORT) {
            listOf(Outcome.DONE to "Done", Outcome.SKIPPED to "Skipped").forEach { (value, label) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(outcome == value, onClick = { outcome = value }, role = Role.RadioButton),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(outcome == value, onClick = null)
                    Text(label)
                }
            }
            if (prior.outcome != Outcome.UNLOGGED) TextButton(onClick = { clear = true }) { Text("Clear outcome") }
        }
        if (kind == OccurrenceEdit.MOVE || kind == OccurrenceEdit.EXTRA) {
            val day = LocalDate.parse(target)
            EditorButton("Date", shortDate(day), Modifier.fillMaxWidth(), showChevron = true) {
                pickDay(day) { target = it.toString() }
            }
        }
        if (kind == OccurrenceEdit.MOVE || kind == OccurrenceEdit.EXTRA || kind == OccurrenceEdit.REPORT && outcome == Outcome.DONE) {
            val label = if (kind == OccurrenceEdit.REPORT) "Completed at" else "Time"
            val value = time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
            val display = when {
                kind != OccurrenceEdit.REPORT || value != null -> clockLabel(value)
                initialOutcome != Outcome.DONE -> "When I save"
                logged == null -> "No time recorded"
                logged.toLocalDate() == date -> clockLabel(logged.toLocalTime())
                else -> "${shortDate(logged.toLocalDate())} · ${clockLabel(logged.toLocalTime())}"
            }
            EditorButton(label, display,
                Modifier.fillMaxWidth(), showChevron = true) { pickTime = true }
        }
        if (kind == OccurrenceEdit.SKIP) OutlinedTextField(reason, { reason = it.take(256) }, label = { Text("Reason (optional)") },
            modifier = Modifier.fillMaxWidth())
    }
    if (pickTime) ReminderTimePicker(time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
        ?: logged?.toLocalTime()?.takeIf { kind == OccurrenceEdit.REPORT } ?: LocalTime.now(),
        onDismiss = { pickTime = false }, onAnytime = { time = ""; pickTime = false },
        anytimeLabel = when {
            kind != OccurrenceEdit.REPORT -> "Anytime"
            logged == null -> "When I save"
            else -> "Use logged time"
        },
        onTime = { time = it.toString(); pickTime = false })
    if (clear) ReminderDialog("Clear this outcome?", { clear = false }, footer = {
        TextButton(onClick = { clear = false }) { Text("Cancel") }
        Button(onClick = { if (onApply { planner.report(id, Entry()) }) clear = false }) { Text("Clear outcome") }
    }) { Text("This clears the recorded outcome and completion time.") }
}
