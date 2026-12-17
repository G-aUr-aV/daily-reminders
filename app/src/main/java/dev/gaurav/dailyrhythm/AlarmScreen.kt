package dev.gaurav.dailyrhythm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import kotlin.math.roundToInt

@Composable
internal fun AlarmScreen(display: AlarmDisplay, onAction: (String) -> Unit, onSnooze: (Instant) -> Unit) {
    var showSnoozes by rememberSaveable(display.token) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    if (showSnoozes) {
        val backToAlarm = { showSnoozes = false }
        BackHandler(onBack = backToAlarm)
        QuietRoute("Snooze alarm", backToAlarm, alarmActive = false, onAlarm = {}, largeHeader = true,
            supporting = display.time, footer = {
                OutlinedButton(onClick = backToAlarm, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Back to alarm")
                }
            }) {
            SnoozeOptions(onSnooze)
        }
        return
    }
    val safeInsets = WindowInsets.safeDrawing.union(WindowInsets.safeGestures.only(WindowInsetsSides.Bottom))
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)
            .windowInsetsPadding(safeInsets), contentAlignment = Alignment.TopCenter) {
            val viewportHeight = maxHeight
            val fontScale = LocalDensity.current.fontScale
            val compactText = fontScale > 1.35f && (maxWidth < 360.dp || maxHeight < 600.dp)
            val illustrated = maxHeight >= 720.dp && maxWidth >= 352.dp && fontScale <= 1.15f &&
                LocalLayoutDirection.current == LayoutDirection.Ltr
            val gutter = if (compactText) 16.dp else 24.dp
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight).padding(bottom = if (compactText) 8.dp else 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (illustrated) Arrangement.SpaceBetween
                    else Arrangement.spacedBy(if (compactText) 8.dp else 30.dp, Alignment.CenterVertically)) {
                if (illustrated) RingingHeader(display.time)
                Column(Modifier.padding(horizontal = gutter), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!illustrated) {
                        if (!compactText) {
                            ReminderIcon(ReminderGlyph.ALARM, Modifier.size(32.dp))
                            Text("Ringing alarm", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        }
                        Text(display.time, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = if (compactText) 40.sp else 56.sp,
                                lineHeight = if (compactText) 48.sp else 64.sp,
                                fontFeatureSettings = "tnum"))
                    }
                    Text(display.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() })
                    if (!compactText) {
                        AlarmDetails(display)
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = gutter)
                    .padding(top = if (illustrated) 18.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compactText) 8.dp else 14.dp)) {
                    if (display.canComplete) AlarmDoneButton { onAction("done") }
                    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow) {
                        Column(Modifier.padding(if (compactText) 8.dp else 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!compactText) Text("Snooze", style = MaterialTheme.typography.titleMedium)
                            QuickAlarmSnoozes(onAction = onAction)
                            TextButton(
                                onClick = { showSnoozes = true },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("More snooze options") }
                        }
                    }
                    SlideToStop { onAction("stop") }
                }
                if (compactText) Box(Modifier.padding(horizontal = gutter)) { AlarmDetails(display) }
            }
        }
    }
}

/** Keep a clear, readable time while the local illustration loads. No animation on the lock screen. */
@Composable
private fun RingingHeader(time: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        SceneArt(Modifier.fillMaxWidth().aspectRatio(16f / 9f), fraction = .85f)
        Column(Modifier.align(Alignment.CenterStart).padding(start = 22.dp, bottom = 30.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReminderIcon(ReminderGlyph.ALARM, Modifier.size(19.dp))
                Text("Ringing alarm", style = MaterialTheme.typography.labelLarge)
            }
            Text(time, style = MaterialTheme.typography.displayMedium.copy(
                fontSize = if (this@BoxWithConstraints.maxWidth < 400.dp || time.length > 8) 36.sp else 45.sp, fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
private fun AlarmDetails(display: AlarmDisplay) {
    if (display.category == null && display.steps.isEmpty() && display.queued == 0) return
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        display.category?.let { CategoryLabel(it) }
        display.steps.forEach { Text(it, color = color, textAlign = TextAlign.Center) }
        if (display.queued > 0) Text(
            if (display.queued == 1) "1 more alarm" else "${display.queued} more alarms",
            color = color, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun AlarmDoneButton(enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
        Text("Done")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAlarmSnoozes(enabled: Boolean = true, onAction: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 260.dp || LocalDensity.current.fontScale > 1.35f
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (stacked) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(5, 10).forEach { minutes ->
                FilledTonalButton(enabled = enabled, onClick = { onAction("snooze$minutes") },
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("Snooze $minutes min", textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun SlideToStop(onStop: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(3.dp)) {
            val thumb = 46.dp
            val maxOffset = with(density) { (maxWidth - thumb).coerceAtLeast(0.dp).toPx() }
            var offset by remember { mutableFloatStateOf(0f) }
            val dragState = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(0f, maxOffset) }
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .drawBehind {
                    if (offset > 0f) {
                        val previewWidth = (thumb.toPx() + offset).coerceAtMost(size.width)
                        drawRoundRect(
                            color = colors.primary.copy(alpha = .12f),
                            topLeft = Offset(if (rtl) size.width - previewWidth else 0f, 0f),
                            size = Size(previewWidth, size.height),
                            cornerRadius = CornerRadius(15.dp.toPx())
                        )
                    }
                }
                .draggable(dragState, Orientation.Horizontal, reverseDirection = rtl, onDragStopped = {
                    val confirmed = maxOffset > 0 && offset >= maxOffset * .84f
                    offset = 0f
                    if (confirmed) onStop()
                })
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.Spacebar)) {
                        onStop()
                        true
                    } else false
                }
                .focusable()
                .semantics {
                    role = Role.Button
                    contentDescription = "Slide to stop"
                    onClick("Stop alarm") { onStop(); true }
                }) {
                Text("Slide to stop", Modifier.align(Alignment.Center).padding(horizontal = thumb + 8.dp, vertical = 8.dp)
                    .clearAndSetSemantics {},
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium)
                Surface(Modifier.align(Alignment.CenterStart).offset { IntOffset(offset.roundToInt(), 0) }.size(thumb),
                    shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
                    Box(contentAlignment = Alignment.Center) {
                        ReminderIcon(if (rtl) ReminderGlyph.PREVIOUS else ReminderGlyph.NEXT)
                    }
                }
            }
        }
    }
}
