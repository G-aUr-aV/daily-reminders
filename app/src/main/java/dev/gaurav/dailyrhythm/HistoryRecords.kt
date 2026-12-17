package dev.gaurav.dailyrhythm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryWeekDetail(
    window: DateWindow, rows: List<PlannedOccurrence>, scopeLabel: String,
    selected: LocalDate, now: Instant, zone: ZoneId, alarmActive: Boolean, onAlarm: () -> Unit,
    onSelect: (LocalDate) -> Unit, onViewRecords: () -> Unit, onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val byDate = remember(rows) { rows.groupBy { it.date } }
    val summary = habitWeek(rows, now, zone)
    val selectedDay = selected.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    QuietRoute(if (window.days == 7) "Week details" else "Selected dates", onBack, alarmActive, onAlarm, largeHeader = true,
        supporting = "${historyWeekRange(window)} · $scopeLabel", footer = {
            Button(onClick = onViewRecords, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("View $selectedDay’s records")
            }
        }) {
        Text("${summary.done} of ${summary.planned} completed", style = MaterialTheme.typography.headlineMedium)
        Column {
            repeat(window.days) { offset ->
                val date = window.start.plusDays(offset.toLong())
                val counts = habitWeek(byDate[date].orEmpty(), now, zone)
                val color = if (date == selected) colors.primaryContainer else colors.background
                Surface(color = color, shape = MaterialTheme.shapes.medium) {
                    FlowRow(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .selectable(selected = date == selected, onClick = { onSelect(date) }, role = Role.RadioButton)
                        .semantics {
                            contentDescription = "${dayLabel(date)}, ${counts.done} of ${counts.planned} completed"
                        }.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
                        Text(date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()), Modifier.padding(end = 10.dp),
                            style = MaterialTheme.typography.titleMedium)
                        Text("${counts.done} of ${counts.planned}", Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Column {
            LabeledRow("Skipped", summary.skipped.toString())
            LabeledRow("No record", summary.unrecorded.toString())
            if (summary.pending > 0) LabeledRow("Still open", summary.pending.toString())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryListRow(title: String, status: String?, time: String?, divider: Boolean,
                            version: PlanVersion?, state: HistoryState?, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (divider) AgendaPanelDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = 71.dp).clickable(onClick = onOpen)
        .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (LocalDensity.current.fontScale < 1.35f) {
            ReminderEmblem(title, version?.category, version?.kind == ItemKind.RITUAL,
                !version?.checklist.isNullOrEmpty(), size = 38.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                time?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
                if (!status.isNullOrBlank()) {
                    if (time != null && LocalDensity.current.fontScale < 1.35f) {
                        Text("·", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                    }
                    val tint = when (state) {
                        HistoryState.DONE -> colors.tertiary
                        HistoryState.LATE -> colors.primary
                        HistoryState.SKIPPED -> colors.secondary
                        else -> colors.onSurfaceVariant
                    }
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = tint)
                }
            }
        }
        Icon(painterResource(ReminderGlyph.NEXT.resource), null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}
