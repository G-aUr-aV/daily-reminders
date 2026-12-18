package dev.gaurav.dailyrhythm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderEditorScreen(
    initial: PlanVersion?, editing: Boolean, newDay: LocalDate, initialReminder: GentleConfig, bridge: LiveReminders, alarmActive: Boolean,
    onAlarm: () -> Unit, onDismiss: () -> Unit, onArchive: (() -> Unit)?, onDelete: (() -> Unit)?, onRestore: (() -> Unit)?,
    onAndroidSound: (() -> Unit)?, initialCalendar: CalendarSharing,
    onSaveCalendar: (Boolean, Instant) -> Unit, onSave: (PlanVersion, GentleConfig, Boolean, CalendarSharing) -> Unit,
    inlineTitle: String? = null, inlineTime: LocalTime? = null, now: () -> ZonedDateTime = ZonedDateTime::now,
    previewNow: ZonedDateTime = now(), archived: Boolean = initial?.archived == true, onClone: (() -> Unit)? = null,
    notificationChannelId: String? = null
) {
    val today = previewNow.toLocalDate()
    val startingTitle = inlineTitle ?: initial?.title.orEmpty()
    val startingTime = (inlineTime ?: initial?.time)?.toString().orEmpty()
    val initialRepeat = initial?.rule?.kind ?: RepeatKind.ONCE
    val initialDate = rememberSaveable { (initial?.from?.coerceAtLeast(today) ?: newDay).toString() }
    val initialOnce = rememberSaveable { (initial?.rule?.oneDate ?: newDay).toString() }
    val initialWeekdays = initial?.rule?.weekdays?.sortedBy { it.value }?.joinToString(",") { it.value.toString() }.orEmpty()
    val initialMonths = (initial?.rule?.monthDays?.sorted()?.map(Int::toString).orEmpty() +
        if (initial?.rule?.lastDay == true) listOf("last") else emptyList()).joinToString(",")
    val initialContent = initial?.content.orEmpty().ifEmpty { listOf("") }
    val initialTarget = initial?.target ?: 1
    var title by rememberSaveable { mutableStateOf(startingTitle) }
    var category by rememberSaveable { mutableStateOf(initial?.category) }
    val initialSteps = initial?.checklist.orEmpty().ifEmpty { listOf("") }
    var steps by rememberSaveable { mutableStateOf(ArrayList(initialSteps)) }
    var note by rememberSaveable { mutableStateOf(initial?.note.orEmpty()) }
    var format by rememberSaveable { mutableStateOf(ReminderFormat.from(initial)) }
    val kind = if (format == ReminderFormat.READING) ItemKind.RITUAL else ItemKind.ROUTINE
    var confirmFormat by rememberSaveable { mutableStateOf(false) }
    var repeat by rememberSaveable { mutableStateOf(initialRepeat) }
    var time by rememberSaveable { mutableStateOf(startingTime) }
    var effective by rememberSaveable { mutableStateOf(initialDate) }
    var oneDate by rememberSaveable { mutableStateOf(initialOnce) }
    var weekdays by rememberSaveable { mutableStateOf(initialWeekdays) }
    var monthly by rememberSaveable { mutableStateOf(initialMonths) }
    var missing by rememberSaveable { mutableStateOf(initial?.rule?.missing) }
    var content by rememberSaveable { mutableStateOf(ArrayList(initialContent)) }
    var target by rememberSaveable { mutableIntStateOf(initialTarget) }
    var reminder by rememberSaveable(stateSaver = gentleDraftSaver) { mutableStateOf(initialReminder) }
    var syncCalendar by rememberSaveable { mutableStateOf(initialCalendar.enabled) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    val channel = rememberNotificationChannel(notificationChannelId)
    var sound by rememberSaveable { mutableStateOf(false) }
    var importingSound by remember { mutableStateOf(false) }
    var repeatMenu by remember { mutableStateOf(false) }
    var alertMenu by remember { mutableStateOf(false) }
    var durationMenu by rememberSaveable { mutableStateOf(false) }
    var duration by rememberSaveable { mutableIntStateOf(initial?.durationMinutes ?: 15) }
    var timePicker by rememberSaveable { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf(false) }
    val editorState = rememberSaveableStateHolder()
    var typeSchedule by rememberSaveable { mutableStateOf(false) }
    val pickDay = LocalPickDay.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun closeKeyboard() {
        focus.clearFocus()
        keyboard?.hide()
    }
    val reminderChanged = title != startingTitle ||
        format != ReminderFormat.from(initial) || steps != initialSteps || note != initial?.note.orEmpty() ||
        repeat != initialRepeat ||
        time != startingTime || effective != initialDate || oneDate != initialOnce ||
        weekdays != initialWeekdays || monthly != initialMonths || missing != initial?.rule?.missing ||
        category != initial?.category ||
        content != initialContent || target != initialTarget || reminder != initialReminder || duration != (initial?.durationMinutes ?: 15)

    val dirty = reminderChanged || syncCalendar != initialCalendar.enabled

    val losesSteps = format != ReminderFormat.CHECKLIST && steps.any(String::isNotBlank)
    val losesPassages = format != ReminderFormat.READING && content.any(String::isNotBlank)
    fun save(confirmed: Boolean = false) {
        try {
            require(title.isNotBlank()) { "Give the reminder a title." }
            val saveNow = now()
            if (editing && !reminderChanged && syncCalendar != initialCalendar.enabled) {
                onSaveCalendar(syncCalendar, saveNow.toInstant())
                return
            }
            val chosenTime = time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
            val requestedDay = if (repeat == RepeatKind.ONCE) LocalDate.parse(oneDate) else null
            val saveDay = requestedDay?.let { if (editing) it else oneTimeDateFor(it, chosenTime, saveNow) }
            val days = weekdays.split(',').mapNotNull(String::toIntOrNull).map(DayOfWeek::of).toSet()
            val dates = monthly.split(',').filter(String::isNotBlank)
            val rule = when (repeat) {
                RepeatKind.WEEKDAYS -> RepeatRule(repeat, weekdays = days)
                RepeatKind.MONTHLY -> RepeatRule(repeat, monthDays = dates.mapNotNull(String::toIntOrNull).toSet(), lastDay = "last" in dates, missing = missing)
                RepeatKind.ONCE -> RepeatRule(repeat, oneDate = saveDay)
                else -> RepeatRule(repeat)
            }
            val from = if (!editing && saveDay != null) saveDay else LocalDate.parse(effective)
            require(from >= saveNow.toLocalDate()) { "Choose today or a future start date." }
            val version = PlanVersion(from, title.trim(), note, kind, chosenTime, rule,
                archived = initial?.archived ?: false, content = if (kind == ItemKind.RITUAL) content.filter(String::isNotBlank) else emptyList(),
                target = if (kind == ItemKind.RITUAL) target else 1,
                gentleEnabled = initial?.gentleEnabled ?: false, durationMinutes = duration, category = category,
                checklist = when {
                    format != ReminderFormat.CHECKLIST -> emptyList()
                    steps == initialSteps && !initial?.checklist.isNullOrEmpty() -> steps
                    else -> checklistValues(steps)
                })
            ReminderDraft.validate(version, reminder)
            if (!confirmed && (losesSteps || losesPassages)) {
                confirmFormat = true
                return
            }
            onSave(version, reminder, saveDay != requestedDay, initialCalendar.withEnabled(syncCalendar, saveNow.toInstant()))
        } catch (e: IllegalArgumentException) {
            error = e.message ?: "Check the reminder details."
        } catch (_: Exception) {
            error = "Couldn’t save. Try again."
        }
    }
    androidx.activity.compose.BackHandler(enabled = dirty) { discard = true }
    val chosenTime = time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
    val requestedDay = if (repeat == RepeatKind.ONCE) LocalDate.parse(oneDate) else null
    val date = requestedDay?.let {
        if (editing) it else oneTimeDateFor(it, chosenTime, previewNow)
    }
    val scheduleDay = date ?: LocalDate.parse(effective)
    if (!timePicker && !manage) editorState.SaveableStateProvider("editor") {
        QuietRoute(if (!editing) "New reminder" else "Edit reminder", { if (dirty) discard = true else onDismiss() },
            alarmActive, onAlarm, largeHeader = false, footer = {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite })
                }
                Button(onClick = { closeKeyboard(); save() }, enabled = !importingSound, shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                    Text(when {
                        importingSound -> "Importing sound…"
                        editing -> "Save changes"
                        else -> "Create reminder"
                    })
                }
            }) {
            val colors = MaterialTheme.colorScheme
            val tones = LocalEdition.current.inks(LocalNight.current)
            OutlinedTextField(title, { title = it.take(128); error = null }, label = { Text("Title") },
                placeholder = { Text("e.g. Take a walk", style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.35f) null else ({
                    ReminderEmblem(title, category, kind == ItemKind.RITUAL, format == ReminderFormat.CHECKLIST)
                }),
                maxLines = 4, shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 26.sp, lineHeight = 34.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerLow, unfocusedContainerColor = colors.surfaceContainerLow,
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent),
                modifier = Modifier.fillMaxWidth())
            AgendaPanel {
                EditorTimeCard(chosenTime, scheduleDay, reminder.enabled,
                    onType = if (date != null) ({ closeKeyboard(); typeSchedule = true }) else null,
                    onClick = { closeKeyboard(); timePicker = true })
                EditorOption("Repeat", repeatLabel(repeat), grouped = true, symbol = R.drawable.ic_reminder_calendar_range, tint = tones.secondary) { closeKeyboard(); repeatMenu = true }
                if (repeat == RepeatKind.WEEKDAYS) {
                    val chosen = weekdays.split(',').mapNotNull(String::toIntOrNull).toSet()
                    FlowRow(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DayOfWeek.entries.forEach { day ->
                            FilterChip(selected = day.value in chosen, onClick = {
                                weekdays = (if (day.value in chosen) chosen - day.value else chosen + day.value).sorted().joinToString(",")
                            }, label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault())) })
                        }
                    }
                }
                if (repeat == RepeatKind.MONTHLY) {
                    val chosen = monthly.split(',').filter(String::isNotBlank).toSet()
                    FlowRow(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ((1..31).map(Int::toString) + "last").forEach { token ->
                            FilterChip(selected = token in chosen, onClick = {
                                monthly = (if (token in chosen) chosen - token else chosen + token).joinToString(",")
                            }, modifier = Modifier.widthIn(min = 48.dp), label = { Text(if (token == "last") "Last day" else token) })
                        }
                    }
                    if (chosen.any { (it.toIntOrNull() ?: 0) >= 29 }) {
                        Text("For shorter months", Modifier.padding(horizontal = 14.dp),
                            style = MaterialTheme.typography.titleSmall)
                        FlowRow(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MissingDate.entries.forEach { value ->
                                FilterChip(selected = missing == value, onClick = { missing = value },
                                    label = { Text(if (value == MissingDate.SKIP) "Skip" else "Use last day") })
                            }
                        }
                    }
                }
                AgendaPanelDivider()
                EditorOption("Alert", EditorAlert.from(reminder).label, grouped = true, symbol = R.drawable.ic_reminder_alarm, tint = tones.rose) { closeKeyboard(); alertMenu = true }
                if (reminder.enabled) {
                    AgendaPanelDivider()
                    val label = if (reminder.ringing) reminder.alarmLabel
                        else channel?.currentSoundLabel() ?: reminder.notificationLabel
                    EditorOption(if (reminder.ringing) "Sound & vibration" else "Notification sound", label,
                        enabled = !importingSound, grouped = true, symbol = R.drawable.ic_reminder_music, tint = tones.primary) {
                        closeKeyboard(); sound = true
                    }
                }
                if (chosenTime != null) {
                    AgendaPanelDivider()
                    EditorOption("Duration", "$duration min", grouped = true, symbol = R.drawable.ic_reminder_timer, tint = tones.success) {
                        closeKeyboard()
                        durationMenu = true
                    }
                }
            }
            FormatSelector(format) { next ->
                closeKeyboard()
                format = next
                error = null
            }
            when (format) {
                ReminderFormat.CHECKLIST -> AgendaPanel {
                    ChecklistEditor(steps) { steps = ArrayList(it); error = null }
                }
                ReminderFormat.READING -> AgendaPanel {
                    ReadingEditor(content, target, onRounds = { target = it }, onChange = {
                        content = ArrayList(it)
                        error = null
                    })
                }
                ReminderFormat.SIMPLE -> Unit
            }
            AgendaPanel {
                SettingsSwitch("Sync to calendar", when {
                    !syncCalendar && editing && initialCalendar.enabled -> "Removes upcoming events. Past events stay on your calendar."
                    !syncCalendar -> "This reminder stays off your calendar."
                    !initialCalendar.enabled -> "Sync resumes with the next scheduled time."
                    else -> "Uses the calendar you connect in Settings."
                }, syncCalendar) { syncCalendar = it }
            }
            AgendaPanel {
                EditorOption("More settings", "Category, note and timing", expanded = more, grouped = true) {
                    if (more) closeKeyboard()
                    more = !more
                }
                AnimatedVisibility(more, enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()) {
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Category", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf(null) + ReminderCategory.entries).forEach { option ->
                                FilterChip(selected = category == option, onClick = { category = option },
                                    label = { Text(option?.label ?: "None") })
                            }
                        }
                        OutlinedTextField(note, { note = it.take(1024); error = null },
                            label = { Text("Note") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                            shape = MaterialTheme.shapes.small)
                        if (repeat != RepeatKind.ONCE || editing) {
                            val start = LocalDate.parse(effective)
                            EditorButton("Starts", shortDate(start)) { pickDay(start) { effective = it.toString() } }
                        }
                        if (reminder.enabled && !reminder.ringing) {
                            SettingsSwitch("Exact timing", when {
                                !reminder.precise -> "Android may delay this notification to save battery."
                                !bridge.exactAllowed() -> "Allow Alarms & reminders in Android settings or this notification won’t be scheduled."
                                else -> "Request delivery at the scheduled time, even when the phone is idle."
                            }, reminder.precise) { reminder = reminder.copy(precise = it) }
                        }
                    }
                }
            }
            if (onArchive != null || onRestore != null || onDelete != null || onClone != null) {
                TextButton(onClick = { closeKeyboard(); manage = true },
                    modifier = Modifier.align(Alignment.Start).heightIn(min = 48.dp)) {
                    Text("Manage reminder")
                }
            }
        }
    }
    if (manage && initial != null) {
        ManageReminder(initial, archived, initialReminder, alarmActive, onAlarm, { manage = false }, onArchive, onDelete, onRestore, onClone)
    }
    if (repeatMenu) {
        val common = listOf(RepeatKind.ONCE, RepeatKind.DAILY, RepeatKind.WEEKDAYS, RepeatKind.MONTHLY)
        ChoiceSheet("Repeat", repeat, (common + DayType.entries.map { it.repeat }).map { ReminderChoice(it, repeatLabel(it)) },
            onDismiss = { repeatMenu = false }, onPick = { repeat = it; repeatMenu = false; error = null }, groupBreak = common.size)
    }
    if (alertMenu) ChoiceSheet("Alert", EditorAlert.from(reminder),
        EditorAlert.entries.map { ReminderChoice(it, it.label, it.help) }, onDismiss = { alertMenu = false }, onPick = { mode ->
            reminder = when (mode) {
                EditorAlert.OFF -> reminder.copy(enabled = false)
                EditorAlert.NOTIFICATION -> reminder.copy(enabled = true, ringing = false, precise = reminder.precise && !reminder.ringing)
                EditorAlert.RINGING, EditorAlert.FULL_SCREEN -> reminder.copy(enabled = true, ringing = true, precise = true,
                    fullScreen = mode == EditorAlert.FULL_SCREEN)
            }
            alertMenu = false
            error = null
            if (reminder.enabled && chosenTime == null) timePicker = true
        })
    if (sound && reminder.enabled) {
        val suggestion = soundSuggestion(title, category, format, reminder.ringing)
        if (reminder.ringing) {
            AlarmSoundDialog(reminder, bridge, suggestion,
                onImporting = { importingSound = it }, dismiss = { sound = false }) {
                reminder = it
                error = null
                sound = false
            }
        } else if (channel != null && onAndroidSound != null) {
            AndroidToneDialog(channel, suggestion, onAndroidSound) { sound = false }
        } else {
            PickBundledSound(false, reminder.notificationTone, suggestion, { sound = false }) {
                reminder = reminder.copy(notificationTone = it)
                sound = false
                error = null
            }
        }
    }
    if (durationMenu) DurationDialog(duration, { durationMenu = false }) { duration = it; durationMenu = false }
    if (typeSchedule) QuickScheduleDialog(onDismiss = { typeSchedule = false }) { scheduled ->
        time = scheduled.toLocalTime().toString()
        oneDate = scheduled.toLocalDate().toString()
        if (!editing) effective = oneDate
        error = null
        typeSchedule = false
    }
    if (timePicker) ReminderTimePicker(
        initial = chosenTime ?: previewNow.toLocalTime().plusMinutes(5),
        onDismiss = { timePicker = false },
        day = requestedDay ?: scheduleDay,
        rollElapsed = !editing && repeat == RepeatKind.ONCE,
        now = now,
        onChangeDay = {
            closeKeyboard()
            pickDay(scheduleDay, isSelectable = { it >= today }, unavailableMessage = "Choose today or a future date.") { day ->
                if (date != null) oneDate = day.toString() else effective = day.toString()
                error = null
            }
        },
        alarmActive = alarmActive,
        onAlarm = onAlarm,
        onAnytime = { reminder = reminder.copy(enabled = false); time = ""; error = null; timePicker = false },
        onTime = { chosen ->
            time = chosen.toString()
            error = null
            timePicker = false
        }
    )
    if (confirmFormat) ReminderDialog("Save as ${format.label.lowercase()}?", { confirmFormat = false }, footer = {
        TextButton(onClick = { confirmFormat = false }) { Text("Keep editing") }
        Button(onClick = { confirmFormat = false; save(confirmed = true) }) { Text("Save anyway") }
    }) {
        val omitted = listOfNotNull("checklist steps".takeIf { losesSteps }, "reading passages".takeIf { losesPassages })
        Text("This will leave out your ${omitted.joinToString(" and ")}. Switch back to keep them.")
    }
    if (discard) ReminderDialog("Discard changes?", onDismiss = { discard = false }, footer = {
        TextButton(onClick = { discard = false }) { Text("Keep editing") }
        TextButton(onClick = onDismiss) { Text("Discard") }
    }) {}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingEditor(
    passages: List<String>, rounds: Int, onRounds: (Int) -> Unit, onChange: (List<String>) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var focusNew by remember { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Rounds", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleMedium)
            Surface(shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onRounds(rounds - 1) }, enabled = rounds > 1,
                        modifier = Modifier.semantics { contentDescription = "Fewer rounds" }) { Text("−") }
                    Text("$rounds", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { onRounds(rounds + 1) }, enabled = rounds < 10,
                        modifier = Modifier.semantics { contentDescription = "More rounds" }) { Text("+") }
                }
            }
        }
        passages.forEachIndexed { index, text ->
            val focus = remember { FocusRequester() }
            if (index == passages.lastIndex && focusNew) LaunchedEffect(index) {
                focus.requestFocus()
                focusNew = false
            }
            OutlinedTextField(text, { value ->
                onChange(passages.toMutableList().apply { this[index] = value })
            }, label = { Text("Passage ${index + 1}") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                minLines = 2, maxLines = 8, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.background,
                    focusedContainerColor = colors.background, unfocusedBorderColor = colors.outlineVariant),
                trailingIcon = if (passages.size > 1) {{
                    IconButton(onClick = {
                        if (text.isBlank()) onChange(passages.toMutableList().apply { removeAt(index) })
                        else removing = index
                    }, modifier = Modifier.semantics { contentDescription = "Remove passage ${index + 1}" }) {
                        Text("×", style = MaterialTheme.typography.titleLarge)
                    }
                }} else null,
                isError = text.length > 4096,
                supportingText = if (text.length > 4096) {{ Text("Use up to 4,096 characters per passage.") }} else null)
        }
        TextButton(onClick = {
            onChange(passages + "")
            focusNew = true
        }, enabled = passages.size < 64, modifier = Modifier.heightIn(min = 48.dp)) {
            ReminderIcon(ReminderGlyph.ADD, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add passage")
        }
    }
    removing?.let { index ->
        ReminderDialog("Remove passage ${index + 1}?", onDismiss = { removing = null }, footer = {
            TextButton(onClick = { removing = null }) { Text("Cancel") }
            TextButton(onClick = {
                onChange(passages.toMutableList().apply { removeAt(index) })
                removing = null
            }) { Text("Remove") }
        }) { Text(passages[index], maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
    }
}

private fun repeatLabel(kind: RepeatKind) = when (kind) {
    RepeatKind.ONCE -> "Once"
    RepeatKind.DAILY -> "Every day"
    RepeatKind.WEEKDAYS -> "Selected days"
    RepeatKind.MONTHLY -> "Monthly"
    else -> DayType.entries.first { it.repeat == kind }.label
}

@Composable
private fun ManageReminder(
    version: PlanVersion, archived: Boolean, reminder: GentleConfig, alarmActive: Boolean, onAlarm: () -> Unit,
    onBack: () -> Unit, onArchive: (() -> Unit)?, onDelete: (() -> Unit)?, onRestore: (() -> Unit)?, onClone: (() -> Unit)?
) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    QuietRoute(if (archived) "Archived reminder" else "Manage reminder", onBack, alarmActive, onAlarm,
        largeHeader = true, supporting = version.title, footer = onRestore?.let { restore ->
            {
                Button(onClick = restore, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Restore reminder") }
            }
        }) {
        EditorGroup(if (archived) "Last schedule" else "Schedule", framed = false) {
            Text(dayLabel(version.rule.oneDate ?: version.from))
            val rule = if (version.rule.kind == RepeatKind.ONCE) repeatLabel(RepeatKind.ONCE) else ReminderDraft.repeat(version.rule)
            val time = if (version.time == null) "Anytime" else clockLabel(version.time)
            Text(listOf(time, rule,
                EditorAlert.from(reminder).label).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
        if (onClone != null) LabeledRow("Clone reminder", "Create an editable copy", onClone)
        if (onArchive != null) LabeledRow("Archive reminder", "Stop future appearances. Restore it later.", onArchive)
        if (onDelete != null) LabeledRow("Delete reminder", if (archived) "Keep past activity in History" else
            "Remove the reminder and upcoming alerts.", onDelete)
    }
}

@Composable
private fun EditorTimeCard(
    time: LocalTime?, date: LocalDate, alertEnabled: Boolean, onType: (() -> Unit)?, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.primaryContainer)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = if (onType == null) 14.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Date and time", style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                Text(if (time != null) clockLabel(time) else if (alertEnabled) "Choose time" else "Anytime",
                    style = MaterialTheme.typography.displaySmall, color = colors.onPrimaryContainer)
                Text(dayLabel(date), style = MaterialTheme.typography.bodyLarge)
            }
            ReminderIcon(ReminderGlyph.NEXT, Modifier.size(20.dp))
        }
        if (onType != null) TextButton(onClick = onType, modifier = Modifier.padding(start = 6.dp)) {
            Text("Type date and time")
        }
    }
}
