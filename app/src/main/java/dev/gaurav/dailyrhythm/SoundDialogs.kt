package dev.gaurav.dailyrhythm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val GentleConfig.alarmLabel: String
    get() = BuiltInAlarm.find(sound)?.title ?: toneTitle.ifBlank { "Saved sound" }

internal val GentleConfig.notificationLabel: String
    get() = NotificationTone.find(notificationTone)?.title ?: "Phone default"

@Composable
internal fun SoundFooter(
    label: String, preview: SoundPreview, enabled: Boolean = true, problem: String? = null, done: () -> Unit
) {
    problem?.let { Text(it, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (preview.playing != null) {
            // Keep a stop control in reach even if the playing row has scrolled out of view.
            Box(Modifier.weight(1f)) {
                TextButton(onClick = preview::close) { Text("Stop preview") }
            }
        } else {
            // Long filenames are shown in full beside their controls in My audio.
            val summary = if (label.length > 24) "My audio" else label
            Text("Selected · $summary", Modifier.weight(1f).padding(start = 6.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        }
        Button(onClick = done, enabled = enabled) { Text("Done") }
    }
}

@Composable
internal fun NewSoundDefaults(preferences: Preferences, mutate: (() -> Unit) -> Boolean) {
    val config = SoundDefaults.forNew(preferences, enabled = true)
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    Text("Sounds for new reminders", style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
    AgendaPanel {
        SettingsRow("Alarm music", config.alarmLabel, grouped = true) { editing = SoundDefaults.ALARM }
        AgendaPanelDivider()
        SettingsRow("Notification sound", config.notificationLabel, grouped = true) { editing = SoundDefaults.NOTIFICATION }
    }
    editing?.let { setting ->
        val alarm = setting == SoundDefaults.ALARM
        PickBundledSound(alarm, if (alarm) config.sound else config.notificationTone, null, { editing = null }) {
            if (preferences.get(setting) == it || mutate { preferences.put(setting, it) }) editing = null
        }
    }
}

/** A draft or a default for future channels. Existing channels use AndroidToneDialog. */
@Composable
internal fun PickBundledSound(alarm: Boolean, initial: String, suggestion: SoundClip?,
                              dismiss: () -> Unit, save: (String) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(initial) }
    var problem by remember { mutableStateOf<String?>(null) }
    val preview = rememberSoundPreview { problem = it }
    val clips: List<SoundClip> = if (alarm) BuiltInAlarm.entries else NotificationTone.entries
    val label = clips.firstOrNull { it.key == selected }?.title ?: "Phone default"
    ReminderDialog(if (alarm) "Alarm music" else "Notification sound", dismiss, footer = {
        SoundFooter(label, preview, problem = problem) { save(selected) }
    }) {
        if (!alarm) {
            val system = selected == NotificationTone.SYSTEM
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(system, role = Role.RadioButton) {
                    preview.close()
                    problem = null
                    selected = NotificationTone.SYSTEM
                }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Phone default", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                RadioButton(system, onClick = null)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        SoundChoices(clips, selected, preview, suggestion) {
            problem = null
            selected = it
        }
    }
}

@Composable
internal fun rememberNotificationChannel(id: String?): NotificationChannel? {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun current() = id?.let { context.getSystemService(NotificationManager::class.java).getNotificationChannel(it) }
    var channel by remember(id) { mutableStateOf(current()) }
    DisposableEffect(id, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) channel = current() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return channel
}

@Composable
internal fun NotificationChannel.currentSoundLabel(): String {
    val context = LocalContext.current
    soundLabel(context)?.let { return it }
    val uri = sound ?: return "Silent"
    val title by produceState<String?>(null, uri) {
        value = withContext(Dispatchers.IO) { DeviceTones(context).currentTitle(uri) }
    }
    return title?.removePrefix("Daily Reminders - ") ?: "Android settings"
}

@Composable
internal fun AndroidToneDialog(channel: NotificationChannel, suggestion: SoundClip?,
                              openSettings: () -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val preview = rememberSoundPreview { failure = it }
    val clip = NotificationTone.find(selected)
    fun save(tone: NotificationTone, destination: Uri?) {
        exporting = true
        failure = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (destination != null) tone.writeTo(context, destination)
                    else if (Build.VERSION.SDK_INT >= 29) tone.saveToNotifications(context)
                    else error("Select a file location first.")
                }
                saved = tone.key
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure = "Couldn’t save the tone. Check storage and try again."
            } finally {
                exporting = false
            }
        }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null && clip != null) save(clip, uri)
    }
    ReminderDialog("Notification sound", { if (!exporting) dismiss() }, footer = {
        if (failure != null) Text(requireNotNull(failure), color = MaterialTheme.colorScheme.error)
        if (clip != null && saved == selected) {
            Text("Saved ${clip.filename}. In Android settings, tap Sound and choose it.",
                style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = dismiss, enabled = !exporting) { Text("Close") }
        if (clip != null && saved != selected) {
            Button(enabled = !exporting, onClick = {
                preview.close()
                if (Build.VERSION.SDK_INT >= 29) save(clip, null)
                else runCatching { files.launch(clip.filename) }.onFailure { failure = "File picker unavailable." }
            }) { Text(if (exporting) "Saving…" else "Save to phone") }
        } else {
            Button(onClick = { preview.close(); openSettings() }) { Text("Android settings") }
        }
    }) {
        Text("Current · ${channel.currentSoundLabel()}", style = MaterialTheme.typography.titleMedium)
        Text("Android controls this reminder’s sound. To use a tone below, save it to Notifications and choose it in Android settings.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SoundChoices(NotificationTone.entries, selected, preview, suggestion, enabled = !exporting) {
            failure = null
            selected = it
        }
    }
}
