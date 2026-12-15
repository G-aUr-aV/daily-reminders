package dev.gaurav.dailyrhythm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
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
    added: String? = null,
    draft: (@Composable () -> Unit)? = null, journalIds: Set<String> = emptySet()
) {
    val (timed, anytime) = rows.partition { it.time != null }
    val colors = MaterialTheme.colorScheme
    val largeText = LocalDensity.current.fontScale >= 1.35f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stackTime = largeText || maxWidth < 285.dp
        Column {
            draft?.invoke()
            if (rows.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().heightIn(min = 63.dp).padding(top = 12.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Day schedule", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp))
                    if (!rows.first().date.isBefore(today)) {
                        val remaining = rows.count { it.scheduled && it.state == HistoryState.UNLOGGED }
                        Text("$remaining left", Modifier.padding(end = 4.dp),
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }

            if (timed.isNotEmpty()) {
                AgendaPanel {
                    timed.forEachIndexed { index, row ->
                        key(row.id) {
                            AgendaOccurrence(row, today, zone, live, added == row.itemId, stackTime,
                                divider = index > 0, onOpen, onDone, onUndo, onSnooze,
                                hasJournal = row.id in journalIds)
                        }
                    }
                }
            }
            if (anytime.isNotEmpty()) {
                Text("Anytime", Modifier.padding(top = 20.dp, bottom = 10.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                AgendaPanel {
                    anytime.forEachIndexed { index, row ->
                        key(row.id) {
                            AgendaOccurrence(row, today, zone, live, added == row.itemId, stackTime,
                                divider = index > 0, onOpen, onDone, onUndo, onSnooze,
                                hasJournal = row.id in journalIds)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TodayFirstUse(onCreate: (() -> Unit)?, onSamples: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = if (onCreate == null) 22.dp else 46.dp)) {
        Text("Start your day", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Text("Set a reminder for a time or leave it open.", Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onCreate != null) {
            Button(onClick = onCreate, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()
                .padding(top = 32.dp).heightIn(min = 54.dp).semantics { contentDescription = "Add reminder" }) {
                Text("Add reminder")
            }
        }
        TextButton(onClick = onSamples, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp)) {
            Text("Sample routines")
        }
    }
}

@Composable
private fun AgendaOccurrence(
    row: PlannedOccurrence, today: LocalDate, zone: ZoneId, live: LiveState, added: Boolean,
    stackTime: Boolean, divider: Boolean,
    onOpen: (String) -> Unit, onDone: (String) -> Unit, onUndo: (String) -> Unit, onSnooze: (LiveAlert) -> Unit,
    hasJournal: Boolean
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
    val colors = MaterialTheme.colorScheme
    val completion = animateFloatAsState(if (completed) 1f else 0f, tween(210), label = "Completion check")
    val titleColor = animateColorAsState(if (completed) colors.onSurfaceVariant else colors.onSurface,
        tween(210), label = "Reminder title")
    val statusColor = animateColorAsState(if (completed) colors.tertiary else colors.onSurfaceVariant,
        tween(210), label = "Reminder status")
    AgendaSwipe(complete, snoozeAction) { directComplete ->
        TodayAgendaRow(row, status, added && row.state == HistoryState.UNLOGGED, completed, hasJournal,
            stackTime, divider, completion, titleColor.value, statusColor.value, { onOpen(row.id) }, directComplete ?: undo)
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
                val colors = MaterialTheme.colorScheme
                Surface(Modifier.fillMaxSize(), color = if (start) colors.tertiaryContainer else colors.secondaryContainer,
                    contentColor = if (start) colors.onTertiaryContainer else colors.onSecondaryContainer) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        horizontalArrangement = if (start) Arrangement.Start else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        ReminderIcon(if (start) ReminderGlyph.COMPLETE else ReminderGlyph.ALARM)
                        Text(if (start) " Done" else " Snooze")
                    }
                }
            }
        }) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { content(complete) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodayAgendaRow(
    row: PlannedOccurrence, status: String, added: Boolean, completed: Boolean, hasJournal: Boolean,
    stackTime: Boolean, divider: Boolean, completion: State<Float>, titleColor: Color, statusColor: Color,
    onOpen: () -> Unit, onToggle: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val time = row.time?.let { clockLabel(it) }
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(added) { if (added) bringIntoView.bringIntoView() }
    Row(Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView)
        .background(if (added) colors.primaryContainer else Color.Transparent)
        .drawWithContent {
            drawContent()
            if (divider) {
                val inset = 16.dp.toPx()
                drawLine(colors.outlineVariant, Offset(inset, .5.dp.toPx()),
                    Offset(size.width - inset, .5.dp.toPx()), 1.dp.toPx())
            }
        }.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 78.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (!stackTime) {
                Box(Modifier.width(60.dp)) {
                    if (time != null) AgendaRowTime(time)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(row.title, style = MaterialTheme.typography.titleMedium, color = titleColor)
                if (stackTime && time != null) {
                    Text(time, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                row.version.category?.let { CategoryLabel(it) }
                if (status.isNotBlank()) {
                    Text(status, style = MaterialTheme.typography.bodySmall, color = statusColor)
                }
                if (hasJournal) {
                    Text("Journal entry", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
            }
        }
        val badge: @Composable () -> Unit = {
            when {
                completed || row.version.kind == ItemKind.ROUTINE && row.state == HistoryState.UNLOGGED ->
                    CompletionBadge(completion)
                row.version.kind == ItemKind.RITUAL ->
                    Icon(painterResource(ReminderGlyph.NEXT.resource), null, Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant)
            }
        }
        if (onToggle != null) {
            val label = if (completed) "Undo completion of ${row.title}" else "Mark ${row.title} done"
            IconButton(onClick = onToggle, modifier = Modifier.size(48.dp).semantics { contentDescription = label },
                content = badge)
        } else {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { badge() }
        }
    }
}

@Composable
internal fun AgendaRowTime(time: String) {
    val period = time.substringAfter(' ', missingDelimiterValue = "")
    Text(buildAnnotatedString {
        append(if (period.isNotEmpty()) time.substringBefore(' ') else time)
        if (period.isNotEmpty()) {
            append('\n')
            withStyle(SpanStyle(fontSize = 11.sp, letterSpacing = 1.sp)) { append(period) }
        }
    }, Modifier.clearAndSetSemantics { text = AnnotatedString(time) },
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 19.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CompletionBadge(progress: State<Float>) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Icon(painterResource(ReminderGlyph.PENDING.resource), null,
            Modifier.size(26.dp).graphicsLayer { alpha = 1f - progress.value }, tint = colors.primary)
        Icon(painterResource(ReminderGlyph.COMPLETE.resource), null, Modifier.size(28.dp).graphicsLayer {
            alpha = progress.value
            scaleX = .82f + .18f * progress.value
            scaleY = scaleX
        }, tint = colors.tertiary)
    }
}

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
    QuietRoute(if (window.days == 7) "This week" else "Selected dates", onBack, alarmActive, onAlarm, largeHeader = true,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryListRow(title: String, status: String?, time: String?, divider: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (divider) AgendaPanelDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = 71.dp).clickable(onClick = onOpen)
        .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                time?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
                if (!status.isNullOrBlank()) {
                    if (time != null && LocalDensity.current.fontScale < 1.35f) {
                        Text("·", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                    }
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        Icon(painterResource(ReminderGlyph.NEXT.resource), null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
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
    initial: LocalTime, onDismiss: () -> Unit, onAnytime: () -> Unit, anytimeLabel: String = "Anytime",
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
            TextButton(onClick = onAnytime) { Text(anytimeLabel) }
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
