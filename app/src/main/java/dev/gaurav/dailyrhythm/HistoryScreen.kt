package dev.gaurav.dailyrhythm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import java.time.*
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderSession.HistoryScreen(
    browser: HistoryBrowser, historyScroll: LazyListState, weeksScroll: LazyListState,
    historyState: SaveableStateHolder, activeDashboard: Boolean
) = with(browser) {
    fun applyHistoryDates(dates: DateWindow?) {
        this@with.dates = dates
        browseAllDates = dates == null
        scope.launch {
            historyScroll.scrollToItem(0)
            weeksScroll.scrollToItem(0)
        }
    }
    val latestActivityDay = remember(revision, localToday, localZone) {
        val alertDates = live.events.asSequence().filter { QuietPresentation.activityLabel(it) != null }
            .map { it.at.atZone(localZone).toLocalDate() }
        val outcomeDates = planner.state.outcomeDates()
        (alertDates + outcomeDates + preferences.legacyReportDates().asSequence()).filter { it <= localToday }.maxOrNull()
    }
    val selectedHistory = dates?.end ?: latestActivityDay ?: localToday
    val activityDates = dates ?: if (searchOpen || browseAllDates) null else DateWindow(selectedHistory)
    val weeks = dates?.takeUnless { it.single } ?: DateWindow(selectedHistory.minusDays(6), selectedHistory)
    val activity = remember(revision, selectedHistory, localZone) {
        QuietPresentation.reminderActivity(live.events, selectedHistory, localZone).groupBy { it.first.id }
    }
    val historyRows = remember(revision, selectedHistory, localToday, activity) {
        planner.occurrences(selectedHistory).filter { row ->
            row.state in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) ||
                row.scheduled && (row.id in activity || selectedHistory < localToday && !row.version.legacyUnknownSchedule)
        }.associateBy { it.id }
    }
    val historyCandidates = remember(revision, localToday) {
        val recordedIds = planner.state.reports.asSequence().filter { it.value.entry.outcome != Outcome.UNLOGGED }.map { it.key }
        val eventIds = live.events.asSequence().filter { QuietPresentation.activityLabel(it) != null }.map { it.id }
        val historyIds = (eventIds + recordedIds)
            .mapNotNull { runCatching { FlexiblePlanner.parts(it).first }.getOrNull() }.toSet()
        planner.state.items.values.mapNotNull { item ->
            if (item.id in planner.state.deleted && item.id !in historyIds) return@mapNotNull null
            (item.at(localToday) ?: item.versions.minByOrNull { it.from })?.let { item.id to it }
        }.sortedBy { it.second.title.lowercase(Locale.getDefault()) }
    }
    val historyItemLabel = historyCandidates.firstOrNull { it.first == reminder }?.second?.title ?: "All reminders"
    val historyFilterLabel = filter.takeUnless { it == ReminderFilter.ALL }?.label
    val weekScope = listOfNotNull(historyItemLabel, historyFilterLabel).joinToString(" · ")
    val matchesHistory: (String, LocalDate) -> Boolean = { id, day ->
        historyMatches(planner, live, localToday, id, reminder, filter, day)
    }
    fun weekRows(window: DateWindow) = (0 until window.days).flatMap {
        planner.occurrences(window.start.plusDays(it.toLong()))
    }.filter { it.state != HistoryState.NOT_SCHEDULED && !it.version.legacyUnknownSchedule && matchesHistory(it.id, it.date) }


    BackHandler(enabled = activeDashboard && openWeek != null, onBack = browser::backFromHistoryWeek)
    if (openWeek != null) {
        val detailWindow = requireNotNull(openWeek)
        val weekRows = remember(revision, detailWindow, reminder, filter, localToday) { weekRows(detailWindow) }
        val selected = weekSelection ?: detailWindow.end
        if (showWeekRecords) {
            val dayRows = remember(revision, selected) {
                planner.occurrences(selected).filter {
                    it.state in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) ||
                        it.scheduled && !it.version.legacyUnknownSchedule
                }.associateBy { it.id }
            }
            val dayActivity = remember(revision, selected, localZone) {
                QuietPresentation.reminderActivity(live.events, selected, localZone).groupBy { it.first.id }
            }
            val counts = habitWeek(weekRows.filter { it.date == selected }, now, localZone)
            QuietRoute(shortDate(selected), browser::backFromHistoryWeek, activeSession, { alarmOpen = true },
                largeHeader = true, supporting = "${historyWeekRange(detailWindow)} · $weekScope", footer = {
                    Button(onClick = browser::backFromHistoryWeek, modifier = Modifier.fillMaxWidth()) { Text("Back to week") }
                }) {
                Text("Day total", style = MaterialTheme.typography.titleMedium)
                Text("${counts.done} of ${counts.planned} completed", style = MaterialTheme.typography.headlineMedium)
                HistoryRecords(planner, selected, localToday, localZone, dayRows, dayActivity, matchesHistory) {
                    openHistoryRecord(it, selected)
                }
            }
        } else HistoryWeekDetail(detailWindow, weekRows, weekScope, selected, now, localZone, activeSession,
            { alarmOpen = true }, { weekSelection = it }, { showWeekRecords = true }, browser::closeWeek)
    } else DashboardFrame(2, activeDashboard) { shortWithKeyboard ->
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        val chooseDate = {
            keyboard?.hide()
            focus.clearFocus()
            dialog = HistoryDialog.DATES
        }
        val railGutter = if (LocalDensity.current.fontScale >= 1.5f) 16.dp else 24.dp
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            if (!shortWithKeyboard) Box(Modifier.padding(horizontal = 24.dp)) {
                AgendaMasthead(2,
                    onSettings = { nav.navigate(SettingsRoute) },
                    onExport = if (!journalMode && latestActivityDay != null) ({ dialog = HistoryDialog.EXPORT }) else null)
            }
            if (!shortWithKeyboard) Box(Modifier.padding(start = railGutter, end = railGutter, top = 10.dp)) {
                HistoryTabs(pane) { next ->
                    if (next != pane) {
                        keyboard?.hide()
                        focus.clearFocus()
                        pane = next
                    }
                }
            }
            HistoryPaneTransition(pane, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) { visiblePane ->
                historyState.SaveableStateProvider(visiblePane.name) {
                    when (visiblePane) {
                        HistoryPane.ACTIVITY -> {
                            val acrossDays = query.isNotBlank() || activityDates?.single != true
                            val matches = remember(revision, query, filter, reminder, localToday,
                                localZone, activityDates, acrossDays) {
                                if (!acrossDays) emptyList() else searchHistory(planner, live, preferences.legacyReportDates(),
                                    query, filter, localZone, reminder, activityDates)
                            }
                            LazyColumn(Modifier.fillMaxSize(), state = historyScroll,
                                contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
                                item {
                                    Column {
                                        HistoryActivityControls(activityDates, chooseDate,
                                            weekScope.takeIf { reminder != null || historyFilterLabel != null },
                                            onFilters = { dialog = HistoryDialog.FILTERS },
                                            query = query, onQueryChange = { query = it },
                                            searchOpen = searchOpen, onSearchOpenChange = { searchOpen = it })
                                        if (acrossDays && matches.isEmpty()) {
                                            EmptyLabel("No matching history", "Try another date, search or filter.")
                                            if (dates != null) TextButton(onClick = { applyHistoryDates(null) }) {
                                                Text("Clear dates")
                                            }
                                        }
                                    }
                                }
                                if (acrossDays) {
                                    itemsIndexed(matches, key = { _, match -> "${match.date}/${match.id}" }) { index, match ->
                                        val top = if (index == 0) 16.dp else 0.dp
                                        val bottom = if (index == matches.lastIndex) 16.dp else 0.dp
                                        Surface(Modifier.fillMaxWidth().padding(top = if (index == 0) 12.dp else 0.dp),
                                            shape = RoundedCornerShape(top, top, bottom, bottom),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                            Column {
                                                HistoryListRow(match.title, match.label, DateWindow(match.date).label(), index > 0,
                                                    match.version, match.state) {
                                                    keyboard?.hide()
                                                    focus.clearFocus()
                                                    openHistoryRecord(match.id, match.date)
                                                }
                                            }
                                        }
                                    }
                                } else item {
                                    Column {
                                        HistoryRecords(planner, selectedHistory, localToday, localZone, historyRows,
                                            activity, matchesHistory) {
                                            keyboard?.hide()
                                            focus.clearFocus()
                                            openHistoryRecord(it, selectedHistory)
                                        }
                                        if (selectedHistory != localToday) {
                                            TextButton(onClick = { applyHistoryDates(DateWindow(localToday)) }) { Text("Back to today") }
                                        }
                                    }
                                }
                            }
                        }
                        HistoryPane.WEEK -> LazyColumn(Modifier.fillMaxSize(), state = weeksScroll,
                            contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
                            item {
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    HistoryDateButton(dates ?: DateWindow(selectedHistory), chooseDate)
                                    TextButton(onClick = { dialog = HistoryDialog.FILTERS }) { Text("Filters") }
                                }
                            }
                            items(weeks.weekCount) { index ->
                                val window = weeks.week(index)
                                val summaries = remember(revision, window, reminder, filter, localToday) {
                                    weekRows(window)
                                }
                                HistoryWeekPreview(window, summaries, weekScope) { selected ->
                                    openWeek = window
                                    weekSelection = selected
                                }
                            }
                        }
                        HistoryPane.JOURNAL -> {
                            val records = remember(revision) { journalRecords(planner) }
                            JournalHistory(records, localToday, dates, chooseDate, { applyHistoryDates(null) },
                                onToday = { selection.day = null; nav.showTab(0) },
                                onOpen = { openHistoryRecord(it.id, it.date) })
                        }
                    }
                }
            }
        }
    }
    if (activeDashboard) {
        HistoryDialogs(browser, selectedHistory, historyCandidates, historyItemLabel, ::applyHistoryDates)
        HistoryRecordSheet(browser)
    }
}
