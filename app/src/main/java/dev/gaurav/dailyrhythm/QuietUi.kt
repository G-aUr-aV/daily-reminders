package dev.gaurav.dailyrhythm

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable internal fun clockLabel(time: LocalTime?): String {
    if(time == null) return "Anytime"
    val format = if(DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(format))
}
internal fun dayLabel(date:LocalDate):String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))

internal enum class ReminderGlyph(val resource: Int) {
    ALARM(R.drawable.ic_reminder_alarm),
    LIST(R.drawable.ic_reminder_list),
    HISTORY(R.drawable.ic_reminder_history),
    SETTINGS(R.drawable.ic_reminder_settings),
    BACK(R.drawable.ic_reminder_back),
    ADD(R.drawable.ic_reminder_add),
    NEXT(R.drawable.ic_reminder_next),
    MORE(R.drawable.ic_reminder_more),
    EXPAND(R.drawable.ic_reminder_expand),
    PREVIOUS(R.drawable.ic_reminder_previous),
    DRAG(R.drawable.ic_reminder_drag),
    PENDING(R.drawable.ic_reminder_pending),
    COMPLETE(R.drawable.ic_reminder_complete)
}

@Composable
internal fun ReminderIcon(glyph: ReminderGlyph, modifier: Modifier = Modifier) {
    Icon(androidx.compose.ui.res.painterResource(glyph.resource), contentDescription = null, modifier = modifier)
}

@Composable internal fun QuietHeading(text:String, supporting:String?=null) {
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(text,style=MaterialTheme.typography.headlineLarge,modifier=Modifier.semantics { heading() })
        supporting?.let {Text(it,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    }
}

@Composable
internal fun AgendaPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun AgendaPanelDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun LoadError(message: String) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Text(message)
        }
    }
}

/** Keep actions pinned when space permits. In a short window give the entire form
 * one scroll range so the header and actions cannot leave a zero-height body. */
@Composable
internal fun ScrollableForm(
    modifier: Modifier, fillBody: Boolean = false,
    arrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.(body: Modifier) -> Unit
) {
    BoxWithConstraints(modifier) {
        val scrollAll = maxHeight < if (LocalDensity.current.fontScale >= 1.35f) 360.dp else 240.dp
        val scroll = rememberScrollState()
        Column(if (scrollAll) Modifier.fillMaxWidth().verticalScroll(scroll) else Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = arrangement) {
            content(if (scrollAll) Modifier else Modifier.weight(1f, fill = fillBody).verticalScroll(scroll))
        }
    }
}

@Composable internal fun QuietRoute(
    title: String, onBack: () -> Unit, alarmActive: Boolean, onAlarm: () -> Unit,
    footer: (@Composable () -> Unit)? = null, largeHeader: Boolean = false,
    supporting: String? = null, content: @Composable ColumnScope.() -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val safeInsets = WindowInsets.safeDrawing.union(WindowInsets.safeGestures.only(WindowInsetsSides.Bottom))
        ScrollableForm(Modifier.fillMaxSize().windowInsetsPadding(safeInsets), fillBody = true) { body ->
            val routeWidth = Modifier.widthIn(max = 560.dp).fillMaxWidth()
            Row(routeWidth.heightIn(min = 56.dp).padding(start = 6.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Back" }) { ReminderIcon(ReminderGlyph.BACK) }
                if (!largeHeader) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
            }
            if (!largeHeader) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (alarmActive) AlertAccess(onAlarm)
            val sides = if (largeHeader) 24.dp else 16.dp
            Column(routeWidth.then(body).padding(horizontal = sides, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (largeHeader) 20.dp else 12.dp)) {
                if (largeHeader) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp, lineHeight = 44.sp))
                    supporting?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                content()
            }
            if (footer != null) {
                if (!largeHeader) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(routeWidth.padding(horizontal = sides, vertical = 12.dp)) { footer() }
            }
        }
    }
}

internal val LocalActiveAlarmTitle = compositionLocalOf<String?> { null }

