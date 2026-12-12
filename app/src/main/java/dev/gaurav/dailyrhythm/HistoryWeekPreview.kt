package dev.gaurav.dailyrhythm

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    var revealCompletion by remember { mutableStateOf(false) }
    val completionProgress by animateFloatAsState(if (revealCompletion) 1f else 0f,
        tween(durationMillis = 360, delayMillis = 95, easing = FastOutSlowInEasing), label = "Weekly completion bars")
    LaunchedEffect(Unit) { revealCompletion = true }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        shape = RoundedCornerShape(24.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "Open week detail", onClick = onOpen)
                .semantics { contentDescription = description }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("This week", style = MaterialTheme.typography.titleMedium)
            Text(total, style = MaterialTheme.typography.headlineMedium)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(range, style = MaterialTheme.typography.bodyMedium)
                Text(scopeLabel, style = MaterialTheme.typography.bodySmall)
            }

            BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                val narrow = LocalDensity.current.fontScale >= 1.5f || maxWidth < 245.dp
                val weekdayStyle = if (narrow) TextStyle.NARROW else TextStyle.SHORT
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    days.forEach { (date, counts) ->
                        val endingDay = date == end
                        val dayColor = colors.onPrimaryContainer
                        Column(
                            modifier = Modifier.weight(1f)
                                .background(if (endingDay) dayColor.copy(alpha = .10f) else dayColor.copy(alpha = 0f),
                                    RoundedCornerShape(12.dp))
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(Modifier.height(34.dp).width(20.dp), contentAlignment = Alignment.BottomCenter) {
                                if (counts.planned == 0) {
                                    Box(Modifier.width(9.dp).height(3.dp).background(colors.outline, RoundedCornerShape(2.dp)))
                                } else {
                                    val barShape = RoundedCornerShape(7.dp)
                                    Box(
                                        Modifier.width(16.dp)
                                            .height((34.dp * (counts.planned.toFloat() / peak)).coerceAtLeast(4.dp))
                                            .clip(barShape)
                                            .border(1.dp, colors.outline, barShape),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Box(
                                            Modifier.fillMaxWidth().fillMaxHeight(completionProgress * counts.done / counts.planned)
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
            HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = .26f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("View week details", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                ReminderIcon(ReminderGlyph.NEXT, Modifier.width(20.dp))
            }
        }
    }
}

internal fun historyWeekRange(end: LocalDate) = "${shortDate(end.minusDays(6))} – ${shortDate(end)}"
