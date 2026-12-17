package dev.gaurav.dailyrhythm

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun AlarmDiagnosticsDialog(bridge: LiveReminders, planner: FlexiblePlanner, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val storage = remember(context) { Preferences(context) }
    val revision by storage.changes.collectAsStateWithLifecycle()
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed++ }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val stored = remember(storage, revision, resumed) {
        runCatching { (storage.liveSnapshot() ?: LiveState()) to (storage.planSnapshot() ?: planner.state) }
    }
    val issues = remember(stored, resumed, today) {
        stored.mapCatching { (live, plan) ->
            alarmSetupIssues(context, bridge, live, plan, today, storage.get(RhythmStore.REMINDERS_KEY) == "false")
        }
    }
    var dates by rememberSaveable { mutableStateOf<DateWindow?>(null) }
    var choosingDates by rememberSaveable { mutableStateOf(false) }
    var limit by rememberSaveable(dates) { mutableIntStateOf(8) }
    val activity = remember(stored, dates, zone) {
        stored.getOrNull()?.let { (live, plan) ->
            val events = dates?.let { range -> live.events.filter { it.at.atZone(zone).toLocalDate() in range } } ?: live.events
            recentAlarmActivity(events, plan, dates != null)
        }
    }
    var hideNames by rememberSaveable { mutableStateOf(false) }

    ReminderDialog("Alarm diagnostics", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Close") }
    }) {
        EditorGroup("Alarm setup") {
            val setup = issues.getOrNull()
            when {
                setup == null -> {
                    Text("Alarm setup could not be checked.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { resumed++ }) { Text("Try again") }
                }
                setup.isEmpty() -> Text("No setup issues found.", style = MaterialTheme.typography.bodyMedium)
                else -> setup.forEachIndexed { index, issue ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(issue.title, style = MaterialTheme.typography.titleSmall)
                    Text(issue.explanation, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        when (val action = issue.action) {
                            AlarmSetupAction.ReviewAlerts -> onDismiss()
                            is AlarmSetupAction.AndroidSettings -> openSystem(context, action.intent)
                        }
                    }) { Text(issue.action.title) }
                }
            }
        }

        EditorGroup("Recent alarm activity", framed = false) {
            HistoryDateButton(dates) { choosingDates = true }
            when {
                activity == null -> AlarmActivityMessage("The alarm activity log could not be read.")
                activity.isEmpty() -> AlarmActivityMessage(if (dates == null) "No alarm activity recorded yet."
                    else "No alarm activity on these dates.")
                else -> {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(hideNames, role = Role.Switch, onValueChange = { hideNames = it }),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hide reminder names", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = hideNames, onCheckedChange = null)
                    }
                    activity.take(limit).groupBy { it.event.at.atZone(zone).toLocalDate() }.forEach { (date, entries) ->
                        Text(dayLabel(date), Modifier.padding(start = 4.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AgendaPanel {
                            entries.forEachIndexed { index, entry ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                key(entry.event.id) { AlarmActivityEntry(entry, zone, today, hideNames) }
                            }
                        }
                    }
                    if (activity.size > limit) TextButton(onClick = { limit += 8 }) { Text("Show more") }
                }
            }
        }
    }
    if (choosingDates) DateFilterDialog(dates, today, today, onDismiss = { choosingDates = false }) {
        dates = it
        choosingDates = false
    }
}

