package dev.gaurav.dailyrhythm

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate

internal enum class ReminderFilter(
    val label: String, private val dayType: DayType? = null, private val days: Set<DayOfWeek> = emptySet()
) {
    ALL("All"), ALARMS("Alarms"), ROUTINES("Routines"), ARCHIVED("Archived"), OFFICE("Office", DayType.OFFICE),
    HOME(DayType.HOME.label, DayType.HOME), LEAVE(DayType.LEAVE.label, DayType.LEAVE),
    WEEKEND(DayType.WEEKEND.label, days = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)),
    SATURDAY("Saturday", days = setOf(DayOfWeek.SATURDAY)),
    SUNDAY("Sunday", days = setOf(DayOfWeek.SUNDAY));

    fun matches(version: PlanVersion?, alarm: GentleConfig?, archived: Boolean = version?.archived == true,
                occurrenceDate: LocalDate? = null) = when (this) {
        ALL -> !archived
        ALARMS -> !archived && alarm?.enabled == true && alarm.ringing
        ROUTINES -> !archived && version?.kind == ItemKind.ROUTINE
        OFFICE, HOME, LEAVE -> !archived && version?.rule?.kind == dayType?.repeat
        WEEKEND, SATURDAY, SUNDAY -> !archived && if (occurrenceDate != null) {
            occurrenceDate.dayOfWeek in days
        } else version?.rule?.overlaps(days) == true
        ARCHIVED -> archived
    }
}

// A monthly date can fall on any weekday. History instead checks the actual record date.
private fun RepeatRule.overlaps(days: Set<DayOfWeek>): Boolean = when (kind) {
    RepeatKind.DAILY, RepeatKind.MONTHLY -> true
    RepeatKind.WEEKEND -> days.any { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }
    RepeatKind.WEEKDAYS -> weekdays.any { it in days }
    RepeatKind.ONCE -> oneDate?.dayOfWeek in days
    RepeatKind.OFFICE, RepeatKind.HOME, RepeatKind.LEAVE -> false
}

internal fun PlanVersion?.matchesSearch(title: String, query: String): Boolean {
    val fields = listOfNotNull(title, this?.note, this?.category?.label) + this?.checklist.orEmpty() + this?.content.orEmpty()
    return query.trim().split(Regex("\\s+")).all { term -> fields.any { it.contains(term, ignoreCase = true) } }
}

