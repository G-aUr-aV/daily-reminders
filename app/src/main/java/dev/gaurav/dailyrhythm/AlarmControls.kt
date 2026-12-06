package dev.gaurav.dailyrhythm

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** In-app controls for the current ringing session and its queued alarms. */
@Composable
internal fun AlarmControls(bridge: LiveReminders, onDismiss: () -> Unit, onNotice: (String) -> Unit,
                           onChange: () -> Unit, onOpen: (LiveAlert) -> Unit) {
    val context = LocalContext.current
    val pureBlack = remember(context) { Appearance.read(Preferences(context)) == Appearance.PURE_BLACK }
    AgendaTheme(dark = true, pureBlack = pureBlack) {
        AlarmControlsContent(bridge, onDismiss, onNotice, onChange, onOpen)
    }
}

@Composable
private fun AlarmControlsContent(bridge: LiveReminders, onDismiss: () -> Unit, onNotice: (String) -> Unit,
                                 onChange: () -> Unit, onOpen: (LiveAlert) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            tick++
        }
    }
    val context = LocalContext.current
    val preferences = remember(context) { Preferences(context) }
    val revision by preferences.changes.collectAsStateWithLifecycle()
    val session by RingingService.presentation.collectAsStateWithLifecycle()
    val snapshot = session
    val loaded = remember(bridge, revision, snapshot) { runCatching { bridge.state() } }
    val occurrences = remember(bridge, revision, snapshot) {
        snapshot?.alerts.orEmpty().associate { alert ->
            alert.token to runCatching { bridge.ringing(alert)?.first }.getOrNull()
        }
    }
    val rows = remember(snapshot, loaded, occurrences) {
        val state = loaded.getOrNull()
        if (snapshot == null || state == null) emptyList()
        else AlarmPresentation.rows(snapshot, state) { occurrences[it.token]?.title ?: "Alarm" }
    }
    val colors = MaterialTheme.colorScheme
    ReminderDialog("Alarm controls", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Close") }
    }) {
        when {
            loaded.isFailure -> Text("Alarm controls are temporarily unavailable.")
            snapshot == null -> Text("No active alarm")
            rows.isEmpty() -> Text("Alarm controls are temporarily unavailable.")
            else -> {
                val left = remember(snapshot, tick) { ((snapshot.deadlineElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000 }
                val enabled = left > 0
                Text("Stops automatically in ${left / 60}:${(left % 60).toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                rows.forEach { row -> key(row.alert.token) {
                    val occurrence = occurrences[row.alert.token]
                    fun perform(op: String) {
                        runCatching { bridge.sessionAction(row.alert.id, row.alert.token, snapshot.sessionToken, op) }
                            .onSuccess { onChange() }.onFailure { onNotice(it.message ?: "Alert action failed.") }
                        tick++
                    }
                    var moreSnooze by remember { mutableStateOf(false) }
                    EditorPanel {
                        Column(Modifier.padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val time = clockLabel(row.alert.trigger.atZone(java.time.ZoneId.systemDefault()).toLocalTime())
                                Text(listOfNotNull(row.status, time).joinToString(" · "),
                                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                                Text(row.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            }
                            if (occurrence?.version?.kind == ItemKind.ROUTINE) AlarmDoneButton(enabled) { perform("done") }
                            QuickAlarmSnoozes(enabled, ::perform)
                            OutlinedButton(enabled = enabled, onClick = { perform("stop") },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondary)) { Text("Stop alarm") }
                        }
                        EditorOption(if (moreSnooze) "Hide snooze options" else "More snooze options",
                            enabled = enabled, expanded = moreSnooze) { moreSnooze = !moreSnooze }
                        if (moreSnooze && enabled) Column(Modifier.padding(horizontal = 14.dp)) {
                            SnoozeOptions { until ->
                                runCatching { bridge.snooze(row.alert, until, snapshot.sessionToken) }
                                    .onSuccess { onChange() }.onFailure { onNotice(it.message ?: "Couldn’t snooze alarm.") }
                                tick++
                            }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.outlineVariant)
                        EditorOption("Open reminder", enabled = enabled) {
                            runCatching {
                                if (bridge.state().active[row.alert.id]?.token == row.alert.token &&
                                    RingingService.accepts(row.alert, snapshot.sessionToken)) onOpen(row.alert)
                                else onNotice("This alarm has changed.")
                            }.onFailure { onNotice(it.message ?: "Couldn’t open reminder.") }
                        }
                    }
                } }
            }
        }
    }
}