@Composable
private fun AlarmActivityMessage(message: String) {
    AgendaPanel {
        Text(message, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private sealed interface AlarmSetupAction {
    val title: String

    data object ReviewAlerts : AlarmSetupAction {
        override val title = "Review alert settings"
    }

    data class AndroidSettings(override val title: String, val intent: Intent?) : AlarmSetupAction
}

private data class AlarmSetupIssue(val title: String, val explanation: String, val action: AlarmSetupAction)

private fun alarmSetupIssues(
    context: Context, bridge: LiveReminders, live: LiveState, plan: FlexState, today: LocalDate, alertsPaused: Boolean
): List<AlarmSetupIssue> = buildList {
    val manager = context.getSystemService(NotificationManager::class.java)
    val enabled = live.configs.filter { (id, config) ->
        config.enabled && id !in plan.deleted && plan.items[id]?.at(today)?.archived == false
    }
    val notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
    if (alertsPaused) add(AlarmSetupIssue("Alerts are paused", "Turn off Pause alerts to resume delivery.", AlarmSetupAction.ReviewAlerts))
    if (!notificationsAllowed) add(AlarmSetupIssue("Notifications are off", "Allow notifications so reminders and alarm controls can appear.",
        AlarmSetupAction.AndroidSettings("Open notification settings", notificationSettingsIntent(context, null))))
    if (Build.VERSION.SDK_INT >= 31 && enabled.any { it.value.precise } && !bridge.exactAllowed()) {
        add(AlarmSetupIssue("Precise alarms are off", "Allow alarms and reminders for alerts set to an exact time.",
            AlarmSetupAction.AndroidSettings("Open alarm access", alarmAccessIntent(context, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))))
    }
    if (notificationsAllowed) {
        val alarmChannel = RingingService.mutedChannel(context).takeIf { enabled.any { it.value.ringing } }
        val reminderChannel = enabled.keys.map(AndroidLivePlatform::channel).firstOrNull {
            manager.getNotificationChannel(it)?.importance == NotificationManager.IMPORTANCE_NONE
        }
        if (alarmChannel != null || reminderChannel != null) {
            val channel = alarmChannel ?: reminderChannel
            add(AlarmSetupIssue("An alert channel is off", "Enable the channel in Android to receive its alerts.",
                AlarmSetupAction.AndroidSettings("Open channel settings", notificationSettingsIntent(context, channel))))
        }
    }
    if (Build.VERSION.SDK_INT >= 34 && enabled.any { it.value.ringing && it.value.fullScreen } && !manager.canUseFullScreenIntent()) {
        add(AlarmSetupIssue("Lock screen display is off", "Allow lock screen alarms to show their controls while the device is locked.",
            AlarmSetupAction.AndroidSettings("Open lock screen access", alarmAccessIntent(context, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT))))
    }
}

private data class AlarmOccurrenceHistory(
    val itemId: String, val event: AlertEvent, val title: String?, val test: Boolean,
    val report: Entry?, val events: List<AlertEvent>
)

private fun recentAlarmActivity(events: List<AlertEvent>, plan: FlexState, filtered: Boolean): List<AlarmOccurrenceHistory> {
    val occurrences = events.asReversed().groupBy { it.id }.mapNotNull { (id, history) ->
        val (item, date, suffix) = runCatching { FlexiblePlanner.parts(id) }.getOrNull() ?: return@mapNotNull null
        val ordered = history.sortedByDescending { it.at }
        val latest = ordered.firstOrNull { it.status != "QUEUED" } ?: ordered.first()
        val test = suffix == "test"
        val report = plan.reports[id].takeUnless { test }
        val title = report?.titleAtReport ?: plan.rituals[id]?.title ?: plan.items[item]?.at(date)?.title
        AlarmOccurrenceHistory(item, latest, title, test, report?.entry?.takeUnless { it.outcome == Outcome.UNLOGGED }, ordered)
    }
    if (filtered) return occurrences.sortedByDescending { it.event.at }
    // Scheduling several future occurrences together can crowd out recent deliveries.
    val (scheduled, other) = occurrences.partition { it.event.status == "QUEUED" }
    val recentSchedules = scheduled.sortedByDescending { it.event.at }.distinctBy { it.itemId }
        .take(if (other.isEmpty()) 8 else 2)
    return (other + recentSchedules).sortedByDescending { it.event.at }.take(8)
}

@Composable
private fun AlarmActivityEntry(entry: AlarmOccurrenceHistory, zone: ZoneId, today: LocalDate, hideNames: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = diagnosticLabel(entry.event)
    val at = entry.event.at.atZone(zone)
    val color = if (entry.event.status.endsWith("BLOCKED")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val title = when {
        !hideNames && entry.title != null -> entry.title
        entry.test -> "Test notification"
        else -> "Reminder"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(
            role = Role.Button,
            onClickLabel = if (expanded) "Hide technical details" else "Show technical details"
        ) { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text("${clockLabel(at.toLocalTime())} · ${label.status}", style = MaterialTheme.typography.bodyMedium, color = color)
            val context = diagnosticContext(label, zone, today)
            if (context != null) Text(context, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            entry.report?.let { report ->
                val outcome = when (report.outcome) {
                    Outcome.DONE -> "Reminder marked done"
                    Outcome.LATE -> "Reminder marked done late"
                    Outcome.SKIPPED -> "Reminder marked skipped"
                    Outcome.UNLOGGED -> null
                }
                outcome?.let {
                    val logged = report.loggedAt?.let { time ->
                        diagnosticTime(time, zone, at.toLocalDate())
                    }
                    Text(if (logged == null) outcome else "$outcome at $logged", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ReminderIcon(ReminderGlyph.EXPAND, Modifier.rotate(if (expanded) 180f else 0f))
    }
    if (expanded) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Technical details", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
            Text("Times shown in device time", style = MaterialTheme.typography.bodySmall)
            entry.events.take(6).forEach { event ->
                val details = diagnosticLabel(event)
                val eventTime = event.at.atZone(zone)
                val time = clockLabel(eventTime.toLocalTime())
                val whenText = if (eventTime.toLocalDate() == at.toLocalDate()) time else "${shortDate(eventTime.toLocalDate())} · $time"
                Text("$whenText · ${details.code}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                diagnosticContext(details, zone, at.toLocalDate())?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

private data class DiagnosticLabel(
    val status: String, val code: String, val context: String? = null, val target: Pair<String, Instant>? = null
)

@Composable
private fun diagnosticContext(label: DiagnosticLabel, zone: ZoneId, referenceDate: LocalDate): String? =
    label.target?.let { (prefix, instant) -> "$prefix ${diagnosticTime(instant, zone, referenceDate)}" } ?: label.context

@Composable
private fun diagnosticTime(instant: Instant, zone: ZoneId, referenceDate: LocalDate): String {
    val local = instant.atZone(zone)
    val time = clockLabel(local.toLocalTime())
    return if (local.toLocalDate() == referenceDate) time else "${shortDate(local.toLocalDate())} · $time"
}

private fun diagnosticLabel(event: AlertEvent): DiagnosticLabel {
    val detail = event.detail
    fun label(status: String, context: String? = null, target: Pair<String, Instant>? = null) =
        DiagnosticLabel(status, event.status, context, target)
    return when (event.status) {
        "QUEUED" -> label(
            when {
                detail.startsWith("Ringing alarm scheduled") -> "Alarm scheduled"
                detail.startsWith("Precise reminder queued") -> "Precise reminder scheduled"
                else -> "Reminder scheduled"
            },
            target = diagnosticTarget("Due", detail.substringAfter(" for ", ""))
        )
        "DELIVERED", "DELIVERED_LATE" -> {
            val late = event.status == "DELIVERED_LATE"
            val ringing = detail.startsWith("Ringing requested")
            label(when {
                ringing && late -> "Alarm triggered late"
                ringing -> "Alarm triggered"
                late -> "Notification delivered late"
                else -> "Notification delivered"
            })
        }
        "TEST_QUEUED" -> label("Test notification scheduled")
        "TEST_DELIVERED" -> label("Test notification triggered")
        "TEST_BLOCKED" -> label("Test notification could not be scheduled")
        "RING_STARTING" -> label("Alarm starting")
        "RING_QUEUED" -> label("Alarm waiting to ring", "Another alarm was already playing.")
        "SNOOZE_QUEUED" -> label("Snoozed", target = diagnosticTarget("Until",
            detail.substringAfter(" until ", detail.substringAfter(" for ", ""))))
        "SNOOZE_BLOCKED" -> label("Snooze could not be scheduled")
        "DISMISSED" -> label("Stopped")
        "RING_STOPPED" -> label("Alarm stopped",
            if (detail.startsWith("App task removed")) "The app task closed." else "Audio stopped during the alarm.")
        "SKIPPED_ALERT" -> label("Occurrence skipped")
        "UNANSWERED" -> label("Alarm timed out", "The session reached its five-minute limit.")
        "CANCELLED" -> label("Cancelled", if (detail.startsWith("Test cancelled")) null else "The alert or its schedule changed.")
        "RING_INTERRUPTED" -> label("Alarm interrupted", "The alarm session ended unexpectedly.")
        "SCHEDULE_BLOCKED" -> label("Alert could not be scheduled", blockedAlarmContext(detail))
        "BLOCKED" -> label("Alert blocked", blockedAlarmContext(detail))
        "POST_BLOCKED" -> label("Alert could not appear", blockedAlarmContext(detail))
        "RING_START_BLOCKED", "RING_BLOCKED" -> label("Alarm could not run", blockedAlarmContext(detail))
        "RING_QUEUE_BLOCKED" -> label("Alarm could not join session", "The session reached its queue or time limit.")
        "RECONCILE_BLOCKED" -> label("Alert schedule needs attention", "The reminder was saved. Its alert schedule could not be updated.")
        "AUDIO_HEALTH" -> when {
            detail.startsWith("Selected sound unreadable. Using bundled fallback:") ->
                label("Default sound used", "The selected sound could not be read.")
            detail.startsWith("Audio focus") ->
                label("Alarm audio unavailable", "Android did not give this alarm access to play sound.")
            else -> label("Alarm audio problem", "There was a problem preparing or playing the sound.")
        }
        else -> DiagnosticLabel("Alarm activity recorded", "Unrecognized event")
    }
}

private fun diagnosticTarget(prefix: String, value: String): Pair<String, Instant>? {
    val timestamp = value.substringBefore(' ').trimEnd('.', ';')
    return runCatching { prefix to Instant.parse(timestamp) }.getOrNull()
}

private fun blockedAlarmContext(detail: String): String? = when {
    detail.startsWith("Alarm not enabled: exact access") -> "Android precise alarm access was unavailable."
    detail.startsWith("Notifications not allowed") || detail.startsWith("App notifications blocked") ||
        detail.startsWith("Notification permission changed") -> "Android notifications were off."
    detail.startsWith("Item channel blocked") || detail.startsWith("Ringing controls blocked") ->
        "The Android notification channel was off."
    else -> null
}
