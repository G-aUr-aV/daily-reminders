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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CalendarSettings(revision: Int, onNotice: (String) -> Unit) {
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

    CalendarSettingRow(CalendarLabel("Calendar sync", selectedLabel?.title ?: "Off"), onClick = {
        actionError = null
        show = true
    })
    if (show) ReminderDialog("Calendar sync", onDismiss = { show = false }, footer = {
        TextButton(onClick = { show = false }) { Text("Close") }
        Button(onClick = ::choose) { Text(if (selected == null) "Choose calendar" else "Change calendar") }
    }) {
        if (selectedLabel == null) {
            Text("Choose a calendar on this phone to sync reminder titles, times and outcomes.")
        } else {
            CalendarLabelText(selectedLabel)
            val status = if (allowed) sync.status() else "Calendar permission needed"
            if (!status.isNullOrBlank()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Repeating reminders appear up to 30 days ahead. Make changes in Daily Reminders.")
            if (allowed) {
                LabeledRow("Sync now", onClick = {
                    runCatching {
                        sync.request()
                        CalendarSync.publishSoon(context)
                    }.onSuccess {
                        show = false
                        onNotice("Calendar sync requested.")
                    }.onFailure { actionError = "Couldn’t request calendar sync. Try again." }
                })
                LabeledRow("Disconnect", onClick = { actionError = null; show = false; disconnect = true })
            }
        }
        CalendarActionError(actionError)
    }
    if (pick) ReminderDialog("Choose calendar", onDismiss = { pick = false }, footer = {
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
