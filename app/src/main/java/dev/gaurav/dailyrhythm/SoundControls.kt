package dev.gaurav.dailyrhythm

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AlarmSoundDialog(
    initial: GentleConfig, bridge: LiveReminders, suggestion: SoundClip?,
    onImporting: (Boolean) -> Unit, dismiss: () -> Unit, save: (GentleConfig) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by rememberSaveable(stateSaver = gentleDraftSaver) { mutableStateOf(initial) }
    var personal by rememberSaveable { mutableStateOf(BuiltInAlarm.find(initial.sound) == null) }
    var library by remember { mutableStateOf<List<LibrarySound>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }
    var deletingSound by remember { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = importing || deletingSound
    var notice by rememberSaveable { mutableStateOf<String?>(null) }

    fun problem(message: String) {
        runCatching { bridge.audioHealth("device-tones", "DEVICE_TONE_HEALTH", message) }
        notice = message
    }
    val preview = rememberSoundPreview(::problem)
    fun choose(key: String, title: String) {
        preview.close()
        config = config.copy(sound = key, toneTitle = title)
        notice = null
    }
    fun importSelection(uri: Uri, fromTonePicker: Boolean) {
        if (busy) return
        preview.close()
        notice = null
        importing = true
        onImporting(true)
        scope.launch {
            try {
                val (id, entries) = withContext(Dispatchers.IO) {
                    val selected = PrivateSounds(context).import(uri, fromTonePicker)
                    selected to SoundLibrary(context).entries()
                }
                library = entries
                choose("private:$id", entries.firstOrNull { it.id == id }?.name ?: "Imported sound")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                problem(if (error is SoundAccessException) {
                    if (fromTonePicker) "Android couldn’t share this tone. For a downloaded song, use Import audio file."
                    else "Android couldn’t read this file. Try selecting it from Downloads or Music."
                } else error.message ?: "Couldn’t open this sound.")
            } finally {
                importing = false
                onImporting(false)
            }
        }
    }

    LaunchedEffect(personal) {
        if (personal) library = withContext(Dispatchers.IO) { runCatching { SoundLibrary(context).entries() }.getOrDefault(emptyList()) }
    }
    DisposableEffect(Unit) { onDispose { onImporting(false) } }
    val tones = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = selectedAlarmUri(result.data)
            if (uri == null) {
                problem("The phone picker returned no sound. For a downloaded song, use Import audio file.")
            } else importSelection(uri, fromTonePicker = true)
        }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = selectedAudioFileUri(result.data)
            if (uri == null) problem("The file picker returned no audio file. Choose one song.")
            else importSelection(uri, fromTonePicker = false)
        }
    }

    fun browseTones() {
        preview.close()
        val intent = systemActivity(context, Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
        if (intent == null) {
            problem("The phone’s tone picker is unavailable. You can import an audio file.")
        } else runCatching { tones.launch(intent) }.onFailure {
            problem("The phone’s tone picker couldn’t open. You can import an audio file.")
        }
    }
    fun browseAudio() {
        preview.close()
        notice = null
        val request = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        runCatching {
            try {
                files.launch(request)
            } catch (_: ActivityNotFoundException) {
                files.launch(Intent(request).setAction(Intent.ACTION_GET_CONTENT))
            }
        }.onFailure { problem("Android couldn’t open a file picker.") }
    }

    ReminderDialog("Alarm sound", onDismiss = { if (!busy) dismiss() }, footer = {
        SoundFooter(config.alarmLabel, preview, !busy, notice) { save(config) }
    }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Vibrate", Modifier.weight(1f))
            Switch(config.vibrate, onCheckedChange = { config = config.copy(vibrate = it) },
                modifier = Modifier.semantics { contentDescription = "Vibrate" })
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Built-in", "My audio").forEachIndexed { index, title ->
                val own = index == 1
                SegmentedButton(selected = personal == own, enabled = !busy,
                    shape = SegmentedButtonDefaults.itemShape(index, 2), onClick = {
                        preview.close()
                        notice = null
                        personal = own
                    }) { Text(title) }
            }
        }
        if (!personal) {
            SoundChoices(BuiltInAlarm.entries, config.sound, preview, suggestion) { choose(it, "") }
            return@ReminderDialog
        }
        LabeledRow("Import audio file", if (importing) "Importing…" else null, onClick = if (busy) null else ::browseAudio)
        LabeledRow("Phone tones", onClick = if (busy) null else ::browseTones)
        if (config.sound.startsWith("tone:")) {
            SoundRow(config.alarmLabel, config.sound, true, preview, enabled = !busy) { preview.close() }
        }
        if (library.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Saved sounds", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            library.forEach { sound ->
                val key = "private:${sound.id}"
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SoundRow(sound.name, key, config.sound == key, preview, enabled = !busy, modifier = Modifier.weight(1f)) {
                        choose(key, sound.name)
                    }
                    TextButton(enabled = !busy && config.sound != key && initial.sound != key,
                        onClick = { preview.close(); deleteId = sound.id },
                        modifier = Modifier.semantics { contentDescription = "Delete ${sound.name}" }) { Text("Delete") }
                }
            }
        }
    }
    library.firstOrNull { it.id == deleteId }?.let { sound ->
        ReminderDialog("Delete saved sound?", onDismiss = { deleteId = null }, footer = {
            TextButton(onClick = { deleteId = null }) { Text("Cancel") }
            Button(onClick = {
                deleteId = null
                notice = null
                deletingSound = true
                onImporting(true)
                val selected = setOf(config.sound, initial.sound)
                scope.launch {
                    try {
                        library = withContext(Dispatchers.IO) {
                            val sounds = SoundLibrary(context)
                            sounds.remove(sound.id, selected)
                            sounds.entries()
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        notice = error.message ?: "Couldn’t delete this sound."
                    } finally {
                        deletingSound = false
                        onImporting(false)
                    }
                }
            }) { Text("Delete") }
        }) { Text(sound.name) }
    }
}

internal fun selectedAlarmUri(intent: Intent?): Uri? {
    if (intent == null) return null
    @Suppress("DEPRECATION")
    val tone = runCatching { intent.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) }.getOrNull()
    val clip = intent.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
    return listOfNotNull(tone, intent.data, clip).firstOrNull { it.scheme in setOf("content", "android.resource") }
}

internal fun selectedAudioFileUri(intent: Intent?): Uri? {
    val clip = intent?.clipData
    if (clip != null && clip.itemCount != 1) return null
    return (intent?.data ?: clip?.getItemAt(0)?.uri)?.takeIf { it.scheme == "content" }
}
