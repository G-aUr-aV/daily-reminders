package dev.gaurav.dailyrhythm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Editor choices map to the existing on-disk routine and reading models. */
internal enum class ReminderFormat(val label: String, val glyph: Int) {
    SIMPLE("Simple", R.drawable.ic_reminder_bell),
    CHECKLIST("Checklist", R.drawable.ic_reminder_list_todo),
    READING("Reading", R.drawable.ic_reminder_book_open);

    companion object {
        fun from(version: PlanVersion?) = when {
            version?.kind == ItemKind.RITUAL -> READING
            !version?.checklist.isNullOrEmpty() -> CHECKLIST
            else -> SIMPLE
        }
    }
}

internal fun checklistValues(steps: List<String>): List<String> {
    val filled = steps.filter(String::isNotBlank)
    require(filled.isNotEmpty()) { "Add a step or choose Simple." }
    require(filled.size <= 20 && filled.all { it.length <= 120 }) { "Use up to 20 steps of 120 characters each." }
    require(filled.distinctBy { it.trim() }.size == filled.size) { "Give each step a different name." }
    // Progress is keyed by the exact step, including spaces on previously imported lists.
    return filled
}

@Composable
internal fun FormatSelector(selected: ReminderFormat, onSelect: (ReminderFormat) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val vertical = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.2f
        val option: @Composable (ReminderFormat, Modifier) -> Unit = { item, modifier ->
            val active = selected == item
            val ink = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant
            val icon: @Composable () -> Unit = {
                Icon(painterResource(if (active) R.drawable.ic_reminder_check else item.glyph), null,
                    Modifier.size(21.dp), tint = ink)
            }
            val label: @Composable () -> Unit = { Text(item.label, color = ink, style = MaterialTheme.typography.labelLarge) }
            val target = modifier.clip(MaterialTheme.shapes.medium)
                .background(if (active) colors.secondaryContainer else colors.surfaceContainerLow)
                .selectable(active, role = Role.RadioButton) { onSelect(item) }.heightIn(min = 52.dp)
            if (vertical) Row(target.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) { icon(); label() }
            else Column(target.padding(vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)) { icon(); label() }
        }
        if (vertical) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ReminderFormat.entries.forEach { option(it, Modifier.fillMaxWidth()) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReminderFormat.entries.forEach { option(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun ChecklistEditor(steps: List<String>, onChange: (List<String>) -> Unit) {
    val focus = remember { FocusRequester() }
    var focusNew by remember { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Checking the last step completes this reminder.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        steps.forEachIndexed { index, value ->
            val duplicate = value.isNotBlank() && steps.take(index).any { it.trim() == value.trim() }
            OutlinedTextField(value, { text ->
                onChange(steps.toMutableList().apply { set(index, text.take(121)) })
            }, Modifier.fillMaxWidth().then(if (index == steps.lastIndex) Modifier.focusRequester(focus) else Modifier),
                label = { Text("Step ${index + 1}") }, shape = MaterialTheme.shapes.small,
                isError = duplicate || value.length > 120,
                supportingText = when {
                    duplicate -> ({ Text("Use a different step name.") })
                    value.length > 120 -> ({ Text("Use 120 characters or fewer.") })
                    else -> null
                }, trailingIcon = if (steps.size == 1) null else ({
                    IconButton(onClick = {
                        if (value.isBlank()) onChange(steps.filterIndexed { i, _ -> i != index })
                        else remove = index
                    }, modifier = Modifier.semantics { contentDescription = "Remove step ${index + 1}" }) {
                        Text("×", style = MaterialTheme.typography.titleLarge)
                    }
                }))
        }
        if (steps.size < 20) TextButton(onClick = { focusNew = true; onChange(steps + "") }) {
            ReminderIcon(ReminderGlyph.ADD, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add step")
        }
    }
    LaunchedEffect(steps.size) { if (focusNew) { focus.requestFocus(); focusNew = false } }
    remove?.let { index ->
        ReminderDialog("Remove step?", { remove = null }, footer = {
            TextButton(onClick = { remove = null }) { Text("Cancel") }
            Button(onClick = { remove = null; onChange(steps.filterIndexed { i, _ -> i != index }) }) { Text("Remove") }
        }) { Text(steps[index]) }
    }
}
