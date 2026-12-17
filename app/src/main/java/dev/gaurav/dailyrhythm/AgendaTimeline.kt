package dev.gaurav.dailyrhythm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun TodayAgenda(
    rows: List<PlannedOccurrence>, today: LocalDate, zone: ZoneId, live: LiveState,
    onOpen: (String) -> Unit, onDone: (String) -> Unit, onUndo: (String) -> Unit, onSnooze: (LiveAlert) -> Unit,
    dayType: @Composable () -> Unit, added: String? = null,
    draft: (@Composable () -> Unit)? = null, journalIds: Set<String> = emptySet()
) {
    val (timed, anytime) = rows.partition { it.time != null }
    val largeText = LocalDensity.current.fontScale >= 1.35f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stackTime = largeText || maxWidth < 312.dp
        Column {
            draft?.invoke()
            if (stackTime) {
                Column(Modifier.padding(vertical = 10.dp)) {
                    AgendaSectionTitle(rows.isEmpty())
                    dayType()
                }
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { AgendaSectionTitle(rows.isEmpty()) }
                    dayType()
                }
            }
            if (timed.isNotEmpty()) {
                Column {
                    timed.forEachIndexed { index, row ->
                        key(row.id) {
                            AgendaOccurrence(row, today, zone, live, added == row.itemId, stackTime,
                                first = index == 0, last = index == timed.lastIndex, onOpen, onDone, onUndo, onSnooze,
                                hasJournal = row.id in journalIds)
                        }
                    }
                }
            }
            if (anytime.isNotEmpty()) {
                Text("Anytime", Modifier.padding(top = 20.dp, bottom = 10.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                Column {
                    anytime.forEachIndexed { index, row ->
                        key(row.id) {
                            AgendaOccurrence(row, today, zone, live, added == row.itemId, stackTime,
                                first = index == 0, last = index == anytime.lastIndex, onOpen, onDone, onUndo, onSnooze,
                                hasJournal = row.id in journalIds)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaSectionTitle(empty: Boolean) {
    Text(if (empty) "Day type" else "Day schedule", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun AgendaOccurrence(
    row: PlannedOccurrence, today: LocalDate, zone: ZoneId, live: LiveState, added: Boolean,
    stackTime: Boolean, first: Boolean, last: Boolean,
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
        row.version.kind == ItemKind.RITUAL -> "Reading"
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
    val undo = if (row.date <= today && completed) { { onUndo(row.id) } } else null
    val snoozeAction = live.active[row.id]?.let { alert -> { onSnooze(alert) } }
    val colors = MaterialTheme.colorScheme
    val completion = animateFloatAsState(if (completed) 1f else 0f, tween(210), label = "Completion check")
    val titleColor = animateColorAsState(if (completed) colors.onSurfaceVariant else colors.onSurface,
        tween(210), label = "Reminder title")
    val statusColor = animateColorAsState(if (completed) colors.tertiary else colors.onSurfaceVariant,
        tween(210), label = "Reminder status")
    AgendaSwipe(complete, snoozeAction) { directComplete ->
        TodayAgendaRow(row, status, added && row.state == HistoryState.UNLOGGED, completed, hasJournal,
            stackTime, first, last, completion, titleColor.value, statusColor.value, { onOpen(row.id) }, directComplete ?: undo)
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
        Surface(color = MaterialTheme.colorScheme.background) { content(complete) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodayAgendaRow(
    row: PlannedOccurrence, status: String, added: Boolean, completed: Boolean, hasJournal: Boolean,
    stackTime: Boolean, first: Boolean, last: Boolean, completion: State<Float>, titleColor: Color, statusColor: Color,
    onOpen: () -> Unit, onToggle: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val time = row.time?.let { clockLabel(it) }
    val clockWidth = if (time == null) 0.dp else with(LocalDensity.current) { 46.sp.toDp().coerceAtLeast(52.dp) }
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(added) { if (added) bringIntoView.bringIntoView() }
    val showSymbol = !stackTime
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView)
        .background(if (added) colors.primaryContainer else Color.Transparent, MaterialTheme.shapes.medium)
        .drawWithContent {
            if (showSymbol) {
                val inset = (clockWidth + 21.dp).toPx()
                val x = if (rtl) size.width - inset else inset
                val gap = 22.dp.toPx()
                if (!first) drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, center.y - gap), 1.5.dp.toPx())
                if (!last) drawLine(colors.outlineVariant, Offset(x, center.y + gap), Offset(x, size.height), 1.5.dp.toPx())
            }
            drawContent()
        },
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 82.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onOpen).padding(end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (showSymbol) {
                if (time != null) Box(Modifier.width(clockWidth)) { AgendaRowTime(time) }
                ReminderEmblem(row.title, row.version.category, row.version.kind == ItemKind.RITUAL,
                    row.version.checklist.isNotEmpty())
                Spacer(Modifier.width(12.dp))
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
            Modifier.size(26.dp).graphicsLayer { alpha = 1f - progress.value }, tint = colors.outline)
        Icon(painterResource(ReminderGlyph.COMPLETE.resource), null, Modifier.size(28.dp).graphicsLayer {
            alpha = progress.value
            scaleX = .82f + .18f * progress.value
            scaleY = scaleX
        }, tint = colors.tertiary)
    }
}
