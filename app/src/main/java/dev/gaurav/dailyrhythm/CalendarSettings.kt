package dev.gaurav.dailyrhythm

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CalendarSettings(revision: Int) {
    val context = LocalContext.current
    val sync = remember(context) { CalendarSync(context) }
    var localRevision by remember { mutableIntStateOf(0) }
    val selected = remember(revision, localRevision) { runCatching { sync.target() }.getOrNull() }
    var show by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    var accountChange by remember { mutableStateOf<CalendarTarget?>(null) }
    var disconnect by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var syncRequested by remember { mutableStateOf(false) }
    var calendarQuery by remember { mutableStateOf<Result<List<CalendarTarget>>?>(null) }
    var queryAttempt by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (CalendarSync.allowed(context)) {
            denied = false
            pick = true
        } else denied = true
    }
    fun choose() {
        actionError = null
        show = false
        if (CalendarSync.allowed(context)) pick = true
        else permission.launch(CalendarSync.permissions)
    }
    fun save(target: CalendarTarget?) {
        actionError = null
        runCatching { sync.select(target); CalendarSync.publishSoon(context) }.onSuccess {
            localRevision++
            pick = false
            disconnect = false
            accountChange = null
        }.onFailure { actionError = "Couldn’t save the calendar connection. Try again." }
    }
    val allowed = CalendarSync.allowed(context)
    val needsCalendars = pick || show && selected != null
    LaunchedEffect(needsCalendars, allowed, queryAttempt) {
        if (needsCalendars && allowed) {
            calendarQuery = null
            calendarQuery = withContext(Dispatchers.IO) { runCatching { sync.calendars() } }
        }
    }
    val choices = calendarQuery?.getOrNull().orEmpty()
    val labels = remember(choices) { calendarPickerLabels(choices) }
    val selectedLabel = selected?.let { target ->
        labels.getOrNull(choices.indexOfFirst(target::isSameCalendar)) ?: target.displayLabel()
    }

    val syncStatus = remember(revision, localRevision) { runCatching { sync.status() }.getOrNull() }
    val status = when {
        selected != null && !allowed -> "Calendar permission needed"
        else -> syncStatus
    }

    SettingsRow("Calendar sync", selectedLabel?.title ?: status ?: "Off", onClick = {
        actionError = null
        syncRequested = false
        show = true
    })
    if (show) ReminderDialog("Calendar sync", onDismiss = { show = false }, footer = {
        TextButton(onClick = { show = false }) { Text(if (selected == null) "Close" else "Done") }
        if (selected == null) Button(onClick = ::choose) { Text("Choose a calendar") }
    }) {
        if (selectedLabel == null) {
            Text("Choose a writable calendar on this device to sync reminder titles, times and outcomes.")
        } else {
            CalendarLabelText(selectedLabel)
            if (allowed) {
                SettingsRow("Sync now", "Update events in ${selectedLabel.title}") {
                    actionError = null
                    runCatching {
                        sync.request()
                        CalendarSync.publishSoon(context)
                    }.onSuccess {
                        syncRequested = true
                    }.onFailure { actionError = "Couldn’t request calendar sync. Try again." }
                }
            }
            SettingsRow("Change calendar", "Choose another writable calendar", onClick = ::choose)
            if (allowed) SettingsRow("Disconnect", "Review the effect on events") {
                actionError = null
                show = false
                disconnect = true
            }
        }
        if (syncRequested) Text("Calendar sync requested.", style = MaterialTheme.typography.bodySmall)
        val result = if (syncRequested && allowed && status != null) "Latest provider result: $status" else status
        result?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Text("Repeating reminders appear up to 30 days ahead. Edit them in Daily Reminders.")
        CalendarActionError(actionError)
    }
    if (pick) ReminderDialog("Choose a calendar", onDismiss = { pick = false }, footer = {
        TextButton(onClick = { pick = false }) { Text("Cancel") }
    }) {
        when {
            calendarQuery == null -> Text("Looking for calendars…")
            calendarQuery?.isFailure == true -> {
                Text("Couldn’t load calendars.")
                TextButton(onClick = { queryAttempt++ }) { Text("Retry") }
            }
            choices.isEmpty() -> Text("No writable calendars found. Add an account or turn on calendar sync in Android Settings.")
            else -> Column {
                choices.forEachIndexed { index, target ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val connected = selected?.isSameCalendar(target) == true
                    CalendarSettingRow(labels[index], connected = connected) {
                        if (selected == null || connected) save(target)
                        else { actionError = null; pick = false; accountChange = target }
                    }
                }
            }
        }
        CalendarActionError(actionError)
    }
    if (denied) ReminderDialog("Allow calendar access", onDismiss = { denied = false }, footer = {
        TextButton(onClick = { denied = false }) { Text("Cancel") }
        Button(onClick = {
            denied = false
            openSystem(context, systemActivity(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"))))
        }) { Text("Open settings") }
    }) {
        Text("Daily Reminders needs access to list your calendars and update the reminders it adds.")
    }
    if (disconnect || accountChange != null) {
        fun dismissChange() { disconnect = false; accountChange = null }
        ReminderDialog(if (disconnect) "Disconnect calendar?" else "Change calendar?", onDismiss = ::dismissChange, footer = {
            TextButton(onClick = ::dismissChange) { Text("Cancel") }
            Button(onClick = { save(accountChange) }) { Text(if (disconnect) "Disconnect" else "Change") }
        }) {
            Text("Daily Reminders will remove its upcoming events from ${selectedLabel?.title ?: "the old calendar"}. Past events stay there.")
            accountChange?.let { target ->
                val next = labels.getOrNull(choices.indexOfFirst(target::isSameCalendar)) ?: target.displayLabel()
                Text("Switch to", style = MaterialTheme.typography.labelLarge)
                CalendarLabelText(next)
            }
            CalendarActionError(actionError)
        }
    }
}

@Composable
private fun CalendarActionError(message: String?) {
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun CalendarLabelText(label: CalendarLabel, modifier: Modifier = Modifier, connected: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label.title, style = MaterialTheme.typography.titleSmall)
        label.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (connected) Text("Connected", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun CalendarSettingRow(label: CalendarLabel, connected: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CalendarLabelText(label, Modifier.weight(1f), connected)
        if (!connected) ReminderIcon(ReminderGlyph.NEXT)
    }
}
