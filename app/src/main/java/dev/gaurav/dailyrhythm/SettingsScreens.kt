package dev.gaurav.dailyrhythm

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun SettingsHome(
    appearance: Appearance, alertsPaused: Boolean, dayType: DayType, onOpen: (SettingsCategory) -> Unit
) {
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val edition = LocalEdition.current
    val tones = edition.inks(LocalNight.current)
    val showSymbol = LocalDensity.current.fontScale < 1.5f
    Surface(onClick = { onOpen(SettingsCategory.APPEARANCE) }, shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            SceneArt(Modifier.fillMaxWidth().aspectRatio(2.3f), miniature = true)
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleLarge)
                    Text("${edition.label} · ${appearance.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SymbolDisc(R.drawable.ic_reminder_palette, tones.primary)
            }
        }
    }
    AgendaPanel {
        SettingsRow("Alerts & sounds", if (alertsPaused) "Alerts paused" else "Alerts on", grouped = true,
            leading = { if (showSymbol) SymbolDisc(R.drawable.ic_reminder_alarm, tones.rose) }) {
            onOpen(SettingsCategory.ALERTS)
        }
        AgendaPanelDivider()
        SettingsRow("Schedule & calendar", dayType.label, grouped = true,
            leading = { if (showSymbol) SymbolDisc(R.drawable.ic_reminder_calendar_range, tones.secondary) }) {
            onOpen(SettingsCategory.SCHEDULE)
        }
        AgendaPanelDivider()
        SettingsRow("Data & backup", "On this device", grouped = true,
            leading = { if (showSymbol) SymbolDisc(R.drawable.ic_reminder_database, tones.success) }) {
            onOpen(SettingsCategory.BACKUP)
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = { showAbout = true }) { Text("About Daily Reminders") }
    }
    if (showAbout) AboutReminders { showAbout = false }
}