@Composable
internal fun ReminderSearch(query: String, onQuery: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val showSearchIcon = LocalDensity.current.fontScale < 1.35f
    TextField(
        value = query,
        onValueChange = { onQuery(it.take(128)) },
        label = { Text(label) },
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryToolbar(filter: ReminderFilter, count: Int, dates: DateWindow?, onDate: () -> Unit, onFilter: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onFilter, shape = MaterialTheme.shapes.small,
            modifier = Modifier.align(Alignment.CenterVertically).heightIn(min = 48.dp)
                .semantics { contentDescription = "Filter reminders" },
            contentPadding = PaddingValues(end = 6.dp)) {
            Text(if (filter == ReminderFilter.ALL) "All reminders" else filter.label,
                Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp))
            ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(16.dp))
        }
        HistoryDateButton(dates, onDate)
        if (count > 0) {
            Text(if (count == 1) "1 reminder" else "$count reminders",
                Modifier.align(Alignment.CenterVertically).semantics { heading() },
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun CategoryLabel(category: ReminderCategory, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = when (category) {
        ReminderCategory.WORK -> colors.primary
        ReminderCategory.HEALTH -> colors.tertiary
        ReminderCategory.PERSONAL -> colors.secondary
        ReminderCategory.FOCUS -> colors.secondary
        ReminderCategory.URGENT -> colors.error
        ReminderCategory.WAKING_UP -> colors.tertiary
        ReminderCategory.SLEEP -> colors.primary
    }
    Surface(color = androidx.compose.ui.graphics.lerp(colors.surface, accent, .17f),
        contentColor = colors.onSurface, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(category.label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
    }
}

internal data class HistorySearchResult(val id: String, val date: LocalDate, val title: String, val label: String?,
                                       val version: PlanVersion?, val state: HistoryState?)

internal fun searchHistory(planner: FlexiblePlanner, live: LiveState, legacyDates: Set<LocalDate>,
                           query: String, filter: ReminderFilter, zone: java.time.ZoneId,
                           itemId: String? = null, dates: DateWindow? = null): List<HistorySearchResult> {
    val state = planner.state
    val today = LocalDate.now(zone)
    val events = live.events.mapNotNull { event ->
        QuietPresentation.activityLabel(event)?.let { label -> Triple(event.id, event.at.atZone(zone).toLocalDate(), label) }
    }.groupBy { it.second }
    return (events.keys + state.outcomeDates() + legacyDates)
        .filter { it <= today && (dates == null || it in dates) }.sortedDescending().flatMap { date ->
        val rows = planner.occurrences(date).filter { it.state in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) }
            .associateBy { it.id }
        val activity = events[date].orEmpty().associateBy { it.first }
        (rows.keys + activity.keys).mapNotNull { id ->
            val (item, anchor) = runCatching { FlexiblePlanner.parts(id) }.getOrNull() ?: return@mapNotNull null
            if (itemId != null && itemId != item) return@mapNotNull null
            val row = rows[id]
            val record = state.items[item]
            val version = row?.version ?: record?.at(anchor)
            val title = row?.title ?: version?.title ?: "Reminder"
            if (filter != ReminderFilter.ALL && !filter.matches(version, live.configs[item], planner.isArchived(item, today), date) ||
                !(version.matchesSearch(title, query) ||
                    record?.at(today)?.let { it.matchesSearch(it.title, query) } == true)) return@mapNotNull null
            HistorySearchResult(id, date, title, row?.let { QuietPresentation.stateLabel(it.state) } ?: activity[id]?.third,
                version, row?.state)
        }
    }
}

/** History uses the original occurrence title. The selector uses the item's current version. */
internal fun historyReminderTitle(planner: FlexiblePlanner, id: String, occurrence: PlannedOccurrence? = null): String =
    occurrence?.title ?: runCatching {
        val (item, anchor) = FlexiblePlanner.parts(id)
        planner.state.items[item]?.at(anchor)?.title
    }.getOrNull() ?: "Reminder"

internal fun historyMatches(planner: FlexiblePlanner, live: LiveState, today: LocalDate,
                            id: String, identity: String?, filter: ReminderFilter, date: LocalDate): Boolean {
    if (identity == null && filter == ReminderFilter.ALL) return true
    val (item, anchor) = runCatching { FlexiblePlanner.parts(id) }.getOrNull() ?: return false
    if (identity != null && item != identity) return false
    val schedule = planner.state.items[item]
    return filter == ReminderFilter.ALL ||
        filter.matches(schedule?.at(anchor), live.configs[item], planner.isArchived(item, today), date)
}

@Composable
internal fun HistoryRecords(
    planner: FlexiblePlanner, day: LocalDate, today: LocalDate, zone: java.time.ZoneId,
    rows: Map<String, PlannedOccurrence>, activity: Map<String, List<Pair<AlertEvent, String>>>,
    matches: (String, LocalDate) -> Boolean, onOpen: (String) -> Unit
) {
    val entries = (activity.keys + rows.keys).filter { matches(it, day) }.sortedWith(compareByDescending { id ->
        val row = rows[id]
        row?.actual?.let { day.atTime(it).atZone(zone).toInstant() }
            ?: planner.entry(id).loggedAt ?: activity[id]?.firstOrNull()?.first?.at ?: row?.dueAt(zone)
    })
    if (entries.isEmpty()) {
        EmptyLabel("No activity", "Alerts and recorded outcomes will appear here.")
    } else AgendaPanel(Modifier.padding(top = 12.dp)) {
        entries.forEachIndexed { index, id ->
            val row = rows[id]
            val event = activity[id]?.firstOrNull()
            val status = when {
                row == null -> event?.second
                row.state != HistoryState.UNLOGGED -> QuietPresentation.stateLabel(row.state)
                day == today && event == null -> "Pending"
                else -> "No record"
            }
            val time = row?.actual ?: planner.entry(id).loggedAt?.atZone(zone)?.toLocalTime()
                ?: event?.first?.at?.atZone(zone)?.toLocalTime() ?: row?.time
            HistoryListRow(historyReminderTitle(planner, id, row), status, time?.let { clockLabel(it) }, index > 0,
                row?.version, row?.state) {
                onOpen(id)
            }
        }
    }
}
