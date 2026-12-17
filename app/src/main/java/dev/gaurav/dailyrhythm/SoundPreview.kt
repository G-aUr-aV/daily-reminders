package dev.gaurav.dailyrhythm

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.Closeable

/** A sheet owns at most one player and one lease on a saved song. Preview never edits a draft. */
internal class SoundPreview(private val context: Context, private val problem: (String) -> Unit) : Closeable {
    private val handler = Handler(Looper.getMainLooper())
    private var player: LocalAudio? = null
    private var pin: Closeable? = null
    var playing by mutableStateOf<String?>(null)
        private set

    fun position() = player?.position()

    fun toggle(key: String, notification: Boolean) {
        val stop = playing == key
        close()
        if (stop) return
        if (RingingService.snapshot() != null) {
            problem("Finish the ringing alarm before previewing a sound.")
            return
        }
        try {
            pin = PrivateSounds.pin(key)
            val next = LocalAudio(context, problem, ::close,
                canPlay = { RingingService.snapshot() == null }, notificationPreview = notification)
            player = next
            playing = key
            handler.postDelayed({ close() }, 30_000)
            next.play(key, false)
        } catch (_: Exception) {
            close()
            problem("Couldn’t preview this sound.")
        }
    }

    override fun close() {
        handler.removeCallbacksAndMessages(null)
        playing = null
        player?.close()
        player = null
        pin?.close()
        pin = null
    }
}

@Composable
internal fun rememberSoundPreview(problem: (String) -> Unit): SoundPreview {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val report by rememberUpdatedState(problem)
    val preview = remember(context) { SoundPreview(context) { report(it) } }
    DisposableEffect(preview, lifecycle) {
        val listener = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) preview.close() }
        lifecycle.addObserver(listener)
        onDispose {
            lifecycle.removeObserver(listener)
            preview.close()
        }
    }
    return preview
}

@Composable
private fun SoundProgress(preview: SoundPreview, clip: SoundClip?, color: Color) {
    val resources = LocalContext.current.resources
    val levels = remember(clip) {
        if (clip == null) null else {
            val name = resources.getResourceEntryName(clip.resource)
            resources.openRawResource(R.raw.sound_levels).bufferedReader().useLines { lines ->
                lines.firstOrNull { it.startsWith("$name ") }?.substringAfter(' ')
            }
        }
    }
    val playback by produceState(0 to 0, preview, clip) {
        while (true) {
            preview.position()?.let { value = it }
            delay(65)
        }
    }
    val (ms, duration) = playback
    val progress = (ms.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.weight(1f).height(18.dp)) {
            if (levels == null) {
                drawRect(color.copy(alpha=.24f), Offset(0f,center.y), Size(size.width,2.dp.toPx()))
                drawRect(color, Offset(0f,center.y), Size(size.width*progress,2.dp.toPx()))
            } else {
                val spacing = size.width / levels.length
                levels.forEachIndexed { i, bar ->
                    val height = size.height * (.15f + .09f * bar.digitToInt())
                    drawRoundRect(if (i < levels.length * progress) color else color.copy(alpha=.35f),
                        Offset(i * spacing, (size.height - height)/2), Size(spacing * .67f, height), CornerRadius(spacing / 2))
                }
            }
        }
        if (clip !is NotificationTone) {
            Text("0:${(ms / 1000).toString().padStart(2, '0')}",
                style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
}

private fun DrawScope.transportIcon(playing: Boolean, tint: Color) {
    if (playing) drawRoundRect(tint, Offset(size.width*.16f, size.height*.16f), size*.68f, CornerRadius(2.dp.toPx()))
    else drawPath(Path().apply {
        moveTo(size.width*.24f, size.height*.1f)
        lineTo(size.width*.9f, size.height*.5f)
        lineTo(size.width*.24f, size.height*.9f)
        close()
    }, tint)
}

/** Reuse the colors of related reminder icons. The radio button always denotes selection. */
@Composable
private fun SoundClip?.playColor(): Color {
    val inks = LocalEdition.current.inks(LocalNight.current)
    return when (this) {
        BuiltInAlarm.WIND_CHIMES, BuiltInAlarm.MOONLIGHT, BuiltInAlarm.GOLDEN_HOUR,
        NotificationTone.BOOKMARK, NotificationTone.HUSH -> inks.secondary
        BuiltInAlarm.ORCHARD, BuiltInAlarm.LIFT_OFF, BuiltInAlarm.BANYAN,
        NotificationTone.ORBIT, NotificationTone.WREN, NotificationTone.PEBBLE -> inks.success
        BuiltInAlarm.TIDE_POOL, BuiltInAlarm.COAST_ROAD, BuiltInAlarm.SNOW_GLOBE,
        NotificationTone.DEW, NotificationTone.RENDEZVOUS -> inks.contrast
        BuiltInAlarm.BUTTERCUP, BuiltInAlarm.LAST_CALL, BuiltInAlarm.SIGNAL,
        NotificationTone.BENTO, NotificationTone.BLOOM, NotificationTone.KNOCK -> inks.rose
        else -> inks.primary
    }
}

@Composable
internal fun SoundRow(
    title: String, key: String, selected: Boolean, preview: SoundPreview, enabled: Boolean,
    modifier: Modifier = Modifier, clip: SoundClip? = null, choose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val playing = preview.playing == key
    val accent = clip.playColor()
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).clip(MaterialTheme.shapes.medium)
        .background(if (selected) colors.primary.copy(alpha = .10f) else Color.Transparent)
        .padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { preview.toggle(key, clip is NotificationTone) }, enabled = enabled,
            modifier = Modifier.size(48.dp).semantics {
                contentDescription = if (playing) "Stop preview of $title" else "Preview $title"
            }) {
            val fill = if (playing) accent else accent.copy(alpha = .12f)
            Box(Modifier.size(38.dp).background(fill, CircleShape),
                contentAlignment = Alignment.Center) {
                val ink = if (playing) colors.onPrimary else accent
                Canvas(Modifier.size(21.dp)) { transportIcon(playing, ink) }
            }
        }
        Row(Modifier.weight(1f).heightIn(min = 64.dp)
            .selectable(selected, enabled, Role.RadioButton, choose).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (playing) SoundProgress(preview, clip, accent)
                else clip?.let { Text(it.description, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant) }
            }
            RadioButton(selected, onClick = null, enabled = enabled)
        }
    }
}

@Composable
internal fun SoundChoices(clips: List<SoundClip>, selected: String, preview: SoundPreview,
                          suggestion: SoundClip?, enabled: Boolean = true, choose: (String) -> Unit) {
    // Keep the order fixed as the user compares tracks, even after a selection.
    val first = rememberSaveable { selected }
    val sorted = remember(clips, first, suggestion) {
        clips.sortedBy { when (it.key) { suggestion?.key -> 0; first -> 1; else -> 2 } }
    }
    sorted.forEachIndexed { index, clip ->
        if (index == 0 && suggestion != null) {
            Text("Suggested for this reminder", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
        }
        SoundRow(clip.title, clip.key, selected == clip.key, preview, enabled, clip = clip) {
            preview.close()
            choose(clip.key)
        }
        if (index == 0 && suggestion != null) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
