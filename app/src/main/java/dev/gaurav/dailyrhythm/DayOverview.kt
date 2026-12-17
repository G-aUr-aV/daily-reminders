package dev.gaurav.dailyrhythm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
internal fun DayOverview(
    date: LocalDate, today: LocalDate, progress: DayProgress, onDate: () -> Unit,
    expanded: Boolean, onToggleWeek: () -> Unit, selectDay: (LocalDate) -> Unit, onSettings: () -> Unit,
    weekProgress: (LocalDate) -> List<DayProgress>
) {
    var replay by remember { mutableIntStateOf(0) }
    val toggle: () -> Unit = {
        onToggleWeek()
        replay++
    }
    val colors = MaterialTheme.colorScheme
    val title = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> "Day plan"
    }
    val fullDate = dayLabel(date)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val large = LocalDensity.current.fontScale >= 1.25f || maxWidth < 350.dp
        val sceneHeight = (maxWidth * 9 / 16).coerceAtLeast(180.dp)
        Box(Modifier.fillMaxWidth().heightIn(min = sceneHeight)) {
            key(date) {
                SceneArt(Modifier.matchParentSize(), fraction = progress.fraction, replay = replay,
                    protectText = large || progress.past || title.length > 6 || progress.skipped > 0)
            }
            // The entire illustration opens the strip. The visible progress control owns its semantics.
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { toggle() } })
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 12.dp,
                bottom = if (large) 22.dp else 30.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        style = if (large || title.length > 6) MaterialTheme.typography.headlineMedium
                            else MaterialTheme.typography.displayMedium)
                    IconButton(onClick = onSettings, modifier = Modifier.semantics { contentDescription = "Settings" },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = colors.background.copy(alpha = .76f), contentColor = colors.onBackground)) {
                        ReminderIcon(ReminderGlyph.SETTINGS, Modifier.size(22.dp))
                    }
                }
                Row(Modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onDate)
                    .semantics { contentDescription = "Choose date · $fullDate" },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(shortDate(date) + if (date.year != today.year) " ${date.year}" else "",
                        Modifier.weight(1f, fill = false).clearAndSetSemantics { text = AnnotatedString(fullDate) },
                        style = MaterialTheme.typography.titleMedium)
                    ReminderIcon(ReminderGlyph.EXPAND, Modifier.padding(start = 6.dp).size(16.dp))
                }
                DayMeter(progress, expanded, toggle)
            }
        }
    }
    AnimatedVisibility(expanded) {
        WeekStrip(date, today, selectDay, weekProgress)
    }
}

@Composable
internal fun DayMeter(progress: DayProgress, expanded: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val fill = animateFloatAsState(progress.fraction, tween(460), label = "Reminders completed")
    val action = if (onClick == null) Modifier else Modifier.clip(MaterialTheme.shapes.small)
        .clickable(onClickLabel = if (expanded) "Hide week" else "Show week", role = Role.Button, onClick = onClick)
    Column(Modifier.heightIn(min = 48.dp).then(action).padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(progress.summary, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
            if (onClick != null) {
                Spacer(Modifier.width(7.dp))
                Icon(painterResource(if (expanded) R.drawable.ic_reminder_chevron_up else R.drawable.ic_reminder_calendar_days),
                    if (expanded) "Hide week" else "Show week", Modifier.size(17.dp))
            }
        }
        if (progress.total > 0) {
            Canvas(Modifier.width(146.dp).height(5.dp)) {
                val count = if (progress.total <= DayProgress.MAX_SEGMENTS) progress.total else 1
                val gap = 4.dp.toPx()
                val width = (size.width - (count - 1) * gap) / count
                repeat(count) { i ->
                    val origin = Offset(i * (gap + width), 0f)
                    val radius = CornerRadius(size.height / 2)
                    val part = (fill.value * count - i).coerceIn(0f, 1f)
                    drawRoundRect(colors.onBackground.copy(alpha = .32f), origin, Size(width, size.height), radius)
                    if (part > 0f) drawRoundRect(colors.primary, origin, Size(width * part, size.height), radius)
                }
            }
        }
    }
}

@Composable
private fun WeekStrip(
    date: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit,
    weekProgress: (LocalDate) -> List<DayProgress>
) {
    val locale = Locale.getDefault()
    val first = date.with(WeekFields.of(locale).dayOfWeek(), 1L)
    val days = remember(first, weekProgress) { weekProgress(first) }
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(date.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { onSelect(date.minusWeeks(1)) },
                modifier = Modifier.semantics { contentDescription = "Previous week" }) {
                ReminderIcon(ReminderGlyph.PREVIOUS, Modifier.size(20.dp))
            }
            IconButton(onClick = { onSelect(date.plusWeeks(1)) },
                modifier = Modifier.semantics { contentDescription = "Next week" }) {
                ReminderIcon(ReminderGlyph.NEXT, Modifier.size(20.dp))
            }
        }
        WeekDates(date, today, first, days, onSelect)
    }
}

@Composable
private fun WeekDates(
    date: LocalDate, today: LocalDate, first: LocalDate, days: List<DayProgress>, onSelect: (LocalDate) -> Unit
) {
    val locale = Locale.getDefault()
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val width = maxOf(maxWidth / 7, (36 * LocalDensity.current.fontScale).dp, 48.dp)
        val ringSize = (32 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
        val scroll = rememberScrollState()
        val density = LocalDensity.current
        LaunchedEffect(date, width, maxWidth) {
            val offset = width * (date.toEpochDay() - first.toEpochDay()).toInt() - (maxWidth - width) / 2
            scroll.scrollTo(with(density) { offset.roundToPx() }.coerceAtLeast(0))
        }
        Row(Modifier.horizontalScroll(scroll).selectableGroup()) {
            repeat(7) { index ->
                val day = first.plusDays(index.toLong())
                val selected = date == day
                val progress = days[index]
                val ink = if (selected) colors.onPrimary else if (today == day) colors.primary else colors.onSurface
                Column(Modifier.width(width).clip(MaterialTheme.shapes.large)
                    .background(if (selected) colors.primary else colors.background)
                    .selectable(selected, role = Role.RadioButton, onClick = { onSelect(day) })
                    .semantics {
                        contentDescription = "View ${dayLabel(day)}"
                        stateDescription = (if (day == today) "Today. " else "") + progress.summary
                    }
                    .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), color = ink,
                        style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
                        if (progress.total > 0) Canvas(Modifier.matchParentSize()) {
                            val line = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                            drawCircle(ink.copy(alpha = .24f), style = line)
                            if (progress.done > 0) drawArc(if (selected) ink else colors.tertiary,
                                -90f, progress.fraction * 360f, useCenter = false, style = line)
                        }
                        Text(day.dayOfMonth.toString(), color = ink, style = MaterialTheme.typography.titleMedium)
                    }
                    Box(Modifier.size(4.dp).then(if (today == day) Modifier.background(ink, CircleShape) else Modifier))
                }
            }
        }
    }
}
