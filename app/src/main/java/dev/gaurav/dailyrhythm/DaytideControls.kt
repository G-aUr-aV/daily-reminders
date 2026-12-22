package dev.gaurav.dailyrhythm

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

internal class ReminderDatePicker(private val open: (LocalDate, (LocalDate) -> Boolean, String, (LocalDate) -> Unit) -> Unit) {
    operator fun invoke(initial: LocalDate, isSelectable: (LocalDate) -> Boolean = { true },
                        unavailableMessage: String = "Choose an available date.", onPick: (LocalDate) -> Unit) {
        open(initial, isSelectable, unavailableMessage, onPick)
    }
}

private data class ReminderDateRequest(val initial: LocalDate, val isSelectable: (LocalDate) -> Boolean,
                                       val unavailableMessage: String, val onPick: (LocalDate) -> Unit)

internal val LocalPickDay = staticCompositionLocalOf<ReminderDatePicker> {
    error("Date picker host is missing.")
}

@Composable
internal fun ReminderDateHost(content: @Composable () -> Unit) {
    var request by remember { mutableStateOf<ReminderDateRequest?>(null) }
    val pick = remember {
        ReminderDatePicker { initial, isSelectable, unavailableMessage, onPick ->
            request = ReminderDateRequest(initial, isSelectable, unavailableMessage, onPick)
        }
    }
    CompositionLocalProvider(LocalPickDay provides pick, content = content)
    request?.let { (day, isSelectable, unavailableMessage, result) ->
        ReminderCalendar(day, isSelectable, unavailableMessage, onDismiss = { request = null },
            onPick = {
                request = null
                result(it)
            })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderDialog(title: String, onDismiss: () -> Unit,
                            footer: @Composable () -> Unit,
                            content: @Composable ColumnScope.() -> Unit) {
    // A custom-width dialog can be measured against the whole display even when
    // Android positions its window below the status bar.
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp -
        bars.calculateTopPadding() - bars.calculateBottomPadding()
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val safeInsets = WindowInsets.safeDrawing.union(WindowInsets.safeGestures.only(WindowInsetsSides.Bottom))
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = windowHeight.coerceAtLeast(0.dp))
            .windowInsetsPadding(safeInsets)
            .padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            val available = maxHeight
            Surface(Modifier.widthIn(max = 430.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                ScrollableForm(Modifier.heightIn(max = available).padding(horizontal = 16.dp, vertical = 12.dp),
                    arrangement = Arrangement.spacedBy(8.dp)) { body ->
                    Text(title, style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics { heading() })
                    Column(Modifier.fillMaxWidth().then(body),
                        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) { footer() }
                }
            }
        }
    }
}

