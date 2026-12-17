package dev.gaurav.dailyrhythm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import java.time.*

@Composable
internal fun ReminderSession.ReadingDestination(route: RitualRoute) {
    val id = route.occurrence
    val readingDay = route.day?.let(LocalDate::parse)
        ?: planner.state.changes[id]?.lastOrNull()?.date ?: FlexiblePlanner.parts(id).second
    val occurrence = remember(revision, id, readingDay) {
        planner.occurrences(readingDay).firstOrNull { it.id == id }
    }
    val leaveReader: () -> Unit = {
        selection.day = readingDay.takeUnless { it == localToday }
        nav.popBackStack()
    }
    BackHandler(onBack = leaveReader)
    planner.state.rituals[id]?.let { content ->
        val canLog = readingDay <= localToday && occurrence?.scheduled == true &&
            occurrence.state == HistoryState.UNLOGGED
        RitualReading(content, readingDay, occurrence?.time, occurrence?.state, preferences,
            onBack = leaveReader, onDone = if (canLog) ({ markDone(id) }) else null, onRound = { delta -> mutate {
                planner.refresh()
                val latest = planner.state.rituals.getValue(id)
                planner.setRounds(id, (latest.rounds + delta).coerceIn(0, latest.target))
            } }, alarmActive = activeSession, onAlarm = { alarmOpen = true })
    }
}

@Composable
internal fun ReadingProgress(rounds: Int, target: Int, current: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val label = when {
            current -> "Round ${rounds + 1} of $target"
            target == 1 -> if (rounds == 1) "1 round complete" else "1 round"
            else -> "$rounds of $target rounds complete"
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (LocalDensity.current.fontScale < 1.35f) {
                SymbolDisc(if (rounds == target) R.drawable.ic_reminder_check else R.drawable.ic_reminder_book_open,
                    if (rounds == target) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary, 34.dp)
            }
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(target) { index ->
                Surface(Modifier.weight(1f).height(6.dp), shape = CircleShape, color = when {
                    index < rounds -> MaterialTheme.colorScheme.tertiary
                    index == rounds && current -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }) {}
            }
        }
    }
}

@Composable
private fun RitualReading(content: RitualDay, date: LocalDate, time: LocalTime?, state: HistoryState?, storage: KeyValue,
                           onBack: () -> Unit, onDone: (() -> Boolean)?, onRound: (Int) -> Boolean,
                           alarmActive: Boolean, onAlarm: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val complete = content.rounds >= content.target
    var focus by rememberSaveable { mutableStateOf(storage.get(READER_FOCUS) == "true") }
    var size by rememberSaveable { mutableIntStateOf(storage.get(READER_SIZE)?.toIntOrNull()?.coerceIn(18, 30) ?: 22) }
    var page by rememberSaveable(content.rounds) { mutableIntStateOf(0) }
    val currentPage = page.coerceIn(0, content.lines.lastIndex.coerceAtLeast(0))
    val paged = focus && content.lines.size > 1
    val hasNext = !complete && paged && currentPage < content.lines.lastIndex
    val hasPrevious = !complete && paged && currentPage > 0
    fun update(key: String, value: String, apply: () -> Unit) {
        runCatching { storage.put(key, value) }.onSuccess { apply(); error = null }
            .onFailure { error = "Couldn’t save reading preferences." }
    }
    val colors = MaterialTheme.colorScheme
    fun save(delta: Int) {
        error = if (onRound(delta)) null else "Couldn't save. Your previous progress is still here."
    }
    if (settings) {
        val closeSettings = { settings = false }
        BackHandler(onBack = closeSettings)
        QuietRoute("Reading", closeSettings, alarmActive, onAlarm, largeHeader = true,
            supporting = content.title, footer = {
                Button(onClick = closeSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Back to reading")
                }
            }) {
            ReaderControls(focus, size, onFocus = { enabled ->
                update(READER_FOCUS, enabled.toString()) { focus = enabled; page = 0 }
            }, onSize = { chosen ->
                update(READER_SIZE, chosen.toString()) { size = chosen }
            })
            error?.let { Text(it, color = colors.error) }
            ReadingSetting("Passage", content.lines.joinToString("\n\n"))
            ReadingSetting("Rounds", content.target.toString())
        }
        return
    }
    // Each new round starts at the first passage, even after scrolling through a long reading.
    key(content.rounds, currentPage) {
        QuietRoute(if (complete) "Reading complete" else content.title, onBack, alarmActive, onAlarm,
            largeHeader = true, supporting = "${clockLabel(time)} · ${dayLabel(date)}", footer = {
                error?.let { Text(it, color = colors.error) }
                if (hasPrevious) TextButton(onClick = { page = currentPage - 1 }, modifier = Modifier.fillMaxWidth()) {
                    Text("Previous passage")
                } else if (content.rounds > 0) TextButton(onClick = { save(-1) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Undo one round")
                }
                Button(onClick = {
                    when {
                        hasNext -> page = currentPage + 1
                        !complete -> save(1)
                        onDone == null || onDone() -> onBack()
                        else -> error = "Couldn’t mark done. Your reading progress is saved."
                    }
                }, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(when {
                        hasNext -> "Next passage"
                        !complete -> "I read this round"
                        onDone != null -> "Mark done"
                        else -> "Back to Today"
                    })
                }
            }) {
            if (complete) {
                AgendaPanel {
                    SceneArt(Modifier.fillMaxWidth().aspectRatio(2.35f), miniature = true)
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(content.title, style = MaterialTheme.typography.titleLarge)
                        ReadingProgress(content.rounds, content.target)
                        Text(when {
                            onDone != null -> "Mark done to log your completion time."
                            state == HistoryState.UNLOGGED -> "You can mark this done on the scheduled day."
                            else -> QuietPresentation.stateLabel(state ?: HistoryState.NOT_SCHEDULED)
                        }, color = colors.onSurfaceVariant)
                    }
                }
            } else {
                ReadingProgress(content.rounds, content.target, current = true)
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        content.lines.forEachIndexed { index, passage ->
                            if (paged && index != currentPage) return@forEachIndexed
                            AgendaPanel {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (content.lines.size > 1) {
                                        Text(if (paged) "Passage ${index + 1} of ${content.lines.size}" else "Passage ${index + 1}",
                                            style = MaterialTheme.typography.labelLarge, color = colors.secondary)
                                    }
                                    Text(passage, style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = size.sp, lineHeight = (size * 1.45f).sp))
                                }
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { settings = true }) { Text("Reading settings") }
        }
    }
}

internal const val READER_FOCUS = "reader.focus"
internal const val READER_SIZE = "reader.textSize"

@Composable
private fun ReaderControls(focus: Boolean, size: Int, onFocus: (Boolean) -> Unit, onSize: (Int) -> Unit) {
    AgendaPanel {
        SettingsSwitch("One passage at a time", "Step through longer readings.", focus, onFocus)
        AgendaPanelDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Text size", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { onSize((size - 2).coerceAtLeast(18)) }, enabled = size > 18,
                modifier = Modifier.semantics { contentDescription = "Smaller reading text" }) {
                Text("−", style = MaterialTheme.typography.headlineSmall)
            }
            Text(size.toString(), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { onSize((size + 2).coerceAtMost(30)) }, enabled = size < 30,
                modifier = Modifier.semantics { contentDescription = "Larger reading text" }) {
                ReminderIcon(ReminderGlyph.ADD)
            }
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
