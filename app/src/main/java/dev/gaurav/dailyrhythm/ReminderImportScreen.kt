package dev.gaurav.dailyrhythm

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object OpenBackupDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}

internal class ReminderImportSession : ViewModel() {
    var source by mutableStateOf<ReminderImport?>(null)
    var preview by mutableStateOf<ReminderImport.Preview?>(null)
    var selected by mutableStateOf(emptySet<String>())
    var includeAlarms by mutableStateOf(false)
    var added by mutableStateOf<List<ReminderImport.Row>?>(null)
    var fileName by mutableStateOf("")
}

@Composable
internal fun ReminderImportScreen(
    alarmActive: Boolean, onAlarm: () -> Unit, onBack: () -> Unit, onToday: () -> Unit
) {
    val context = LocalContext.current
    val preferences = remember { Preferences(context) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val session: ReminderImportSession = viewModel()
    var launched by rememberSaveable { mutableStateOf(false) }
    var document by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pickedTime by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedZone by rememberSaveable { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(OpenBackupDocument) { file ->
        if (file == null) {
            if (document == null) onBack()
        } else {
            pickedTime = Instant.now().toString()
            pickedZone = ZoneId.systemDefault().id
            session.fileName = "Encrypted backup"
            document = file
            password = ""
            message = null
        }
    }
    val chooseFile = {
        try {
            picker.launch(arrayOf("application/octet-stream", "application/gzip", "*/*"))
        } catch (_: ActivityNotFoundException) {
            message = "Couldn’t open Android’s file picker."
        }
    }
    LaunchedEffect(Unit) {
        if (!launched) {
            launched = true
            chooseFile()
        }
    }
    LaunchedEffect(document) {
        val file = document ?: return@LaunchedEffect
        session.fileName = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0)?.take(150) else null }
            }.getOrNull() ?: "Encrypted backup"
        }
    }

    fun unlock(file: Uri, pickedAt: Instant) {
        if (busy || password.length < 8) return
        val secret = password.toCharArray()
        keyboard?.hide()
        password = ""
        busy = true
        message = null
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val (source, preview) = withContext(Dispatchers.IO) {
                    val source = requireNotNull(context.contentResolver.openInputStream(file)).use { stream ->
                        LocalBackup.read(context, stream, secret).use { it.remindersForImport() }
                    }
                    val preview = source.preview(requireNotNull(preferences.planSnapshot()), pickedAt,
                        Instant.now(), ZoneId.systemDefault())
                    source to preview
                }
                session.source = source
                session.preview = preview
                session.selected = preview.rows.filterNot { it.moveToTomorrow }.mapTo(hashSetOf()) { it.item.id }
                document = null
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message = "Couldn’t open this backup. Check the password or choose another file."
            } finally {
                secret.fill('\u0000')
                busy = false
            }
        }
    }

    fun add(preview: ReminderImport.Preview) {
        val reviewed = preview.rows.filter { it.item.id in session.selected }
        if (reviewed.isEmpty()) return
        message = null
        try {
            val latest = preferences.importReminders(requireNotNull(session.source),
                Instant.parse(requireNotNull(pickedTime)), reviewed, includeAlarms = session.includeAlarms)
            val selected = latest.rows.filter { it.item.id in session.selected }
            if (selected.associateBy { it.item.id } == reviewed.associateBy { it.item.id }) {
                session.added = selected
                session.preview = latest
                if (session.includeAlarms && selected.any { it.alarm != null }) {
                    runCatching { LiveReminders(context).sync() }.onFailure {
                        message = "Reminders saved. Check alarm scheduling in Settings → Alerts & sounds."
                    }
                }
                runCatching { CalendarSync.publishSoon(context) }
            } else {
                val previouslyMoved = reviewed.filter { it.moveToTomorrow }.mapTo(hashSetOf()) { it.item.id }
                session.selected = selected.filter { !it.moveToTomorrow || it.item.id in previouslyMoved }
                    .mapTo(hashSetOf()) { it.item.id }
                session.preview = latest
                message = "Some reminders have changed. Review the updated dates and selection."
            }
        } catch (_: Exception) {
            message = "Couldn’t add these reminders. Try again."
        }
    }

    val preview = session.preview
    val added = session.added
    val todayCount = added?.count { it.firstDay == preview?.today } ?: 0
    val file = document
    val pickedAt = pickedTime?.let(Instant::parse)
    key(added != null) {
        QuietRoute("Import reminders", onBack, alarmActive, onAlarm, largeHeader = true, footer = {
            if (file == null) message?.let {
                Box(Modifier.padding(bottom = 8.dp)) { ImportStatus(it, error = true) }
            }
            val label = when {
                added != null -> if (todayCount > 0) "View Today" else "Done"
                preview == null -> "Choose backup"
                preview.rows.isEmpty() -> "Done"
                session.selected.isEmpty() -> "Add reminders"
                else -> "Add ${session.selected.size} reminder${if (session.selected.size == 1) "" else "s"}"
            }
            Button(
                onClick = {
                    when {
                        added != null -> if (todayCount > 0) onToday() else onBack()
                        preview == null -> chooseFile()
                        preview.rows.isEmpty() -> onBack()
                        else -> add(preview)
                    }
                },
                enabled = !busy && (preview == null || added != null || preview.rows.isEmpty() || session.selected.isNotEmpty()),
                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
            ) { Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }) {
            when {
                added != null -> {
                    ImportStatus("${added.size} reminder${if (added.size == 1) "" else "s"} added")
                    if (todayCount > 0) Text(if (todayCount == 1) "1 starts today." else "$todayCount start today.")
                    if (session.includeAlarms && added.any { it.alarm != null }) {
                        Text("Check alarm permissions in Settings → Alerts & sounds.")
                    }
                    if (preview != null) ImportRows(added, preview.today, session.includeAlarms)
                }
                preview != null -> {
                    val chosenAt = pickedAt?.atZone(pickedZone?.let(ZoneId::of) ?: ZoneId.systemDefault())
                    val source = if (chosenAt == null) session.fileName else
                        "${session.fileName} · Chosen at ${clockLabel(chosenAt.toLocalTime())}"
                    Text(source, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (preview.rows.isEmpty()) ImportStatus("No reminders to add")
                    if (preview.rows.any { it.alarm != null }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                            value = session.includeAlarms, role = Role.Checkbox,
                            onValueChange = { session.includeAlarms = it }).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Checkbox(checked = session.includeAlarms, onCheckedChange = null)
                            Text("Include alarms with built-in sounds", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    ImportRows(preview.rows, preview.today, session.includeAlarms, session.selected) { id, checked ->
                        session.selected = if (checked) session.selected + id else session.selected - id
                    }
                    if (preview.skipped.isNotEmpty()) SkippedReminders(preview.skipped)
                }
                else -> {
                    Text("Choose an encrypted Daily Reminders backup from your phone or Drive.")
                    AgendaPanel {
                        ImportGuideRow("Review first", "Choose the reminders you want to add.")
                        AgendaPanelDivider()
                        ImportGuideRow("Keep your existing reminders", "Import leaves your other reminders intact.")
                    }
                }
            }
        }
    }

    if (file != null && pickedAt != null) {
        ReminderDialog("Unlock backup", onBack, footer = {
            TextButton(onClick = onBack) { Text("Cancel") }
            Button(onClick = { unlock(file, pickedAt) }, enabled = !busy && password.length >= 8) { Text("Review reminders") }
        }) {
            if (session.fileName.isNotBlank()) Text(session.fileName, style = MaterialTheme.typography.labelLarge)
            Text("Enter the password you used to save this backup.")
            OutlinedTextField(password, { password = it.take(128); message = null },
                label = { Text("Backup password") }, visualTransformation = PasswordVisualTransformation(),
                enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = message != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { unlock(file, pickedAt) }))
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Checking backup…", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall)
            }
            message?.let {
                ImportStatus(it, error = true)
                TextButton(onClick = chooseFile) { Text("Choose another file") }
            }
        }
    }
}