@Composable
internal fun DateFilterDialog(current: DateWindow?, initial: LocalDate, latest: LocalDate?,
                              onDismiss: () -> Unit, onApply: (DateWindow?) -> Unit) {
    ReminderCalendar(current?.end ?: initial, { latest == null || it <= latest }, "Choose today or an earlier date.",
        onDismiss, { onApply(DateWindow(it)) }, current, onApply)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCalendar(initial: LocalDate, isSelectable: (LocalDate) -> Boolean, unavailableMessage: String,
                             onDismiss: () -> Unit, onPick: (LocalDate) -> Unit,
                             current: DateWindow? = null, onFilter: ((DateWindow?) -> Unit)? = null) {
    var range by rememberSaveable { mutableStateOf(current?.single == false) }
    var choosingStart by rememberSaveable { mutableStateOf(current?.single != false) }
    var selected by rememberSaveable { mutableStateOf(current?.start ?: initial) }
    var last by rememberSaveable { mutableStateOf(current?.end) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(initial)) }
    var entering by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf(selected.toString()) }
    var endText by rememberSaveable { mutableStateOf(last?.toString().orEmpty()) }
    fun selectDay(day: LocalDate) {
        if (!isSelectable(day)) return
        if (range && !choosingStart && last == null && day >= selected) last = day
        else {
            selected = day
            choosingStart = false
            last = null
        }
        month = YearMonth.from(day)
    }
    val locale = Locale.getDefault()
    val config = LocalConfiguration.current
    val compact = config.screenWidthDp < 360 || config.fontScale > 1.4f || config.screenHeightDp < 600
    val first = WeekFields.of(locale).firstDayOfWeek
    val monthStart = month.atDay(1)
    val leading = (monthStart.dayOfWeek.value - first.value + 7) % 7
    val textDate = if (entering) runCatching { LocalDate.parse(text) }.getOrNull() else selected
    val endDate = if (entering) runCatching { LocalDate.parse(endText) }.getOrNull() else last
    val selectableDate = textDate?.takeUnless { range && choosingStart && !entering }?.takeIf(isSelectable)
    val valid = selectableDate != null && (!range || endDate != null && endDate >= selectableDate && isSelectable(endDate))
    val today = LocalDate.now()
    ReminderDialog(if (range) "Date range" else "Date", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(enabled = valid, onClick = {
            if (range) onFilter?.invoke(DateWindow(requireNotNull(selectableDate), requireNotNull(endDate)))
            else selectableDate?.let(onPick)
        }) { Text(if (range) "Apply range" else "Choose date") }
    }) {
        if (onFilter != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !range, onClick = { range = false }, label = { Text("Single day") })
                FilterChip(selected = range, onClick = {
                    if (!range) {
                        choosingStart = true
                        last = null
                        endText = ""
                        range = true
                    }
                }, label = { Text("Date range") })
                TextButton(onClick = { onFilter(null) }) { Text("Any date") }
            }
        }
        if (!range) Text(if (compact) shortDate(textDate ?: selected) else dayLabel(textDate ?: selected),
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 4.dp))
        else if (!entering) Text(
            when {
                choosingStart -> "Choose the first day"
                last == null -> "${shortDate(selected)} · Choose the last day"
                else -> DateWindow(selected, requireNotNull(last)).let { window ->
                    window.label() + if (window.single) " · 1 day" else " · ${window.days} days"
                }
            },
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        if (entering) {
            val unavailable = textDate != null && selectableDate == null
            OutlinedTextField(text, { text = it.take(10) }, singleLine = true,
                label = { Text(if (range) "Start (YYYY-MM-DD)" else "Date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions.Default, isError = unavailable,
                supportingText = if (unavailable) ({ Text(unavailableMessage) }) else null)
            if (range) {
                val problem = when {
                    endDate != null && !isSelectable(endDate) -> unavailableMessage
                    endDate != null && textDate != null && endDate < textDate -> "End date must be on or after the start."
                    else -> null
                }
                OutlinedTextField(endText, { endText = it.take(10) }, singleLine = true,
                    label = { Text("End (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), isError = problem != null,
                    supportingText = problem?.let { { Text(it) } })
            }
            TextButton(onClick = {
                selectableDate?.let {
                    selected = it
                    choosingStart = false
                    last = endDate.takeIf { valid && range }
                    month = YearMonth.from(last ?: selected)
                }
                entering = false
            }) { Text("Show calendar") }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(month.format(DateTimeFormatter.ofPattern(if (compact) "LLL yyyy" else "LLLL yyyy", locale)), Modifier.weight(1f).padding(start = 4.dp),
                    style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { month = month.minusMonths(1) }, modifier = Modifier.semantics {
                    contentDescription = "Previous month"
                }) { ReminderIcon(ReminderGlyph.PREVIOUS) }
                IconButton(onClick = { month = month.plusMonths(1) }, modifier = Modifier.semantics {
                    contentDescription = "Next month"
                }) { ReminderIcon(ReminderGlyph.NEXT) }
            }
            Column {
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { index ->
                        Box(Modifier.weight(1f).heightIn(min = 24.dp), contentAlignment = Alignment.Center) {
                            Text(first.plus(index.toLong()).getDisplayName(TextStyle.NARROW, locale),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                repeat((leading + month.lengthOfMonth() + 6) / 7) { week ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(7) { column ->
                            val day = week * 7 + column - leading + 1
                            if (day in 1..month.lengthOfMonth()) {
                                val date = month.atDay(day)
                                val available = isSelectable(date)
                                val active = available && if (range) !choosingStart && (date == selected || date == last) else date == selected
                                val inside = range && available && date > selected && last?.let { date < it } == true
                                val colors = MaterialTheme.colorScheme
                                val shape = RoundedCornerShape(12.dp)
                                Surface(Modifier.weight(1f).heightIn(min = 46.dp).padding(1.dp), shape = shape,
                                    color = when {
                                        active -> colors.primary
                                        inside -> androidx.compose.ui.graphics.lerp(colors.surfaceContainerHigh, colors.primary, .30f)
                                        else -> colors.surfaceContainerHigh
                                    },
                                    contentColor = when {
                                        active -> colors.onPrimary
                                        inside -> colors.onSurface
                                        available -> colors.onSurface
                                        else -> colors.onSurface.copy(alpha = .4f)
                                    }) {
                                    Box(Modifier.clip(shape)
                                        .selectable(selected = active || inside, enabled = available,
                                            onClick = { selectDay(date) }, role = Role.RadioButton)
                                        .semantics { contentDescription = dayLabel(date) }, contentAlignment = Alignment.Center) {
                                        Text(day.toString(), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            } else Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = isSelectable(today), onClick = { selectDay(today) }) {
                    Text("Today")
                }
                TextButton(onClick = {
                    text = if (range && choosingStart) "" else selected.toString()
                    endText = last?.toString().orEmpty()
                    entering = true
                }) { Text(if (range) "Type dates" else "Type date") }
            }
            if (onFilter != null && range) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7L, 30L).forEach { count ->
                    TextButton(onClick = {
                        choosingStart = false
                        selected = today.minusDays(count - 1)
                        last = today
                        month = YearMonth.from(today)
                    }) { Text("Last $count days") }
                }
            }
        }
    }
}

@Composable
internal fun EditorGroup(title: String, framed: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 4.dp).semantics { heading() })
        if (framed) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().animateContentSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
            }
        } else Column(Modifier.fillMaxWidth().animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
internal fun EditorOption(
    label: String, value: String? = null, expanded: Boolean? = null, enabled: Boolean = true, horizontalPadding: androidx.compose.ui.unit.Dp = 14.dp,
    grouped: Boolean = false, symbol: Int? = null, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = if (grouped) 62.dp else 52.dp)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = horizontalPadding, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
        val valueWidth = maxWidth * .48f
        val stacked = maxWidth < 265.dp || LocalDensity.current.fontScale > 1.35f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (symbol != null && !stacked) SymbolDisc(symbol, tint, 36.dp)
            if (stacked || value != null && value.length > 22) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = if (grouped) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
                        color = if (grouped) colors.onSurface else colors.onSurfaceVariant)
                    value?.let {
                        Text(it, style = if (grouped) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                            color = if (grouped) colors.onSurfaceVariant else colors.onSurface)
                    }
                }
            } else {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                value?.let {
                    Text(it, Modifier.widthIn(max = valueWidth),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                if (expanded == null) ReminderIcon(ReminderGlyph.NEXT, Modifier.size(20.dp))
                else {
                    val rotation by animateFloatAsState(if (expanded) 180f else 0f,
                        tween(180), label = "Editor disclosure")
                    ReminderIcon(ReminderGlyph.EXPAND, Modifier.size(20.dp).rotate(rotation))
                }
            }
        }
    }
}

@Composable
internal fun EditorButton(label: String, value: String, modifier: Modifier = Modifier,
                          showChevron: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(if (showChevron) Modifier.weight(1f) else Modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleSmall)
            }
            if (showChevron) ReminderIcon(ReminderGlyph.NEXT)
        }
    }
}