@Composable
private fun AboutReminders(onClose: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val license = when (selected) {
        "Outfit" -> R.raw.outfit_license
        "Lucide" -> R.raw.lucide_license
        else -> null
    }
    val back = { if (license == null) onClose() else selected = null }
    key(license) {
        ReminderDialog(selected ?: "Daily Reminders", onDismiss = back, footer = {
            TextButton(onClick = back) { Text(if (license == null) "Close" else "Back") }
        }) {
            if (license == null) {
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("The illustrated themes are stored on this device. Artwork created with OpenAI image generation.")
                SettingsRow("Outfit", "Typeface · SIL Open Font License") { selected = "Outfit" }
                SettingsRow("Lucide", "Icons · ISC and MIT licenses") { selected = "Lucide" }
            } else {
                val copy = remember(license) {
                    context.resources.openRawResource(license).bufferedReader().use { it.readText() }
                }
                Text(copy, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun AlertSettings(
    preferences: Preferences, planner: FlexiblePlanner, bridge: LiveReminders,
    notificationsAllowed: Boolean, exactAllowed: Boolean, storageRevision: Long,
    mutate: (() -> Unit) -> Boolean
) {
    val context = LocalContext.current
    val manager = context.getSystemService(android.app.NotificationManager::class.java)
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showDelivery by rememberSaveable { mutableStateOf(false) }
    var showSnooze by rememberSaveable { mutableStateOf(false) }
    val selectedSnooze = preferences.get(SNOOZE_PREFERENCE)
    val currentSnooze = if (selectedSnooze == ASK_SNOOZE) ASK_SNOOZE else preferredSnooze(preferences).toString()
    val snoozeOptions = listOf("5" to "5 minutes", "10" to "10 minutes", ASK_SNOOZE to "Choose each time")
    val showTitles = remember(storageRevision) { AlarmTitlePrivacy.showOnLockScreen(preferences) }
    AgendaPanel {
        val paused = preferences.get(RhythmStore.REMINDERS_KEY) == "false"
        SettingsSwitch("Pause alerts", if (paused) "On" else "Off", checked = paused) { pause ->
            mutate { RhythmStore(preferences).remindersEnabled = !pause }
        }
        AgendaPanelDivider()
        SettingsRow("Default snooze", snoozeOptions.firstOrNull { it.first == currentSnooze }?.second
            ?: "${preferredSnooze(preferences)} minutes", grouped = true) { showSnooze = true }
        AgendaPanelDivider()
        SettingsSwitch("Show alarm names on lock screen", "Notes and checklist steps stay private.", showTitles) { enabled ->
            AlarmTitlePrivacy.setShowOnLockScreen(preferences, enabled)
        }
    }
    NewSoundDefaults(preferences, mutate)
    Text("Android access", Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    AgendaPanel {
        SettingsRow("Notifications", if (notificationsAllowed) "Allowed in Android" else "Permission needed",
            grouped = true) {
            openSystem(context, notificationSettingsIntent(context, null))
        }
        AgendaPanelDivider()
        val deliveryNeedsSetup = !exactAllowed || Build.VERSION.SDK_INT >= 34 && !manager.canUseFullScreenIntent()
        SettingsRow("Android alarm permissions",
            if (deliveryNeedsSetup) "Setup needed" else "Exact alarms, display access and battery",
            grouped = true) {
            showDelivery = true
        }
        AgendaPanelDivider()
        SettingsRow("Alarm diagnostics", "Setup and delivery history", grouped = true) { showDiagnostics = true }
    }
    if (showSnooze) ReminderDialog("Default snooze", onDismiss = { showSnooze = false }, footer = {
        Button(onClick = { showSnooze = false }) { Text("Done") }
    }) {
        Column(Modifier.selectableGroup()) {
            snoozeOptions.forEach { (value, label) ->
                SettingsRow(label, selection = currentSnooze == value) {
                    mutate { preferences.put(SNOOZE_PREFERENCE, value) }
                }
            }
        }
    }
    if (showDelivery) ReminderDialog("Alarm access", onDismiss = { showDelivery = false }, footer = {
        TextButton(onClick = { showDelivery = false }) { Text("Done") }
    }) {
        if (Build.VERSION.SDK_INT >= 31) {
            SettingsRow("Exact alarms", if (exactAllowed) "Allowed" else "Permission needed") { openAlarmAccess(context) }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            SettingsRow("Lock-screen alarms", if (manager.canUseFullScreenIntent()) "Allowed" else "Permission needed") {
                openSystem(context, alarmAccessIntent(context, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT))
            }
        }
        AlarmOverlayAccessRow()
        val power = context.getSystemService(android.os.PowerManager::class.java)
        SettingsRow("Battery optimization",
            if (power.isIgnoringBatteryOptimizations(context.packageName)) "Unrestricted" else "Managed by Android") {
            openSystem(context, systemActivity(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
        }
    }
    if (showDiagnostics) AlarmDiagnosticsDialog(bridge, planner, onDismiss = { showDiagnostics = false })
}

@Composable
internal fun ScheduleSettings(
    planner: FlexiblePlanner, localToday: LocalDate, revision: Int, mutate: (() -> Unit) -> Boolean
) {
    val pickDay = LocalPickDay.current
    var officePattern by rememberSaveable { mutableStateOf(false) }
    var overrideDate by rememberSaveable { mutableStateOf<String?>(null) }
    val dayType = planner.dayType(localToday)
    AgendaPanel {
        Box(Modifier.padding(horizontal = 18.dp)) { LabeledRow("Day type", dayType.label) }
        AgendaPanelDivider()
        SettingsRow("Usual office days", "Edit weekly pattern", grouped = true) { officePattern = true }
        AgendaPanelDivider()
        SettingsRow("Day-type overrides", "Choose dates", grouped = true) {
            val eligible: (LocalDate) -> Boolean = { it >= localToday && it.dayOfWeek.value <= DayOfWeek.FRIDAY.value }
            val firstWeekday = generateSequence(localToday) { it.plusDays(1) }.first(eligible)
            pickDay(firstWeekday, isSelectable = eligible, unavailableMessage = "Choose today or a future weekday.") {
                overrideDate = it.toString()
            }
        }
    }
    CalendarSettings(revision)
    if (officePattern) OfficePatternDialog(planner, onDismiss = { officePattern = false },
        onSave = { days -> if (mutate { planner.editOffice(days) }) officePattern = false })
    overrideDate?.let { rawDate ->
        val start = LocalDate.parse(rawDate)
        OfficeExceptionDialog(start, onDismiss = { overrideDate = null },
            onSave = { end, choice, reason ->
                if (mutate { planner.changeOffice(start, end, choice, reason, weekdaysOnly = true) }) overrideDate = null
            },
            onUndo = if (planner.state.officeChanges[start].orEmpty().isEmpty()) null else {
                { if (mutate { planner.undoOffice(start) }) overrideDate = null }
            })
    }
}

@Composable
private fun OfficePatternDialog(planner: FlexiblePlanner, onDismiss: () -> Unit, onSave: (Set<DayOfWeek>) -> Unit) {
    var selectedDays by rememberSaveable {
        val days = planner.state.office.filter { it.from <= LocalDate.now() }.maxByOrNull { it.from }?.weekdays.orEmpty()
        mutableStateOf(days.map(DayOfWeek::getValue).toIntArray())
    }
    ReminderDialog("Usual office days", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(onClick = { onSave(selectedDays.map(DayOfWeek::of).toSet()) }) { Text("Save weekdays") }
    }) {
        Text("Choose the weekdays you work at the office.")
        DayOfWeek.entries.forEach { day ->
            val selectable = day.value <= DayOfWeek.FRIDAY.value
            val checked = selectable && day.value in selectedDays
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = selectable, role = Role.Checkbox, onValueChange = {
                selectedDays = if (it) selectedDays + day.value else selectedDays.filter { value -> value != day.value }.toIntArray()
            }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Checkbox(checked, onCheckedChange = null, enabled = selectable)
                Text(day.getDisplayName(TextStyle.FULL, Locale.getDefault()))
            }
        }
    }
}

@Composable
private fun OfficeExceptionDialog(date: LocalDate, onDismiss: () -> Unit,
                                  onSave: (LocalDate, OfficeChoice, String) -> Unit, onUndo: (() -> Unit)?) {
    var choice by rememberSaveable(date) { mutableStateOf(OfficeChoice.OFF) }
    var endDate by rememberSaveable(date) { mutableStateOf(date.toString()) }
    val end = LocalDate.parse(endDate)
    var reason by rememberSaveable { mutableStateOf("") }
    val pickDay = LocalPickDay.current
    val valid = end >= date && end <= date.plusDays(365)
    val count = if (valid) (date.toEpochDay()..end.toEpochDay()).count { LocalDate.ofEpochDay(it).dayOfWeek.value <= 5 } else 0
    ReminderDialog("Day-type override", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(enabled = valid && count > 0, onClick = { onSave(end, choice, reason) }) { Text("Apply") }
    }) {
        Text("Temporarily change which routines appear on these weekdays.")
        val choices = listOf(OfficeChoice.ON to "At the office", OfficeChoice.OFF to "Work from home",
            OfficeChoice.LEAVE to "Leave", OfficeChoice.USUAL to "Use usual day")
        for ((value, label) in choices) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(choice == value,
                onClick = { choice = value }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioButton(choice == value, onClick = null)
                Text(label)
            }
        }
        LabeledRow("From", shortDate(date))
        EditorButton("Through", shortDate(end), Modifier.fillMaxWidth(), showChevron = true) {
            pickDay(end, isSelectable = { it >= date && it <= date.plusDays(365) },
                unavailableMessage = "Choose an end date within a year of the start.") { endDate = it.toString() }
        }
        OutlinedTextField(reason, { reason = it.take(256) }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth())
        Text(if (!valid) "Choose an end date within a year of the start."
            else if (count == 1) "Applies to 1 weekday" else "Applies to $count weekdays",
            style = MaterialTheme.typography.bodySmall)
        onUndo?.let { TextButton(onClick = it) { Text("Restore usual schedule") } }
    }
}

@Composable
internal fun SettingsRow(title: String, supporting: String? = null, selection: Boolean? = null,
                         enabled: Boolean = true, grouped: Boolean = false, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val action = if (selection == null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    else Modifier.selectable(selected = selection, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = if (grouped) 72.dp else 56.dp).then(action)
        .padding(horizontal = if (grouped) 18.dp else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        leading?.invoke()
        SettingsRowLabel(title, supporting, Modifier.weight(1f))
        when {
            selection != null && grouped -> {
                val tint = when {
                    !enabled -> colors.onSurfaceVariant
                    selection -> colors.tertiary
                    else -> colors.primary
                }
                CompositionLocalProvider(LocalContentColor provides tint) {
                    ReminderIcon(if (selection) ReminderGlyph.COMPLETE else ReminderGlyph.PENDING, Modifier.size(24.dp))
                }
            }
            selection != null -> RadioButton(selected = selection, onClick = null, enabled = enabled)
            else -> CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                ReminderIcon(ReminderGlyph.NEXT, Modifier.size(if (grouped) 20.dp else 24.dp))
            }
        }
    }
    if (!grouped) HorizontalDivider(color = colors.outlineVariant)
}

@Composable
internal fun SettingsSwitch(title: String, supporting: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).toggleable(value = checked, role = Role.Switch,
        onValueChange = onChange).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsRowLabel(title, supporting, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsRowLabel(title: String, supporting: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        supporting?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
