package dev.gaurav.dailyrhythm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

internal class ScheduleBrowser {
    var reminderQuery by mutableStateOf<String>("")
    var reminderFilter by mutableStateOf<ReminderFilter>(ReminderFilter.ALL)
    var chooseReminderFilter by mutableStateOf<Boolean>(false)
    var reorderLibrary by mutableStateOf<Boolean>(false)
    var scheduleDates by mutableStateOf<DateWindow?>(null)
    var chooseDates by mutableStateOf<Boolean>(false)

    companion object {
        val Saver = mapSaver(
            save = { state -> mapOf(
                "reminderQuery" to state.reminderQuery,
                "reminderFilter" to state.reminderFilter,
                "chooseReminderFilter" to state.chooseReminderFilter,
                "reorderLibrary" to state.reorderLibrary,
                "scheduleDates" to state.scheduleDates,
                "chooseDates" to state.chooseDates,
            ) },
            restore = { values -> ScheduleBrowser().apply {
                reminderQuery = values["reminderQuery"] as? String ?: ""
                reminderFilter = values["reminderFilter"] as? ReminderFilter ?: ReminderFilter.ALL
                chooseReminderFilter = values["chooseReminderFilter"] as? Boolean ?: false
                reorderLibrary = values["reorderLibrary"] as? Boolean ?: false
                scheduleDates = values["scheduleDates"] as? DateWindow
                chooseDates = values["chooseDates"] as? Boolean ?: false
            } }
        )
    }
}

@Composable
internal fun ReminderSession.ScheduleScreen(
    browser: ScheduleBrowser, planScroll: ScrollState, libraryReorderScroll: ScrollState,
    access: AlertAccessState, activeDashboard: Boolean
) = with(browser) {
    val items = activeSchedules()
    val focus = LocalFocusManager.current
    val boardOrder = remember { ReminderOrder(preferences) }
    var boardViewport by remember { mutableStateOf(Rect.Zero) }
    val scroll = if (reorderLibrary) libraryReorderScroll else planScroll
    BackHandler(enabled = activeDashboard && reorderLibrary) { reorderLibrary = false }
    if (activeDashboard && chooseDates) {
        DateFilterDialog(scheduleDates, localToday, null, onDismiss = { chooseDates = false }) {
            chooseDates = false
            scheduleDates = it
        }
    }
    if (activeDashboard && chooseReminderFilter) {
        ChoiceSheet("Filter reminders", reminderFilter, ReminderFilter.entries.map { ReminderChoice(it, it.label) },
            groupBreak = ReminderFilter.OFFICE.ordinal, onDismiss = { chooseReminderFilter = false }, onPick = {
                reminderFilter = it
                chooseReminderFilter = false
            })
    }
    DashboardFrame(1, activeDashboard, onCreate = { nav.editReminder(null, localToday) },
        finishReorder = if (reorderLibrary) ({ reorderLibrary = false }) else null) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()
            .onGloballyPositioned { if (activeDashboard) boardViewport = it.boundsInRoot() }
            .verticalScroll(scroll).padding(horizontal = 24.dp)) {
            val canReorder = scheduleDates == null && reminderQuery.isBlank() && reminderFilter == ReminderFilter.ALL &&
                items.count { (item, version) -> !planner.isArchived(item, version) } > 1
            if (reorderLibrary) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { reorderLibrary = false }, modifier = Modifier.semantics {
                        contentDescription = "Back"
                    }) { ReminderIcon(ReminderGlyph.BACK) }
                    QuietHeading("Reorder reminders")
                }
                Text("Choose the order of your reminders.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp))
            } else {
                AgendaMasthead(1, onSettings = { nav.navigate(SettingsRoute) }, onExport = null,
                    onReorder = if (canReorder) ({
                        reorderLibrary = true
                        scope.launch { libraryReorderScroll.scrollTo(0) }
                    }) else null,
                    onImport = { nav.navigate(ReminderImportRoute) { launchSingleTop = true } },
                    onSamples = if (items.isNotEmpty()) ({ selection.showSamples = true }) else null)
                AlertSetup(access, items)
            }

            val scheduled = remember(revision, items, scheduleDates) {
                scheduleDates?.let { dates -> items.filter { planner.hasOccurrence(it.first, dates) } } ?: items
            }
            val matches = scheduled.filter { (item, version) ->
                reminderFilter.matches(version, live.configs[item.id], planner.isArchived(item, version)) &&
                    version.matchesSearch(version.title, reminderQuery)
            }.sortedWith(compareBy(nullsLast()) { it.second.time })
            if (!reorderLibrary) {
                ReminderSearch(reminderQuery, { reminderQuery = it }, "Search reminders",
                    Modifier.padding(top = 14.dp))
                LibraryToolbar(reminderFilter, matches.size, scheduleDates, { chooseDates = true }) { chooseReminderFilter = true }
                if (matches.isEmpty()) {
                    when {
                        reminderQuery.isNotBlank() || scheduleDates != null -> EmptyLabel("No matching reminders", "Try another search or filter.")
                        reminderFilter == ReminderFilter.ARCHIVED ->
                            EmptyLabel("No archived reminders", "Archived reminders will appear here.")
                        reminderFilter != ReminderFilter.ALL ->
                            EmptyLabel("No matching reminders", "Try another filter.")
                        else -> EmptyLabel("No reminders yet", "Add a reminder or try a sample routine.")
                    }
                }
            }
            val tiles = matches.map { (item, version) ->
                val alert = live.configs[item.id]?.takeIf { it.enabled }?.let(ReminderDraft::label)
                val schedule = when {
                    version.rule.kind == RepeatKind.ONCE -> version.rule.oneDate?.let(::shortDate) ?: "Once"
                    version.kind == ItemKind.RITUAL -> "Reading · ${ReminderDraft.repeat(version.rule)}"
                    else -> ReminderDraft.repeat(version.rule)
                }
                val archived = planner.isArchived(item, version)
                val summary = if (archived) "Archived · ${ReminderDraft.repeat(version.rule)}"
                    else listOfNotNull(schedule, alert).joinToString(" · ")
                ReminderTile(item.id, version.title, version.time, summary,
                    primary = if (!archived) TileAction("Archive") { selection.archive = item.id } else null,
                    secondary = TileAction("Delete", destructive = true) { selection.delete = item.id },
                    onOpen = {
                        focus.clearFocus()
                        nav.editReminder(item.id, localToday)
                    }, category = version.category,
                    format = ReminderFormat.from(version),
                    onClone = { nav.navigate(EditReminderRoute(null, localToday.toString(), cloneOf = item.id)) })
            }
            if (tiles.isNotEmpty()) {
                ReminderBoard(tiles, "reminders", boardOrder, scroll, boardViewport,
                    reordering = reorderLibrary) {
                    notice = "Couldn’t save this order."
                }
            }
            if (!reorderLibrary) {
                if (reminderFilter != ReminderFilter.ALL || scheduleDates != null) {
                    TextButton(onClick = { reminderFilter = ReminderFilter.ALL; scheduleDates = null }) { Text("Clear filter") }
                }
                if (items.isEmpty() && reminderFilter == ReminderFilter.ALL && reminderQuery.isBlank()) TextButton(onClick = { selection.showSamples = true }) {
                    Text("Sample routines")
                    Spacer(Modifier.width(4.dp))
                    ReminderIcon(ReminderGlyph.NEXT, Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
