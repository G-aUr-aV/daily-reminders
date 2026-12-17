package dev.gaurav.dailyrhythm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun AppearanceScreen(
    appearance: Appearance, progress: DayProgress, chooseMode: ((Appearance) -> Unit)?, chooseEdition: (Edition) -> Unit
) {
    val edition = LocalEdition.current
    var replay by remember { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
        .background(colors.background)) {
        val large = LocalDensity.current.fontScale >= 1.25f || maxWidth < 315.dp
        Box(Modifier.fillMaxWidth().heightIn(min = maxWidth * 9 / 16)) {
            SceneArt(Modifier.matchParentSize(), fraction = progress.fraction, replay = replay, protectText = large)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 18.dp).fillMaxWidth(if (large) 1f else .58f)) {
                Text("Today", style = MaterialTheme.typography.headlineMedium)
                DayMeter(progress)
            }
        }
    }
    ChoiceGrid("Display", Appearance.entries, minWidth = 156) { mode ->
        val selected = appearance == mode
        val icon = when (mode) {
            Appearance.SYSTEM -> R.drawable.ic_reminder_laptop
            Appearance.LIGHT -> R.drawable.ic_reminder_sun
            Appearance.DARK -> R.drawable.ic_reminder_moon
            Appearance.PURE_BLACK -> R.drawable.ic_reminder_star
        }
        val color = if (selected) colors.onPrimaryContainer else colors.onSurface
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
            .then(if (selected) Modifier.border(1.5.dp, colors.primary, MaterialTheme.shapes.medium) else Modifier)
            .selectable(selected, enabled = chooseMode != null, role = Role.RadioButton) { chooseMode?.invoke(mode) }
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(if (selected) R.drawable.ic_reminder_check else icon), null, Modifier.size(18.dp), tint = color)
            Text(mode.label, color = color, style = MaterialTheme.typography.labelLarge)
        }
    }
    ChoiceGrid("Theme", Edition.entries, minWidth = 142) { item ->
        val selected = item == edition
        val palette = item.colors(LocalNight.current)
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(palette.surfaceContainerLow)
            .then(if (selected) Modifier.border(2.dp, palette.primary, MaterialTheme.shapes.medium) else Modifier)
            .selectable(selected, role = Role.RadioButton) {
                chooseEdition(item)
                replay++
            }) {
            SceneArt(Modifier.fillMaxWidth().aspectRatio(16f / 9f), preview = item, miniature = true)
            Row(Modifier.fillMaxWidth().heightIn(min = 49.dp).padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(item.label, Modifier.weight(1f), color = palette.onSurface, style = MaterialTheme.typography.titleMedium)
                if (selected) Icon(painterResource(R.drawable.ic_reminder_check), null,
                    Modifier.size(23.dp).background(palette.primary, CircleShape).padding(3.dp), tint = palette.onPrimary)
            }
        }
    }
}

@Composable
private fun <T> ChoiceGrid(title: String, options: List<T>, minWidth: Int, option: @Composable (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth.value >= (2 * minWidth + 10) * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            options.chunked(columns).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    group.forEach { Box(Modifier.weight(1f)) { option(it) } }
                    if (group.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