@Composable
private fun ImportGuideRow(title: String, detail: String) {
    Column(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ImportStatus(text: String, error: Boolean = false) {
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = if (error) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleLarge,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ImportRows(
    rows: List<ReminderImport.Row>, today: LocalDate, includeAlarms: Boolean, selected: Set<String> = emptySet(),
    onSelect: ((String, Boolean) -> Unit)? = null
) {
    rows.groupBy { it.firstDay }.forEach { (day, group) ->
        val dateLabel = when (day) {
            today -> "Today · ${shortDate(today)}"
            today.plusDays(1) -> "Tomorrow · ${shortDate(day)}"
            null -> "Waiting for a matching day"
            else -> dayLabel(day)
        }
        Text(dateLabel, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        AgendaPanel {
            group.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val id = row.item.id
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    .then(if (onSelect == null) Modifier else Modifier.toggleable(
                        value = id in selected, role = Role.Checkbox, onValueChange = { onSelect(id, it) }))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (onSelect != null) Checkbox(checked = id in selected, onCheckedChange = null)
                    Column(Modifier.weight(1f)) {
                        Text(row.version.title, style = MaterialTheme.typography.titleSmall)
                        val detail = when {
                            row.moveToTomorrow && onSelect != null -> "Move to tomorrow"
                            row.version.rule.kind == RepeatKind.ONCE -> "Once"
                            else -> ReminderDraft.repeat(row.version.rule)
                        }
                        Text("${clockLabel(row.version.time)} · $detail", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (includeAlarms && row.alarm != null) {
                            val mode = if (row.alarm.fullScreen) "Full-screen alarm" else "Ringing alarm"
                            Text("$mode · ${requireNotNull(BuiltInAlarm.find(row.alarm.sound)).title}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkippedReminders(rows: List<ReminderImport.Skipped>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded },
        modifier = Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }) {
        Text(if (expanded) "Hide skipped reminders" else "Skipped reminders (${rows.size})")
    }
    if (expanded) AgendaPanel {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(row.title, style = MaterialTheme.typography.titleSmall)
                Text(row.reason, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
