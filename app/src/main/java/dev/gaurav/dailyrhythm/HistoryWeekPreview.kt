package dev.gaurav.dailyrhythm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun HistoryWeekPreview(end: LocalDate, rows: List<PlannedOccurrence>, scopeLabel: String,
                                onOpen: () -> Unit) {
    val days = remember(end, rows) {
        val byDate = rows.groupBy { it.date }
        // This preview uses the planned and completed counts, which do not depend on the reference time.
        val reference = end.atStartOfDay(ZoneOffset.UTC).toInstant()
        (6L downTo 0L).map { offset ->
            val date = end.minusDays(offset)
            date to habitWeek(byDate[date].orEmpty(), reference, ZoneOffset.UTC)
        }
    }
    val planned = days.sumOf { it.second.planned }
    val completed = days.sumOf { it.second.done }
    val total = "$completed of $planned completed"
    val peak = days.maxOf { it.second.planned }.coerceAtLeast(1)
    val locale = Locale.getDefault()
    val range = historyWeekRange(end)
    val description = remember(days, locale, total, scopeLabel) {
        val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)
        val breakdown = days.joinToString(". ") { (date, counts) ->
            val summary = if (counts.planned == 0) "none planned" else "${counts.done} of ${counts.planned} completed"
            "${date.format(fullDay)}, $summary"
        }
        "This week. $scopeLabel. $total. $breakdown."
    }
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        shape = RoundedCornerShape(22.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "Open week detail", onClick = onOpen)
                .semantics { contentDescription = description }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("This week", style = MaterialTheme.typography.titleMedium)
                    Text("$range · $scopeLabel", style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer)
                }
                ReminderIcon(ReminderGlyph.NEXT, Modifier.width(20.dp))
            }

            Text(total, style = MaterialTheme.typography.headlineMedium, color = colors.onPrimaryContainer)

            BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                val narrow = LocalDensity.current.fontScale >= 1.5f || maxWidth < 245.dp
                val weekdayStyle = if (narrow) TextStyle.NARROW else TextStyle.SHORT
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    days.forEach { (date, counts) ->
                        val dayColor = if (date == end) colors.primary else colors.onSurfaceVariant
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(Modifier.height(26.dp).width(18.dp), contentAlignment = Alignment.BottomCenter) {
                                if (counts.planned == 0) {
                                    Box(Modifier.width(9.dp).height(2.dp).background(colors.outline, RoundedCornerShape(1.dp)))
                                } else {
                                    val barShape = RoundedCornerShape(3.dp)
                                    Box(
                                        Modifier.width(12.dp)
                                            .height((26.dp * (counts.planned.toFloat() / peak)).coerceAtLeast(2.dp))
                                            .clip(barShape)
                                            .border(1.dp, colors.outline, barShape)
                                            .background(colors.surfaceContainerHighest),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Box(
                                            Modifier.fillMaxWidth().fillMaxHeight(counts.done.toFloat() / counts.planned)
                                                .background(colors.primary)
                                        )
                                    }
                                }
                            }
                            Text(date.dayOfWeek.getDisplayName(weekdayStyle, locale), style = MaterialTheme.typography.labelSmall,
                                color = dayColor)
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, color = dayColor)
                        }
                    }
                }
            }
        }
    }
}

internal fun historyWeekRange(end: LocalDate) = "${shortDate(end.minusDays(6))} – ${shortDate(end)}"
