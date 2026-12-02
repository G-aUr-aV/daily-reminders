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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** The top of the page follows the local day. The AMOLED canvas stays black. */
@Composable
internal fun DaylightBackdrop(hour: Int, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val paper = colors.background
    val dark = paper.luminance() < .3f
    val (west, east) = when (hour) {
        in 5..9 -> Color(0xFFC3B6FF) to Color(0xFFF3C2D6)
        in 10..16 -> Color(0xFFA9C6FF) to Color(0xFFEBC4E1)
        in 17..20 -> Color(0xFFB4A3FF) to Color(0xFFF3A3C0)
        else -> Color(0xFFA9B3F1) to Color(0xFFDBC1EB)
    }
    Box(Modifier.fillMaxSize().background(paper).drawWithCache {
        val radius = size.maxDimension.coerceAtLeast(1f)
        val opacity = if (dark) .21f else .75f
        fun skyGlow(color: Color, x: Float, reach: Float) = Brush.radialGradient(
            listOf(color.copy(alpha = opacity), color.copy(alpha = 0f)),
            center = Offset(size.width * x, 0f), radius = radius * reach
        )
        val lavender = skyGlow(west, 0f, .72f)
        val rose = skyGlow(east, 1.04f, .52f)
        onDrawBehind {
            if (paper != Color.Black) {
                drawRect(lavender)
                drawRect(rose)
            }
        }
    }) { content() }
}

private val tabLabels = listOf("Today", "Reminders", "History")
private val tabIcons = listOf(R.drawable.ic_agenda_sun, R.drawable.ic_reminder_list, R.drawable.ic_reminder_history)

@Composable
internal fun AgendaDock(tab: Int, onCreate: (() -> Unit)?, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val largeText = LocalDensity.current.fontScale >= 1.35f
    val sideMargin = if (largeText) 4.dp else 12.dp
    Column(Modifier.fillMaxWidth().windowInsetsPadding(
        WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    ).padding(start = sideMargin, end = sideMargin, bottom = 6.dp, top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (onCreate != null) {
            Button(onClick = onCreate, modifier = Modifier.widthIn(max = 490.dp).fillMaxWidth()
                .padding(horizontal = 4.dp).heightIn(min = 48.dp)
                .semantics { contentDescription = "Add reminder" }) {
                ReminderIcon(ReminderGlyph.ADD)
                Spacer(Modifier.width(6.dp))
                Text("Add reminder")
            }
        }
        Surface(shape = RoundedCornerShape(26.dp), color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant), shadowElevation = 2.dp) {
            Row(Modifier.widthIn(max = 500.dp).fillMaxWidth().selectableGroup().padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                tabLabels.forEachIndexed { index, label ->
                    val selected = index == tab
                    // Give the longest label enough room when Android scales text to 200%.
                    val weight = if (largeText) when (index) { 0 -> .76f; 1 -> 1.31f; else -> .93f } else 1f
                    Column(Modifier.weight(weight).clip(RoundedCornerShape(21.dp))
                        .background(if (selected) colors.primaryContainer else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) })
                        .heightIn(min = 52.dp).padding(horizontal = 2.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        val ink = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                        Icon(painterResource(tabIcons[index]), null, Modifier.size(20.dp), tint = ink)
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
                           onSettings: () -> Unit, onExport: (() -> Unit)?, dayType: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val skyButtonColors = ButtonDefaults.textButtonColors(contentColor = colors.onPrimaryContainer)
    val title = when {
        tab != 0 || date == today -> tabLabels[tab]
        date == today.plusDays(1) -> "Tomorrow"
        date == today.minusDays(1) -> "Yesterday"
        else -> "Day plan"
    }
    val largeText = LocalDensity.current.fontScale >= 1.35f
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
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
            Surface(onClick = onSettings, shape = CircleShape, color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant),
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Settings" }) {
                Box(contentAlignment = Alignment.Center) { ReminderIcon(ReminderGlyph.SETTINGS) }
            }
        }
        if (tab != 1) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge, color = colors.onBackground)
                if (!largeText) dayType?.invoke()
                if (onExport != null && !largeText) TextButton(onClick = onExport, colors = skyButtonColors) { Text("Export") }
            }
            if (largeText) {
                dayType?.invoke()
                if (onExport != null) TextButton(onClick = onExport, colors = skyButtonColors) { Text("Export") }
            }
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
