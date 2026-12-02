package dev.gaurav.dailyrhythm

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.first

internal enum class ReminderFilter(val label: String) {
    ALL("All"), ALARMS("Alarms"), ROUTINES("Routines"), OFFICE("Office"), ARCHIVED("Archived");

    fun matches(version: PlanVersion?, alarm: GentleConfig?, archived: Boolean = version?.archived == true) = when (this) {
        ALL -> !archived
        ALARMS -> !archived && alarm?.enabled == true && alarm.ringing
        ROUTINES -> !archived && version?.kind == ItemKind.ROUTINE
        OFFICE -> !archived && version?.rule?.kind == RepeatKind.OFFICE
        ARCHIVED -> archived
    }
}

internal fun PlanVersion?.matchesSearch(title: String, query: String): Boolean {
    val fields = listOfNotNull(title, this?.note, this?.category?.label) + this?.checklist.orEmpty() + this?.content.orEmpty()
    return query.trim().split(Regex("\\s+")).all { term -> fields.any { it.contains(term, ignoreCase = true) } }
}

@Composable
internal fun ReminderSearch(query: String, onQuery: (String) -> Unit, filter: ReminderFilter,
                            onFilter: (ReminderFilter) -> Unit, label: String) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val showSearchIcon = LocalDensity.current.fontScale < 1.35f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextField(
            value = query,
            onValueChange = { onQuery(it.take(128)) },
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainerHigh,
                unfocusedContainerColor = colors.surfaceContainerLow,
                focusedIndicatorColor = colors.primary,
                unfocusedIndicatorColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            leadingIcon = if (showSearchIcon) ({
                Canvas(Modifier.size(22.dp)) {
                    val stroke = 1.7.dp.toPx()
                    drawCircle(colors.onSurfaceVariant, radius = size.width * .29f,
                        center = Offset(size.width * .43f, size.height * .43f), style = Stroke(stroke))
                    drawLine(colors.onSurfaceVariant,
                        Offset(size.width * .64f, size.height * .64f),
                        Offset(size.width * .85f, size.height * .85f), stroke, StrokeCap.Round)
                }
            }) else null,
            trailingIcon = if (query.isEmpty()) null else ({
                IconButton(onClick = { onQuery("") }, modifier = Modifier.size(48.dp).semantics {
                    contentDescription = "Clear search"
                }) {
                    Canvas(Modifier.size(20.dp)) {
                        val near = size.width * .25f
                        val far = size.width * .75f
                        val stroke = 1.7.dp.toPx()
                        drawLine(colors.onSurfaceVariant, Offset(near, near), Offset(far, far), stroke, StrokeCap.Round)
                        drawLine(colors.onSurfaceVariant, Offset(near, far), Offset(far, near), stroke, StrokeCap.Round)
                    }
                }
            })
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ReminderFilter.entries.forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { onFilter(option) },
                    label = { Text(option.label) },
                    shape = CircleShape,
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = colors.onSurfaceVariant,
                        selectedContainerColor = colors.primaryContainer,
                        selectedLabelColor = colors.onPrimaryContainer
                    )
                )
            }
        }
    }
}

@Composable
internal fun WeekStrip(date: LocalDate, today: LocalDate, onDate: (LocalDate) -> Unit) {
    val monday = date.minusDays(date.dayOfWeek.value.toLong() - 1)
    val density = LocalDensity.current
    val minimum = if (density.fontScale >= 1.35f) 72.dp else 48.dp
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val viewport = with(density) { maxWidth.roundToPx() }
        val cellPx = (viewport / 7).coerceAtLeast(with(density) { minimum.roundToPx() })
        val cell = with(density) { cellPx.toDp() }
        LaunchedEffect(date, cellPx, viewport) {
            val maxScroll = snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
            val start = (date.dayOfWeek.value - 1) * cellPx
            val end = start + cellPx
            val target = when {
                start < scroll.value -> start
                end > scroll.value + viewport -> (end - viewport).coerceAtMost(start)
                else -> scroll.value
            }
            scroll.scrollTo(target.coerceIn(0, maxScroll))
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll).selectableGroup()) {
            repeat(7) { index ->
                val day = monday.plusDays(index.toLong())
                val selected = day == date
                val current = day == today
                val fill = animateColorAsState(if (selected) colors.primary else Color.Transparent, label = "Selected day")
                val ink = animateColorAsState(if (selected) colors.onPrimary else colors.onSurface, label = "Day number")
                Box(
                    Modifier.width(cell).heightIn(min = 68.dp).clip(RoundedCornerShape(12.dp))
                        .selectable(selected = selected, role = Role.Button, onClick = { onDate(day) })
                        .semantics { contentDescription = if (current) "Today, ${dayLabel(day)}" else dayLabel(day) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(Modifier.clearAndSetSemantics {}.padding(horizontal = 2.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected || current) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            textAlign = TextAlign.Center)
                        Box(Modifier.sizeIn(minWidth = 34.dp, minHeight = 34.dp)
                            .background(fill.value, CircleShape).padding(horizontal = 5.dp),
                            contentAlignment = Alignment.Center) {
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall, color = ink.value)
                        }
                        Box(Modifier.size(4.dp).background(if (current) colors.primary else Color.Transparent, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CategoryLabel(category: ReminderCategory, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = when (category) {
        ReminderCategory.WORK -> colors.primary
        ReminderCategory.HEALTH -> Color(0xFF46866F)
        ReminderCategory.PERSONAL -> colors.secondary
        ReminderCategory.FOCUS -> Color(0xFFAB773B)
        ReminderCategory.URGENT -> colors.error
    }
    Surface(color = androidx.compose.ui.graphics.lerp(colors.surface, accent, .17f),
        contentColor = colors.onSurface, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(category.label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
    }
}

internal data class HistorySearchResult(val id: String, val date: LocalDate, val title: String, val label: String?)

internal fun searchHistory(planner: FlexiblePlanner, live: LiveState, legacyDates: Set<LocalDate>,
                           query: String, filter: ReminderFilter, zone: java.time.ZoneId): List<HistorySearchResult> {
    val state = planner.state
    val today = LocalDate.now(zone)
    val events = live.events.mapNotNull { event ->
        QuietPresentation.activityLabel(event)?.let { label -> Triple(event.id, event.at.atZone(zone).toLocalDate(), label) }
    }.groupBy { it.second }
    val reportDates = state.reports.filterValues { it.entry.outcome != Outcome.UNLOGGED }.keys.map { id ->
        state.changes[id]?.lastOrNull()?.date ?: FlexiblePlanner.parts(id).second
    }
    return (events.keys + reportDates + legacyDates).filter { it <= today }.sortedDescending().flatMap { date ->
        val rows = planner.occurrences(date).filter { it.state in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) }
            .associateBy { it.id }
        val activity = events[date].orEmpty().associateBy { it.first }
        (rows.keys + activity.keys).mapNotNull { id ->
            val (item, anchor) = runCatching { FlexiblePlanner.parts(id) }.getOrNull() ?: return@mapNotNull null
            val row = rows[id]
            val record = state.items[item]
            val version = row?.version ?: record?.at(anchor)
            val title = row?.title ?: version?.title ?: "Reminder"
            if (filter != ReminderFilter.ALL && !filter.matches(version, live.configs[item], record?.at(today)?.archived == true) ||
                !version.matchesSearch(title, query)) return@mapNotNull null
            HistorySearchResult(id, date, title, row?.let { QuietPresentation.stateLabel(it.state) } ?: activity[id]?.third)
        }
    }
}
