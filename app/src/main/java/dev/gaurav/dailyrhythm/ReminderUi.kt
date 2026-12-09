package dev.gaurav.dailyrhythm

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal fun shortDate(date: LocalDate) = date.format(DateTimeFormatter.ofPattern("EEE, d MMM"))

@Composable
internal fun TodayAgenda(
    rows: List<PlannedOccurrence>, today: LocalDate, zone: ZoneId, live: LiveState,
    onOpen: (String) -> Unit, onDone: (String) -> Unit, onUndo: (String) -> Unit, onSnooze: (LiveAlert) -> Unit,
    onReorder: (() -> Unit)? = null, added: String? = null, draftTime: LocalTime? = null,
    draft: (@Composable () -> Unit)? = null, journalIds: Set<String> = emptySet()
) {
    val (timed, anytime) = rows.partition { it.time != null }
    val colors = MaterialTheme.colorScheme
    if (draftTime == null) draft?.invoke()
    if (rows.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Day schedule", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (onReorder != null) TextButton(onClick = onReorder) { Text("Order") }
        }
    }
    val draftIndex = draftTime?.let { time -> timed.indexOfFirst { requireNotNull(it.time) > time } }
        ?.takeIf { it >= 0 } ?: timed.size
    for (index in 0..timed.size) {
        if (draft != null && draftTime != null && index == draftIndex) {
            Text(clockLabel(draftTime), Modifier.padding(top = 14.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = colors.primary)
            draft()
        }
        timed.getOrNull(index)?.let { row ->
            key(row.id) {
                TimelineOccurrence(row, today, zone, live, added == row.itemId, index > 0 && index != draftIndex,
                    index < timed.lastIndex && index + 1 != draftIndex, onOpen, onDone, onUndo, onSnooze,
                    hasJournal = row.id in journalIds)
            }
        }
    }
    if (anytime.isNotEmpty()) {
        if (timed.isNotEmpty() || draftTime != null) HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 4.dp))
        anytime.forEachIndexed { index, row ->
            key(row.id) {
                TimelineOccurrence(row, today, zone, live, added == row.itemId, false, false,
                    onOpen, onDone, onUndo, onSnooze, showTime = index == 0, hasJournal = row.id in journalIds)
            }
        }
    }
}

