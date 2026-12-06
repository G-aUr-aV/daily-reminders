package dev.gaurav.dailyrhythm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Brush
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
internal fun AlarmScreen(display: AlarmDisplay, onAction: (String) -> Unit, onSnooze: (Instant) -> Unit,
                         pureBlack: Boolean = false) {
    AgendaTheme(dark = true, pureBlack = pureBlack) {
        RingingAlarmContent(display, onAction, onSnooze, pureBlack)
    }
}

@Composable
private fun RingingAlarmContent(display: AlarmDisplay, onAction: (String) -> Unit, onSnooze: (Instant) -> Unit,
                               pureBlack: Boolean) {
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
        val background = Brush.verticalGradient(
            0f to if (pureBlack) colors.background else colors.primaryContainer,
            .62f to colors.background
        )
        BoxWithConstraints(Modifier.fillMaxSize().background(background)
            .windowInsetsPadding(safeInsets), contentAlignment = Alignment.TopCenter) {
            val viewportHeight = maxHeight
            val compactText = LocalDensity.current.fontScale > 1.35f && (maxWidth < 360.dp || maxHeight < 600.dp)
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight).padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!compactText) {
                        Surface(Modifier.size(48.dp), shape = CircleShape, color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer) {
                            Box(contentAlignment = Alignment.Center) { ReminderIcon(ReminderGlyph.ALARM, Modifier.size(24.dp)) }
                        }
                        Text("Ringing alarm", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                    Text(display.time, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = if (compactText) 40.sp else 60.sp, fontFeatureSettings = "tnum"))
                    Text(display.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() })
                    if (!compactText) AlarmDetails(display)
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (display.canComplete) AlarmDoneButton { onAction("done") }
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceContainerLow, border = BorderStroke(1.dp, colors.outlineVariant)) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!compactText) Text("Snooze", style = MaterialTheme.typography.titleMedium)
                            QuickAlarmSnoozes(onAction = onAction)
                            TextButton(onClick = { showSnoozes = true }) { Text("More snooze options") }
                        }
                    }
                    SlideToStop { onAction("stop") }
                }
                if (compactText) AlarmDetails(display)
            }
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
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
        ReminderIcon(ReminderGlyph.COMPLETE)
        Spacer(Modifier.width(8.dp))
        Text("Done")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAlarmSnoozes(enabled: Boolean = true, onAction: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 260.dp || LocalDensity.current.fontScale > 1.35f
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (stacked) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(5, 10).forEach { minutes ->
                FilledTonalButton(enabled = enabled, onClick = { onAction("snooze$minutes") },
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
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(5.dp)) {
            val thumb = 52.dp
            val maxOffset = with(density) { (maxWidth - thumb).coerceAtLeast(0.dp).toPx() }
            var offset by remember { mutableFloatStateOf(0f) }
            val dragState = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(0f, maxOffset) }
            Box(Modifier.fillMaxWidth().heightIn(min = 58.dp)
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
                Text("Slide to stop", Modifier.align(Alignment.CenterStart).padding(start = thumb + 12.dp, end = 8.dp)
                    .clearAndSetSemantics {},
                    style = MaterialTheme.typography.titleMedium)
                Surface(Modifier.align(Alignment.CenterStart).offset { IntOffset(offset.roundToInt(), 0) }.size(thumb),
                    shape = CircleShape, color = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary) {
                    Box(contentAlignment = Alignment.Center) { ReminderIcon(ReminderGlyph.NEXT) }
                }
            }
        }
    }
}
