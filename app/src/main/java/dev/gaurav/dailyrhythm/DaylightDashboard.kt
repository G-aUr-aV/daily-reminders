package dev.gaurav.dailyrhythm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val tabLabels = listOf("Today", "Reminders", "History")
private val tabIcons = listOf(R.drawable.ic_reminder_calendar_days, R.drawable.ic_reminder_list, R.drawable.ic_reminder_history)

@Composable
internal fun AgendaRail(tab: Int, onCreate: (() -> Unit)?, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val width = (92 * LocalDensity.current.fontScale.coerceIn(1f, 2f)).dp
    NavigationRail(
        containerColor = colors.surfaceContainerLow,
        windowInsets = WindowInsets(0),
        modifier = Modifier.width(width),
        header = {
            // Keeping the header slot reserves each destination's position when Add is unavailable.
            Box(Modifier.height(82.dp), contentAlignment = Alignment.Center) {
                if (onCreate != null) AddReminderButton(onCreate)
            }
        }
    ) {
        tabLabels.forEachIndexed { index, label ->
            NavigationRailItem(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                selected = tab == index, onClick = { onSelect(index) },
                icon = { Icon(painterResource(tabIcons[index]), null, Modifier.size(24.dp)) },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = colors.primary, selectedTextColor = colors.primary,
                    indicatorColor = colors.primaryContainer
                )
            )
        }
    }
}

@Composable
internal fun AgendaDock(tab: Int, onCreate: (() -> Unit)?, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val largeText = density.fontScale >= 1.35f
    val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
    if (keyboardVisible && tab == 0) return
    Surface(color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(color = colors.outlineVariant)
            BoxWithConstraints(Modifier.widthIn(max = 680.dp).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                val compact = largeText && maxWidth < 375.dp && onCreate != null
                Row(Modifier.fillMaxWidth().heightIn(min = 79.dp)
                    .padding(start = if (compact) 4.dp else 8.dp, end = when {
                        compact -> 6.dp
                        onCreate == null -> 8.dp
                        else -> 24.dp
                    }), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                        tabLabels.forEachIndexed { index, label ->
                            AgendaTab(index, label, selected = index == tab, largeText = largeText, compact = compact,
                                onSelect = { onSelect(index) })
                        }
                    }
                    if (onCreate != null) {
                        Spacer(Modifier.width(4.dp))
                        AddReminderButton(onCreate, if (compact) Modifier.size(48.dp) else Modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.AgendaTab(index: Int, label: String, selected: Boolean, largeText: Boolean, compact: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val weight = when {
        compact -> when (index) { 0 -> .74f; 1 -> 1.34f; else -> .92f }
        largeText -> when (index) { 0 -> .77f; 1 -> 1.36f; else -> .87f }
        else -> 1f
    }
    val ink by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant,
        tween(180), label = "Navigation icon and label")
    val tint by animateColorAsState(if (selected) colors.primaryContainer else colors.primaryContainer.copy(alpha = 0f),
        tween(180), label = "Navigation selection")
    Column(Modifier.weight(weight).heightIn(min = 68.dp).clip(RoundedCornerShape(18.dp))
        .selectable(selected = selected, role = Role.Tab, onClick = onSelect)
        .padding(horizontal = if (compact) 0.dp else 2.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 54.dp).fillMaxWidth().height(30.dp)
            .background(tint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(tabIcons[index]), null, Modifier.size(22.dp), tint = ink)
        }
        Spacer(Modifier.height(5.dp))
        Text(label, style = if (compact) MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)
            else MaterialTheme.typography.labelMedium,
            color = ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AddReminderButton(onCreate: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onCreate, modifier = modifier.size(54.dp).semantics {
        role = Role.Button
        contentDescription = "Add reminder"
    }, shape = RoundedCornerShape(18.dp), color = colors.primary, contentColor = colors.onPrimary) {
        Box(contentAlignment = Alignment.Center) {
            ReminderIcon(ReminderGlyph.ADD, Modifier.size(30.dp))
        }
    }
}

@Composable
internal fun AgendaMasthead(tab: Int, onSettings: () -> Unit, onExport: (() -> Unit)?,
    onReorder: (() -> Unit)? = null, onImport: (() -> Unit)? = null, onSamples: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val settings: @Composable () -> Unit = {
        IconButton(onClick = onSettings, modifier = Modifier.semantics { contentDescription = "Settings" }) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                ReminderIcon(ReminderGlyph.SETTINGS, Modifier.size(23.dp))
            }
        }
    }
    val large = fontScale >= 1.35f
    val stackTitle = large && onImport != null
    val heading: @Composable (Modifier) -> Unit = { modifier ->
        Text(tabLabels[tab], modifier.semantics { heading() },
            style = if (large) MaterialTheme.typography.headlineMedium
            else MaterialTheme.typography.headlineLarge.copy(fontSize = 37.sp, lineHeight = 48.sp),
            color = colors.onBackground)
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 14.dp)) {
        if (stackTitle) heading(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically) {
            if (!stackTitle) heading(Modifier.weight(1f))
            if (!large && onExport != null) TextButton(onClick = onExport) { Text("Export") }
            settings()
            if (onImport != null) ScheduleActions(onImport, onReorder, onSamples)
        }
        if (large && onExport != null) TextButton(onClick = onExport) { Text("Export") }
    }
}

@Composable
private fun ScheduleActions(onImport: () -> Unit, onReorder: (() -> Unit)?, onSamples: (() -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.semantics {
            contentDescription = "Reminder options"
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
            if (onSamples != null) DropdownMenuItem(text = { Text("Sample routines") }, onClick = {
                expanded = false
                onSamples()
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
        Box(Modifier.heightIn(min = 48.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClick = { expanded = true })
            .semantics { contentDescription = "Day type · ${type.label}" }, contentAlignment = Alignment.Center) {
            Row(Modifier.heightIn(min = 36.dp).background(colors.secondaryContainer, CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(type.label, style = MaterialTheme.typography.labelLarge, color = colors.onSecondaryContainer)
                Icon(painterResource(R.drawable.ic_reminder_expand), null, Modifier.size(14.dp),
                    tint = colors.onSecondaryContainer)
            }
        }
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