@Composable
private fun TimelineOccurrence(
    row: PlannedOccurrence, today: LocalDate, zone: ZoneId, live: LiveState, added: Boolean,
    connectBefore: Boolean, connectAfter: Boolean,
    onOpen: (String) -> Unit, onDone: (String) -> Unit, onUndo: (String) -> Unit, onSnooze: (LiveAlert) -> Unit,
    showTime: Boolean = true, hasJournal: Boolean
) {
    val snooze = live.pending[row.id]?.takeIf { it.snooze }
    val config = live.configs[row.itemId]?.takeIf { it.enabled }
    val status = when {
        row.state != HistoryState.UNLOGGED -> QuietPresentation.stateLabel(row.state)
        row.id in live.active -> "Alert active"
        snooze != null -> "Snoozed until ${clockLabel(snooze.trigger.atZone(zone).toLocalTime())}"
        added && row.date >= today -> "Added  ·  View ›"
        row.date < today -> "No record"
        row.version.kind == ItemKind.RITUAL -> "Reading ritual"
        else -> listOfNotNull(
            when (row.version.rule.kind) {
                RepeatKind.ONCE -> "Once"
                RepeatKind.DAILY -> "Daily"
                else -> ReminderDraft.repeat(row.version.rule)
            }, config?.let(ReminderDraft::label)
        ).joinToString(" · ")
    }
    val routine = row.version.kind == ItemKind.ROUTINE
    val complete = if (row.date == today && routine && row.state == HistoryState.UNLOGGED) {
        { onDone(row.id) }
    } else null
    val completed = row.state == HistoryState.DONE || row.state == HistoryState.LATE
    val undo = if (row.date <= today && routine && completed) { { onUndo(row.id) } } else null
    val snoozeAction = live.active[row.id]?.let { alert -> { onSnooze(alert) } }
    AgendaSwipe(complete, snoozeAction) { directComplete ->
        TodayAgendaRow(row, status, added && row.state == HistoryState.UNLOGGED, completed, hasJournal,
            connectBefore, connectAfter, showTime, { onOpen(row.id) }, directComplete ?: undo)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgendaSwipe(done: (() -> Unit)?, snooze: (() -> Unit)?, content: @Composable ((() -> Unit)?) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val complete: (() -> Unit)? = done?.let { action ->
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
        }
    }
    if (complete == null && snooze == null) {
        content(null)
        return
    }
    val currentDone by rememberUpdatedState(complete)
    val currentSnooze by rememberUpdatedState(snooze)
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        when (value) {
            SwipeToDismissBoxValue.StartToEnd -> currentDone?.invoke()
            SwipeToDismissBoxValue.EndToStart -> currentSnooze?.invoke()
            SwipeToDismissBoxValue.Settled -> Unit
        }
        false
    })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = complete != null, enableDismissFromEndToStart = snooze != null,
        backgroundContent = {
            val start = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                Surface(Modifier.fillMaxSize(), color = if (start) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        horizontalArrangement = if (start) Arrangement.Start else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        ReminderIcon(if (start) ReminderGlyph.COMPLETE else ReminderGlyph.ALARM)
                        Text(if (start) " Done" else " Snooze")
                    }
                }
            }
        }) { Surface(color = MaterialTheme.colorScheme.background) { content(complete) } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodayAgendaRow(
    row: PlannedOccurrence, status: String?, added: Boolean, completed: Boolean, hasJournal: Boolean,
    connectBefore: Boolean, connectAfter: Boolean, showTime: Boolean, onOpen: () -> Unit, onToggle: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val time = clockLabel(row.time)
    val sage = if (colors.background.luminance() > .35f) Color(0xFF376750) else Color(0xFFA7DAB9)
    val onSage = if (colors.background.luminance() > .35f) Color.White else Color(0xFF173B29)
    val stacked = LocalDensity.current.fontScale >= 1.5f
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(added) { if (added) bringIntoView.bringIntoView() }
    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).height(IntrinsicSize.Min).bringIntoViewRequester(bringIntoView),
        verticalAlignment = Alignment.CenterVertically) {
        if (!stacked) Box(Modifier.width(52.dp)) {
            if (showTime) Text(time, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        Box(Modifier.width(48.dp).fillMaxHeight().drawBehind {
            val x = size.width / 2f
            val middle = size.height / 2f
            val gap = 12.dp.toPx()
            if (connectBefore) drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, middle - gap), 1.5.dp.toPx())
            if (connectAfter) drawLine(colors.outlineVariant, Offset(x, middle + gap), Offset(x, size.height), 1.5.dp.toPx())
        }, contentAlignment = Alignment.Center) {
            val badge: @Composable () -> Unit = {
                if (completed) {
                    Box(Modifier.size(20.dp).background(sage, CircleShape), contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides onSage) {
                            ReminderIcon(ReminderGlyph.COMPLETE, Modifier.size(15.dp))
                        }
                    }
                } else if (row.version.kind == ItemKind.ROUTINE && row.state == HistoryState.UNLOGGED) {
                    ReminderIcon(ReminderGlyph.PENDING, Modifier.size(22.dp))
                }
            }
            if (onToggle != null) {
                val label = if (completed) "Undo completion of ${row.title}" else "Mark ${row.title} done"
                IconButton(onClick = onToggle, modifier = Modifier.size(48.dp).semantics { contentDescription = label },
                    colors = IconButtonDefaults.iconButtonColors(contentColor = colors.primary), content = badge)
            } else badge()
        }
        Surface(onClick = onOpen, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
            color = if (added) colors.primaryContainer else Color.Transparent) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                    if (stacked && showTime) Text(time, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    row.version.category?.let { CategoryLabel(it) }
                    if (!status.isNullOrBlank()) Text(status, style = MaterialTheme.typography.bodyMedium,
                        color = if (completed) sage else colors.onSurfaceVariant)
                    if (hasJournal) Text("Journal entry", style = MaterialTheme.typography.labelMedium,
                        color = colors.primary)
                }
                if (row.version.kind == ItemKind.RITUAL) ReminderIcon(ReminderGlyph.NEXT, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun HistoryWeekDetail(
    end: LocalDate, rows: List<PlannedOccurrence>, scopeLabel: String,
    selected: LocalDate, now: Instant, zone: ZoneId, alarmActive: Boolean, onAlarm: () -> Unit,
    onSelect: (LocalDate) -> Unit, onViewRecords: () -> Unit, onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val byDate = remember(rows) { rows.groupBy { it.date } }
    val summary = habitWeek(rows, now, zone)
    val selectedDay = selected.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    QuietRoute("This week", onBack, alarmActive, onAlarm, largeHeader = true,
        supporting = "${historyWeekRange(end)} · $scopeLabel", footer = {
            Button(onClick = onViewRecords, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("View $selectedDay’s records")
            }
        }) {
        Text("${summary.done} of ${summary.planned} completed", style = MaterialTheme.typography.headlineMedium)
        Column {
            (6L downTo 0L).forEach { offset ->
                val date = end.minusDays(offset)
                val counts = habitWeek(byDate[date].orEmpty(), now, zone)
                val color = if (date == selected) colors.primaryContainer else colors.background
                Surface(color = color, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .selectable(selected = date == selected, onClick = { onSelect(date) }, role = Role.RadioButton)
                        .semantics {
                            contentDescription = "${dayLabel(date)}, ${counts.done} of ${counts.planned} completed"
                        }.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()), Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium)
                        Text("${counts.done} of ${counts.planned}", style = MaterialTheme.typography.labelLarge)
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

@Composable
internal fun AgendaRow(title: String, subtitle: String? = null, time: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        time?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 86.dp))
        }
        ReminderIcon(ReminderGlyph.NEXT)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun LabeledRow(title: String, value: String? = null, onClick: (() -> Unit)? = null) {
    val modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        value?.let {
            Text(it, modifier = Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onClick != null) ReminderIcon(ReminderGlyph.NEXT)
    }
}

@Composable
internal fun EmptyLabel(title: String, hint: String) {
    Column(Modifier.padding(top = 32.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SetupAction(message: String, action: String, onClick: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            TextButton(onClick = onClick) { Text(action) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderTimePicker(
    initial: LocalTime, onDismiss: () -> Unit, onAnytime: () -> Unit,
    day: LocalDate? = null, rollElapsed: Boolean = false, onChangeDay: (() -> Unit)? = null,
    alarmActive: Boolean = false, onAlarm: () -> Unit = {},
    now: () -> ZonedDateTime = ZonedDateTime::now,
    onTime: (LocalTime) -> Unit
) {
    val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour)
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val compact = config.screenWidthDp < 360 || config.fontScale > 1.4f || config.screenHeightDp < 520
    val fullScreen = day != null
    var type by rememberSaveable { mutableStateOf(compact || fullScreen) }
    fun formattedHour(hour: Int) = if (is24Hour) hour.toString().padStart(2, '0') else ((hour + 11) % 12 + 1).toString()
    var hourText by rememberSaveable { mutableStateOf(formattedHour(state.hour)) }
    var minuteText by rememberSaveable { mutableStateOf(state.minute.toString().padStart(2, '0')) }
    var afternoon by rememberSaveable { mutableStateOf(state.hour >= 12) }
    val hour = hourText.toIntOrNull()
    val minute = minuteText.toIntOrNull()
    val hourRange = if (is24Hour) 0..23 else 1..12
    val validHour = hour != null && hour in hourRange
    val validMinute = minute != null && minute in 0..59
    val selected = if (!type) LocalTime.of(state.hour, state.minute) else if (validHour && validMinute) {
        val entered = requireNotNull(hour)
        LocalTime.of(if (is24Hour) entered else (entered % 12) + if (afternoon) 12 else 0, requireNotNull(minute))
    } else null
    val colors = TimePickerDefaults.colors(
        clockDialColor = MaterialTheme.colorScheme.surfaceContainer,
        selectorColor = MaterialTheme.colorScheme.primary,
        containerColor = MaterialTheme.colorScheme.surface,
        timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        timeSelectorUnselectedContainerColor = MaterialTheme.colorScheme.surfaceContainer
    )
    val pickerContent: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (type) {
                val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
                val invalidHour = hourText.isNotEmpty() && !validHour
                val invalidMinute = minuteText.isNotEmpty() && !validMinute
                val textStyle = if (fullScreen && !compact)
                    MaterialTheme.typography.headlineMedium.copy(fontSize = 45.sp, lineHeight = 52.sp)
                else MaterialTheme.typography.headlineSmall
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(hourText, { hourText = it.filter(Char::isDigit).take(2) },
                        Modifier.weight(1f), label = { Text("Hour") }, singleLine = true,
                        textStyle = textStyle, keyboardOptions = keyboard,
                        isError = invalidHour,
                        supportingText = if (invalidHour) ({ Text("${hourRange.first}–${hourRange.last}") }) else null)
                    OutlinedTextField(minuteText, { minuteText = it.filter(Char::isDigit).take(2) },
                        Modifier.weight(1f), label = { Text("Minute") }, singleLine = true,
                        textStyle = textStyle, keyboardOptions = keyboard,
                        isError = invalidMinute,
                        supportingText = if (invalidMinute) ({ Text("0–59") }) else null)
                }
                if (!is24Hour) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false, true).forEachIndexed { index, pm ->
                        SegmentedButton(selected = afternoon == pm, onClick = { afternoon = pm },
                            shape = SegmentedButtonDefaults.itemShape(index, 2)) {
                            Text(if (pm) "PM" else "AM")
                        }
                    }
                }
            } else {
                TimePicker(state, colors = colors, layoutType = TimePickerLayoutType.Vertical)
            }
            if (day != null && type) {
                HorizontalDivider()
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selected != null) Text(clockLabel(selected), style = MaterialTheme.typography.headlineMedium)
                    val previewDay = if (rollElapsed && selected != null) oneTimeDateFor(day, selected, now()) else day
                    Text(dayLabel(previewDay), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(enabled = selected != null, onClick = {
                if (type) {
                    val entered = selected ?: return@TextButton
                    state.hour = entered.hour
                    state.minute = entered.minute
                } else {
                    hourText = formattedHour(state.hour)
                    minuteText = state.minute.toString().padStart(2, '0')
                    afternoon = state.hour >= 12
                }
                type = !type
            }) { Text(if (type) if (fullScreen) "Use clock face" else "Use clock dial" else "Type time") }
            if (onChangeDay != null) TextButton(onClick = onChangeDay) { Text("Change date") }
        }
    }
    if (day == null) {
        ReminderDialog(if (type) "Enter time" else "Choose time", onDismiss, footer = {
            TextButton(onClick = onAnytime) { Text("Anytime") }
            Button(onClick = { selected?.let(onTime) }, enabled = selected != null) { Text("Set time") }
        }) { pickerContent() }
    } else {
        androidx.activity.compose.BackHandler(onBack = onDismiss)
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        QuietRoute("Set a time", onDismiss, alarmActive, onAlarm, largeHeader = true, supporting = dayLabel(day), footer = {
            if (onChangeDay != null) TextButton(onClick = onAnytime, modifier = Modifier.fillMaxWidth()) { Text("Anytime") }
            Button(onClick = {
                focus.clearFocus()
                keyboard?.hide()
                selected?.let(onTime)
            }, enabled = selected != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Text("Set time")
            }
        }) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) { pickerContent() }
            }
        }
    }
}