internal data class ReminderChoice<T>(val value: T, val label: String, val help: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> ChoiceSheet(title: String, selected: T, choices: List<ReminderChoice<T>>,
                              onDismiss: () -> Unit, onPick: (T) -> Unit, groupBreak: Int? = null) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().selectableGroup().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 12.dp))
            choices.forEachIndexed { index, option ->
                if (index == groupBreak) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text("Day types", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                    .selectable(selected = selected == option.value, onClick = { onPick(option.value) }, role = Role.RadioButton)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(option.label, style = MaterialTheme.typography.titleMedium)
                        option.help?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    RadioButton(selected == option.value, onClick = null)
                }
            }
        }
    }
}

internal enum class EditorAlert(val label: String, val help: String) {
    OFF("Off", "Keep it on your list"),
    NOTIFICATION("Notification", "A regular Android alert"),
    RINGING("Ringing notification", "Rings with a notification. Tap it for alarm controls."),
    FULL_SCREEN("Full-screen alarm", "Opens in Daily Reminders and on the lock screen when allowed. In other apps, choose a banner or allow full-screen alarms.");

    companion object {
        fun from(config: GentleConfig) = when {
            !config.enabled -> OFF
            !config.ringing -> NOTIFICATION
            config.fullScreen -> FULL_SCREEN
            else -> RINGING
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DurationDialog(minutes: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val presets = listOf(5, 15, 30, 60)
    var text by remember { mutableStateOf(minutes.toString()) }
    var custom by remember { mutableStateOf(minutes !in presets) }
    val amount = text.toIntOrNull()?.takeIf { it in 1..1440 }
    ReminderDialog("Duration", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(onClick = { amount?.let(onSave) }, enabled = amount != null) { Text("Set duration") }
    }) {
        Text("Choose how many minutes you have to finish. After that, completion counts as late. Synced events use the same duration.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (value in presets) FilterChip(selected = !custom && amount == value,
                onClick = { custom = false; text = value.toString() }, label = { Text(value.toString()) })
        }
        if (custom) OutlinedTextField(text, { text = it.filter(Char::isDigit).take(4) }, label = { Text("Minutes") },
            singleLine = true, keyboardOptions = KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        else TextButton(onClick = { custom = true }) { Text("Custom minutes") }
    }
}
