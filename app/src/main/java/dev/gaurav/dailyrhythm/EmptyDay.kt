package dev.gaurav.dailyrhythm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun EmptyDay(
    onCreate: (() -> Unit)?, firstUse: Boolean, onSamples: () -> Unit, onPick: (ReminderSample) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(if (firstUse) "Start your day" else "Your day is open",
            Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        Text("Set a time or choose Anytime.", Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        if (onCreate != null) {
            Button(onClick = onCreate, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 54.dp)
                    .semantics { contentDescription = "Add reminder" }) {
                ReminderIcon(ReminderGlyph.ADD, Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add reminder")
            }
        }
        if (firstUse) {
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onSamples),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Sample routines", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text("View all", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Icon(androidx.compose.ui.res.painterResource(ReminderGlyph.NEXT.resource), null,
                    Modifier.size(20.dp), tint = colors.primary)
            }
            SampleRoutines(listOf(ReminderSample.WEEKEND, ReminderSample.OFFICE, ReminderSample.MORNING), onPick)
        }
    }
}

@Composable
internal fun SampleRoutines(samples: List<ReminderSample>, onPick: (ReminderSample) -> Unit) {
    val showSymbol = LocalDensity.current.fontScale < 1.35f
    AgendaPanel {
        samples.forEachIndexed { index, sample ->
            val repeat = ReminderDraft.repeat(RepeatRule(sample.repeat))
            val summary = when {
                sample.steps.isNotEmpty() -> "Reading · ${sample.steps.size} passages"
                sample.checklist.isNotEmpty() -> "Checklist · ${sample.checklist.size} steps"
                else -> "$repeat · ${clockLabel(sample.time)}"
            }
            if (index > 0) AgendaPanelDivider()
            SettingsRow(sample.title, summary, grouped = true, leading = {
                if (showSymbol) ReminderEmblem(sample.title, null, sample.steps.isNotEmpty(),
                    sample.checklist.isNotEmpty(), size = 38.dp)
            }) { onPick(sample) }
        }
    }
}
