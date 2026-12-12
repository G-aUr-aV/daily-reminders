package dev.gaurav.dailyrhythm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val tabLabels = listOf("Today", "Reminders", "History")
private val tabIcons = listOf(R.drawable.ic_reminder_alarm, R.drawable.ic_reminder_list, R.drawable.ic_reminder_history)

@Composable
internal fun AgendaDock(tab: Int, onCreate: (() -> Unit)?, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val largeText = LocalDensity.current.fontScale >= 1.35f
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (keyboardVisible && tab == 0) return
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (onCreate != null) {
            Button(onClick = onCreate, shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 490.dp)
                .fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp).heightIn(min = 50.dp)
                .semantics { contentDescription = "Add reminder" }) {
                ReminderIcon(ReminderGlyph.ADD, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add reminder")
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Surface(color = colors.surfaceContainerLow) {
            Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().selectableGroup()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                tabLabels.forEachIndexed { index, label ->
                    val selected = index == tab
                    val weight = if (largeText) when (index) { 0 -> .76f; 1 -> 1.31f; else -> .93f } else 1f
                    Column(Modifier.weight(weight)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) })
                        .heightIn(min = 60.dp).padding(horizontal = 2.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        val ink = if (selected) colors.primary else colors.onSurfaceVariant
                        Box(Modifier.width(48.dp).height(24.dp)
                            .background(if (selected) colors.primaryContainer else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(painterResource(tabIcons[index]), null, Modifier.size(17.dp), tint = ink)
                        }
                        Text(label, style = MaterialTheme.typography.labelMedium, color = ink,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AgendaMasthead(tab: Int, date: LocalDate, today: LocalDate, onDate: () -> Unit,
                           onSettings: () -> Unit, onExport: (() -> Unit)?, onReorder: (() -> Unit)? = null,
                           onImport: (() -> Unit)? = null,
                           dayType: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val skyButtonColors = ButtonDefaults.textButtonColors(contentColor = colors.onBackground)
    if (tab != 0) {
        val stackActions = LocalDensity.current.fontScale >= 1.35f
        val stackScheduleHeader = stackActions && onImport != null
        val title: @Composable (Modifier) -> Unit = { modifier ->
            Text(if (tab == 1) "Schedules" else "History", modifier.semantics { heading() },
                style = if (stackActions) MaterialTheme.typography.headlineMedium
                else MaterialTheme.typography.headlineLarge.copy(fontSize = 39.sp, lineHeight = 46.sp),
                color = colors.onBackground)
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
            if (stackScheduleHeader) title(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (!stackScheduleHeader) title(Modifier.weight(1f))
                if (!stackActions && onExport != null) TextButton(onClick = onExport) { Text("Export") }
                IconButton(onClick = onSettings, modifier = Modifier.semantics { contentDescription = "Settings" }) {
                    ReminderIcon(ReminderGlyph.SETTINGS, Modifier.size(20.dp))
                }
                if (onImport != null) ScheduleActions(onImport, onReorder)
            }
            if (stackActions && onExport != null) TextButton(onClick = onExport) { Text("Export") }
        }
        return
    }
    val title = when {
        tab != 0 || date == today -> tabLabels[tab]
        date == today.plusDays(1) -> "Tomorrow"
        date == today.minusDays(1) -> "Yesterday"
        else -> "Day plan"
    }
    val fontScale = LocalDensity.current.fontScale
    val largeText = fontScale >= 1.35f
    val modifier = if (tab == 0) {
        val sky = when {
            colors.background == Color.Black -> Color.Black
            colors.background.luminance() < .35f -> Color(0xFF202038)
            else -> Color(0xFFF4F0FF)
        }
        Modifier.background(sky).padding(horizontal = 24.dp)
    } else Modifier
    Column(Modifier.fillMaxWidth().then(modifier).padding(top = 6.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (tab == 1) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            } else {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = onDate, colors = skyButtonColors, contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.semantics { contentDescription = "Choose date · ${dayLabel(date)}" }) {
                        Text(dayLabel(date), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(4.dp))
                        Icon(painterResource(R.drawable.ic_reminder_expand), null, Modifier.size(16.dp))
                    }
                }
            }
            if (tab == 0) {
                IconButton(onClick = onSettings, modifier = Modifier.semantics { contentDescription = "Settings" }) {
                    ReminderIcon(ReminderGlyph.SETTINGS, Modifier.size(20.dp))
                }
            } else Surface(onClick = onSettings, shape = CircleShape, color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant),
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Settings" }) {
                Box(contentAlignment = Alignment.Center) { ReminderIcon(ReminderGlyph.SETTINGS) }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stackActions = largeText || maxWidth < (300 * fontScale).dp
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        style = if (!largeText) MaterialTheme.typography.headlineLarge.copy(fontSize = 51.sp, lineHeight = 58.sp)
                        else MaterialTheme.typography.headlineLarge, color = colors.onBackground)
                    if (!stackActions) {
                        dayType?.invoke()
                        if (onExport != null) TextButton(onClick = onExport, colors = skyButtonColors) { Text("Export") }
                    }
                }
                if (stackActions) {
                    dayType?.invoke()
                    if (onExport != null) TextButton(onClick = onExport, colors = skyButtonColors) { Text("Export") }
                }
            }
        }
    }
}

@Composable
private fun ScheduleActions(onImport: () -> Unit, onReorder: (() -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.semantics {
            contentDescription = "Schedule options"
        }) {
            ReminderIcon(ReminderGlyph.MORE, Modifier.size(20.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Import reminders") }, onClick = {
                expanded = false
                onImport()
            })
            if (onReorder != null) DropdownMenuItem(text = { Text("Reorder") }, onClick = {
                expanded = false
                onReorder()
            })
        }
    }
}

@Composable
internal fun AgendaDayType(type: DayType, editable: Boolean, onSelect: (DayType) -> Unit, onReset: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    if (!editable) {
        Text(type.label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { expanded = true }, label = { Text(type.label) },
            shape = CircleShape, trailingIcon = {
                Icon(painterResource(R.drawable.ic_reminder_expand), null, Modifier.size(14.dp))
            }, modifier = Modifier.semantics { contentDescription = "Day type · ${type.label}" })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DayType.entries.filter { it != DayType.WEEKEND }.forEach { next ->
                DropdownMenuItem(text = { Text(next.label) }, onClick = {
                    expanded = false
                    if (next != type) onSelect(next)
                })
            }
            if (onReset != null) DropdownMenuItem(text = { Text("Use usual day") }, onClick = {
                expanded = false
                onReset()
            })
        }
    }
}