@Composable internal fun AlertAccess(onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = LocalActiveAlarmTitle.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Surface(onClick = onOpen, modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(Modifier.size(34.dp), shape = CircleShape, color = colors.secondary, contentColor = colors.onSecondary) {
                    Box(contentAlignment = Alignment.Center) { ReminderIcon(ReminderGlyph.ALARM, Modifier.size(20.dp)) }
                }
                Column(Modifier.weight(1f)) {
                    Text("Active alarm", style = MaterialTheme.typography.labelMedium)
                    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Open controls", style = MaterialTheme.typography.bodySmall)
                }
                ReminderIcon(ReminderGlyph.NEXT)
            }
        }
    }
}

@Composable
internal fun RitualReading(content: RitualDay, date: LocalDate, time: LocalTime?,
                           onBack: () -> Unit, onRound: (Int) -> Boolean,
                           alarmActive: Boolean, onAlarm: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val complete = content.rounds >= content.target
    val colors = MaterialTheme.colorScheme
    fun save(delta: Int) {
        error = if (onRound(delta)) null else "Couldn't save. Your previous progress is still here."
    }
    if (settings) {
        val closeSettings = { settings = false }
        BackHandler(onBack = closeSettings)
        QuietRoute("Reading ritual", closeSettings, alarmActive, onAlarm, largeHeader = true,
            supporting = content.title, footer = {
                Button(onClick = closeSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Back to reading")
                }
            }) {
            ReadingSetting("Passage", content.lines.joinToString("\n\n"))
            ReadingSetting("Rounds", content.target.toString())
        }
        return
    }
    QuietRoute(if (complete) "Reading complete" else "Reading ritual", onBack, alarmActive, onAlarm,
        largeHeader = true, supporting = if (complete) null else "${clockLabel(time)} · ${dayLabel(date)}", footer = {
            error?.let { Text(it, color = colors.error) }
            if (content.rounds > 0) TextButton(onClick = { save(-1) }, modifier = Modifier.fillMaxWidth()) {
                Text("Undo one round")
            }
            Button(onClick = { if (complete) onBack() else save(1) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (complete) "Back to Today" else "I read this round")
            }
        }) {
        if (complete) {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.primaryContainer) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(content.title, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    Text("${content.rounds} of ${content.target} rounds", style = MaterialTheme.typography.titleLarge)
                    Text("${dayLabel(date)} · Done", color = colors.onSurfaceVariant)
                }
            }
        } else {
            HorizontalDivider(color = colors.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(content.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text("Round ${content.rounds + 1} of ${content.target}",
                    style = MaterialTheme.typography.titleMedium, color = colors.primary)
                LinearProgressIndicator(progress = { content.rounds.toFloat() / content.target },
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = "${content.rounds} of ${content.target} rounds recorded"
                    })
            }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(28.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                    content.lines.forEach { line -> Text(line, style = MaterialTheme.typography.headlineMedium) }
                }
            }
            TextButton(onClick = { settings = true }) { Text("Reading settings") }
        }
    }
}

@Composable
private fun ReadingSetting(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Text(value, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

internal val gentleDraftSaver = androidx.compose.runtime.saveable.listSaver<GentleConfig, Any>(
    save={listOf(it.enabled,it.precise,it.ringing,it.sound,it.vibrate,it.toneTitle,it.fullScreen)},
    restore={GentleConfig(it[0] as Boolean,it[1] as Boolean,it[2] as Boolean,it[3] as String,it[4] as Boolean,it[5] as String,it.getOrNull(6) as? Boolean ?: true)}
)

/** One field per value; picker and manual input share the same saved draft string. */
@Composable internal fun QuietPickerField(label:String,value:String,display:String,hint:String,onValue:(String)->Unit,onPick:()->Unit) {
    var manual by androidx.compose.runtime.saveable.rememberSaveable(label) {mutableStateOf(false)}
    Column(verticalArrangement=Arrangement.spacedBy(0.dp)) {
        OutlinedTextField(value=if(manual)value else display,onValueChange=onValue,readOnly=!manual,
            modifier=Modifier.fillMaxWidth(),label={Text(label)},
            supportingText=if(manual) {{Text(hint)}} else null,
            trailingIcon={TextButton(onClick=onPick) {Text("Pick")}})
        TextButton(onClick={manual=!manual}) {Text(if(manual)"Use picker for ${label.lowercase()}" else "Type ${label.lowercase()} manually")}
    }
}
