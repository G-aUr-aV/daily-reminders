package dev.gaurav.dailyrhythm

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.style.TextAlign
import java.util.Locale

@Composable
internal fun HistoryWeekPreview(window: DateWindow, rows: List<PlannedOccurrence>, scopeLabel: String,
                                onOpen: () -> Unit) {
    val end = window.end
    val days = remember(window, rows) {
        val byDate = rows.groupBy { it.date }
        // This preview uses the planned and completed counts, which do not depend on the reference time.
        val reference = end.atStartOfDay(ZoneOffset.UTC).toInstant()
        (0 until window.days).map { offset ->
            val date = window.start.plusDays(offset.toLong())
            date to habitWeek(byDate[date].orEmpty(), reference, ZoneOffset.UTC)
        }
    }
    val planned = days.sumOf { it.second.planned }
    val completed = days.sumOf { it.second.done }
    val total = "$completed of $planned completed"
    val locale = Locale.getDefault()
    val range = historyWeekRange(window)
    val heading = when {
        window.days < 7 -> "Selected dates"
        end == LocalDate.now() -> "This week"
        else -> "Week ending ${shortDate(end)}"
    }
    val description = remember(days, locale, total, scopeLabel, heading) {
        val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)
        val breakdown = days.joinToString(". ") { (date, counts) ->
            val summary = if (counts.planned == 0) "none planned" else "${counts.done} of ${counts.planned} completed"
            "${date.format(fullDay)}, $summary"
        }
        "$heading. $scopeLabel. $total. $breakdown."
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
            Text(heading, style = MaterialTheme.typography.titleMedium)
            Text(total, style = MaterialTheme.typography.headlineMedium)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(range, style = MaterialTheme.typography.bodyMedium)
                Text(scopeLabel, style = MaterialTheme.typography.bodySmall)
            }

            BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                val scale = LocalDensity.current.fontScale
                val shape = RoundedCornerShape(8.dp)
                val ink = colors.onPrimaryContainer
                val track = ink.copy(alpha = .14f)
                val accent = colors.primary
                val wideLabels = days.any { it.second.planned >= 10 || it.first.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).length > 4 }
                val columnWidth = if (wideLabels) 40.dp else 30.dp
                val horizontal = maxWidth / days.size < columnWidth * scale || scale >= 1.5f ||
                    days.any { it.second.planned >= 100 }
                if (planned == 0) {
                    Text("No reminders planned for these dates.", style = MaterialTheme.typography.bodyMedium)
                } else if (horizontal) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        days.forEach { (date, counts) ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(shortDate(date), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                                    Text(counts.label(), style = MaterialTheme.typography.labelLarge)
                                }
                                if (counts.planned > 0) Box(Modifier.fillMaxWidth().height(8.dp).background(track, shape)) {
                                    Box(Modifier.fillMaxWidth(completionProgress * counts.done / counts.planned)
                                        .height(8.dp).background(accent, shape))
                                }
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        days.forEach { (date, counts) ->
                            val plannedDay = counts.planned > 0
                            val color = if (plannedDay) ink else ink.copy(alpha = .7f)
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(counts.label(), style = MaterialTheme.typography.labelSmall, color = color,
                                    textAlign = TextAlign.Center)
                                Box(Modifier.width(22.dp).height(80.dp), contentAlignment = Alignment.BottomCenter) {
                                    if (plannedDay) {
                                        Box(Modifier.matchParentSize().background(track, shape))
                                        Box(Modifier.fillMaxWidth().height(80.dp * completionProgress * counts.done / counts.planned)
                                            .background(accent, shape))
                                    } else {
                                        Column(Modifier.height(80.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                                            repeat(10) { Box(Modifier.width(3.dp).height(3.dp).background(track, shape)) }
                                        }
                                    }
                                }
                                Text(date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                                    style = MaterialTheme.typography.labelSmall, color = color)
                                Box(Modifier.width(28.dp).height(28.dp).background(
                                    if (date == end) accent else androidx.compose.ui.graphics.Color.Transparent,
                                    RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium,
                                        color = if (date == end) colors.onPrimary else color)
                                }
                            }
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

private fun HabitWeek.label() = if (planned == 0) "—" else "$done/$planned"

internal fun historyWeekRange(window: DateWindow) =
    if (window.single || window.start.year != LocalDate.now().year) window.label()
    else "${shortDate(window.start)} – ${shortDate(window.end)}"
