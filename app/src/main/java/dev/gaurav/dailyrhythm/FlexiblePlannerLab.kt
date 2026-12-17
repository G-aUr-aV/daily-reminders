package dev.gaurav.dailyrhythm

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import android.Manifest
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import java.time.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.delay

/** Routes and shared state for the main reminder activity. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DailyRhythmApp(openOccurrence: String? = null,
                            openCreator: Intent? = null, notificationRequest: Intent? = null, onIntentOpened: () -> Unit = {},
                            appearance: Appearance = Appearance.SYSTEM, onAppearanceChange: ((Appearance) -> Unit)? = null) {
    val context = LocalContext.current
    val pickDay = LocalPickDay.current
    val loaded = remember { runCatching { FlexiblePlanner(Preferences(context)) { LocalDate.now() } } }
    if (loaded.isFailure) {
        val message = loaded.exceptionOrNull()?.message ?: "Planning data unavailable. Existing data was not reset."
        LoadError("$message\nClose and reopen after checking device storage. No automatic reset is offered.")
        return
    }
    val planner = loaded.getOrThrow()
    val bridge=remember { LiveReminders(context) }
    val nav = rememberNavController()
    val currentRoute by nav.currentBackStackEntryAsState()
    val tab = when {
        currentRoute?.destination?.hasRoute<RemindersRoute>() == true -> 1
        currentRoute?.destination?.hasRoute<HistoryRoute>() == true -> 2
        else -> 0
    }
    var alarmOpen by remember {mutableStateOf(false)}
    var revision by remember { mutableIntStateOf(0) }
    var dateString by rememberSaveable { mutableStateOf<String?>(null) }
    var localToday by remember { mutableStateOf(LocalDate.now()) }
    var localZone by remember { mutableStateOf(ZoneId.systemDefault()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableStateOf(Instant.now()) }
    val preferences = remember { Preferences(context) }
    val storageRevision by preferences.changes.collectAsStateWithLifecycle()
    LaunchedEffect(storageRevision) {
        planner.refresh()
        revision++
    }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = Instant.now()
                val nextDay = LocalDate.now()
                val nextZone = ZoneId.systemDefault()
                if (nextDay != localToday || nextZone != localZone) runCatching { bridge.sync() }
                localToday = nextDay
                localZone = nextZone
                delay(1000)
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) runCatching { bridge.sync(); planner.refresh(); revision++ }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val date = dateString?.let(LocalDate::parse) ?: localToday
    LaunchedEffect(openCreator) {
        if (openCreator != null) {
            if (nav.currentDestination?.hasRoute<EditReminderRoute>() != true) nav.editReminder(null, localToday)
            onIntentOpened()
        }
    }
    var showSamples by rememberSaveable { mutableStateOf(false) }
    var action by rememberSaveable { mutableStateOf<Pair<String,String>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var saveFeedback by remember { mutableStateOf<ReminderSaveFeedback?>(null) }
    DisposableEffect(nav) {
        val listener = NavController.OnDestinationChangedListener { controller, _, _ ->
            if (saveFeedback?.entryId != controller.currentBackStackEntry?.id) saveFeedback = null
        }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }
    val scope = rememberCoroutineScope()
    val mutate: (() -> Unit) -> Boolean = { block ->
        try {
            planner.refresh(); block(); revision++
            runCatching {bridge.sync();planner.refresh()}.onFailure {notice="Saved. Reminder health needs attention; review Settings."}
            CalendarSync.publishSoon(context)
            true
        } catch(_:Exception) { notice="Couldn't save. Your previous data is still here."; false }
    }
    var snoozeAlert by remember { mutableStateOf<LiveAlert?>(null) }
    var detail by rememberSaveable {mutableStateOf<String?>(null)}
    var journalEditor by rememberSaveable { mutableStateOf<String?>(null) }
    var occurrenceActionsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var archive by rememberSaveable { mutableStateOf<String?>(null) }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    var reminderQuery by rememberSaveable { mutableStateOf("") }
    var reminderFilter by rememberSaveable { mutableStateOf(ReminderFilter.ALL) }
    var chooseReminderFilter by rememberSaveable { mutableStateOf(false) }
    var reorderLibrary by rememberSaveable { mutableStateOf(false) }
    var historyQuery by rememberSaveable { mutableStateOf("") }
    var historySearchOpen by rememberSaveable { mutableStateOf(false) }
    var historyPane by rememberSaveable { mutableStateOf(HistoryPane.ACTIVITY) }
    val journalMode = historyPane == HistoryPane.JOURNAL
    val historyState = rememberSaveableStateHolder()
    var historyFilter by rememberSaveable { mutableStateOf(ReminderFilter.ALL) }
    var historyReminder by rememberSaveable { mutableStateOf<String?>(null) }
    var chooseHistoryFilters by rememberSaveable { mutableStateOf(false) }
    var chooseHistoryReminder by rememberSaveable { mutableStateOf(false) }
    var chooseHistoryType by rememberSaveable { mutableStateOf(false) }
    var confirmHistoryExport by rememberSaveable { mutableStateOf(false) }
    var openWeek by rememberSaveable { mutableStateOf<DateWindow?>(null) }
    var weekSelection by rememberSaveable { mutableStateOf<String?>(null) }
    var showWeekRecords by rememberSaveable { mutableStateOf(false) }
    var inlineDay by rememberSaveable { mutableStateOf<String?>(null) }
    var inlineScheduleDay by rememberSaveable { mutableStateOf<String?>(null) }
    var inlineTitle by rememberSaveable { mutableStateOf("") }
    var inlineTime by rememberSaveable { mutableStateOf<String?>(null) }
    var inlineAnytime by rememberSaveable { mutableStateOf(false) }
    var inlinePicker by rememberSaveable { mutableStateOf(false) }
    var inlineError by rememberSaveable { mutableStateOf<String?>(null) }
    var addedItem by rememberSaveable { mutableStateOf<String?>(null) }
    var addedDay by rememberSaveable { mutableStateOf<String?>(null) }

    fun clearInline() {
        inlineDay = null
        inlineScheduleDay = null
        inlineTitle = ""
        inlineTime = null
        inlineAnytime = false
        inlinePicker = false
        inlineError = null
    }

    fun markDone(id: String): Boolean {
        lateinit var logged: Entry
        if (!mutate {
            // A notification may have recorded the outcome while the reader was open.
            check(planner.entry(id).outcome == Outcome.UNLOGGED)
            logged = planner.report(id, Entry(Outcome.DONE, loggedAt = Instant.now()), localZone)
        }) return false
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar("Marked done", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                mutate { if (planner.entry(id) == logged) planner.report(id, Entry()) }
            }
        }
        return true
    }
    fun openReading(id: String, day: LocalDate = date) {
        try {
            planner.ritual(id)
            revision++
            nav.navigate(RitualRoute(id, day.toString())) { launchSingleTop = true }
            detail = null
        }
        catch(_:Exception) {notice="Couldn't open the reading. Nothing was reset."}
    }
    val legacyStore = remember { RhythmStore(preferences) }
    val boardOrder = remember { ReminderOrder(preferences) }
    var boardViewport by remember { mutableStateOf(Rect.Zero) }
    val ringingSession by RingingService.presentation.collectAsStateWithLifecycle()
    val activeSession = ringingSession != null
    val currentAlert = ringingSession?.alerts?.firstOrNull()
    val activeAlarmTitle = remember(currentAlert, revision) {
        currentAlert?.let { alert -> runCatching { bridge.ringing(alert)?.first?.title }.getOrNull() }
    }
    val todayScroll = rememberScrollState()
    val planScroll = rememberScrollState()
    val libraryReorderScroll = rememberScrollState()
    val historyScroll = rememberLazyListState()
    val weeksScroll = rememberLazyListState()
    var scheduleDates by rememberSaveable { mutableStateOf<DateWindow?>(null) }
    var historyDates by rememberSaveable { mutableStateOf<DateWindow?>(null) }
    var browseAllDates by rememberSaveable { mutableStateOf(false) }
    var chooseDates by rememberSaveable { mutableStateOf(false) }
    fun applyHistoryDates(dates: DateWindow?) {
        historyDates = dates
        browseAllDates = dates == null
        scope.launch {
            historyScroll.scrollToItem(0)
            weeksScroll.scrollToItem(0)
        }
    }
    val rows = remember(revision,date) { planner.occurrences(date) }
    val live = remember(revision) { bridge.state() }
    var historyDetail by rememberSaveable { mutableStateOf<String?>(null) }
    var historyDetailDay by rememberSaveable { mutableStateOf<String?>(null) }
    var actionDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val latestActivityDay = remember(revision, localToday, localZone) {
        val alertDates = live.events.asSequence().filter { QuietPresentation.activityLabel(it) != null }
            .map { it.at.atZone(localZone).toLocalDate() }
        val outcomeDates = planner.state.outcomeDates()
        (alertDates + outcomeDates + preferences.legacyReportDates().asSequence()).filter { it <= localToday }.maxOrNull()
    }
    val selectedHistory = historyDates?.end ?: latestActivityDay ?: localToday
    val activityDates = historyDates ?: if (historySearchOpen || browseAllDates) null else DateWindow(selectedHistory)
    val weeks = historyDates?.takeUnless { it.single } ?: DateWindow(selectedHistory.minusDays(6), selectedHistory)
    val activity = remember(revision, selectedHistory, localZone) {
        QuietPresentation.reminderActivity(live.events, selectedHistory, localZone).groupBy { it.first.id }
    }
    val historyRows = remember(revision, selectedHistory, localToday, activity) {
        planner.occurrences(selectedHistory).filter { row ->
            row.state in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) ||
                row.scheduled && (row.id in activity || selectedHistory < localToday && !row.version.legacyUnknownSchedule)
        }.associateBy { it.id }
    }
    val manager = remember { context.getSystemService(android.app.NotificationManager::class.java) }
    val notificationsAllowed = remember(revision) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val exactAllowed = remember(revision) { bridge.exactAllowed() }
    val notificationPromptShown = rememberSaveable { mutableStateOf(false) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationPromptShown.value = true
        mutate { }
    }
    val exportHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val storage = Preferences(context)
                    val snapshot = FlexiblePlanner(storage) { localToday }
                    val records = calendarHistory(snapshot, LiveStore(storage).read()?.events.orEmpty(),
                        storage.legacyReportDates(), localZone, historyDates)
                    val stream = requireNotNull(context.contentResolver.openOutputStream(uri))
                    stream.bufferedWriter(Charsets.UTF_8).use { CalendarExport.write(it, records, Instant.now()) }
                }
            }
            snackbar.showSnackbar(if (result.isSuccess) "History exported" else "Couldn’t export history")
        }
    }

    fun allowNotifications() {
        if (notificationsAllowed) return
        if (Build.VERSION.SDK_INT >= 33 && !notificationPromptShown.value) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openSystem(context, notificationSettingsIntent(context, null))
    }

    LaunchedEffect(openOccurrence, notificationRequest) {
        if (openOccurrence != null && openOccurrence.length < 256) runCatching {
            val (_, anchor) = FlexiblePlanner.parts(openOccurrence)
            dateString = (planner.state.changes[openOccurrence]?.lastOrNull()?.date ?: anchor).toString()
            val occurrence = planner.occurrences(LocalDate.parse(requireNotNull(dateString))).firstOrNull { it.id == openOccurrence }
            if (occurrence != null) {
                // Preserve any editor draft underneath a notification opened from the system.
                if (nav.currentDestination?.hasRoute<EditReminderRoute>() != true &&
                    nav.currentDestination?.hasRoute<RitualRoute>() != true) nav.showTab(0)
                when {
                    notificationRequest?.action == AndroidLivePlatform.OPEN_SNOOZE -> {
                        snoozeAlert = bridge.state().active[openOccurrence]
                    }
                    bridge.config(occurrence.itemId).ringing && openOccurrence in bridge.state().active -> alarmOpen = true
                    occurrence.version.kind == ItemKind.RITUAL -> openReading(openOccurrence, occurrence.date)
                    else -> detail = openOccurrence
                }
            }
            if (notificationRequest != null) onIntentOpened()
        }
    }

    val items = remember(revision, localToday) {
        planner.state.items.values.filter { it.id !in planner.state.deleted }.mapNotNull { item ->
            (item.at(localToday) ?: item.versions.minByOrNull { it.from })?.let { item to it }
        }.sortedBy { it.second.title.lowercase(Locale.getDefault()) }
    }
    val alertItems = items.filter { (item, version) ->
        !planner.isArchived(item, version) && (version.rule.oneDate?.let { it >= localToday } ?: true) && live.configs[item.id]?.enabled == true
    }
    val blockedChannel = remember(revision, alertItems) {
        alertItems.firstNotNullOfOrNull { (item, _) ->
            val channel = AndroidLivePlatform.channel(item.id)
            channel.takeIf { manager.getNotificationChannel(it)?.importance == android.app.NotificationManager.IMPORTANCE_NONE }
                ?: if (live.configs[item.id]?.ringing == true) RingingService.mutedChannel(context) else null
        }
    }

    val historyCandidates = remember(revision, localToday, tab) {
        if (tab == 2) {
            val recordedIds = planner.state.reports.asSequence().filter { it.value.entry.outcome != Outcome.UNLOGGED }.map { it.key }
            val eventIds = live.events.asSequence().filter { QuietPresentation.activityLabel(it) != null }.map { it.id }
            val historyIds = (eventIds + recordedIds)
                .mapNotNull { runCatching { FlexiblePlanner.parts(it).first }.getOrNull() }.toSet()
            planner.state.items.values.mapNotNull { item ->
                if (item.id in planner.state.deleted && item.id !in historyIds) return@mapNotNull null
                (item.at(localToday) ?: item.versions.minByOrNull { it.from })?.let { item.id to it }
            }.sortedBy { it.second.title.lowercase(Locale.getDefault()) }
        } else emptyList()
    }
    val historyItemLabel = historyCandidates.firstOrNull { it.first == historyReminder }?.second?.title ?: "All reminders"
    val historyFilterLabel = historyFilter.takeUnless { it == ReminderFilter.ALL }?.label
    val weekScope = listOfNotNull(historyItemLabel, historyFilterLabel).joinToString(" · ")
    val matchesHistory: (String, LocalDate) -> Boolean = { id, day ->
        historyMatches(planner, live, localToday, id, historyReminder, historyFilter, day)
    }
    fun weekRows(window: DateWindow) = (0 until window.days).flatMap {
        planner.occurrences(window.start.plusDays(it.toLong()))
    }.filter { it.state != HistoryState.NOT_SCHEDULED && !it.version.legacyUnknownSchedule && matchesHistory(it.id, it.date) }

    fun openHistoryRecord(id: String, day: LocalDate) {
        historyDetailDay = day.toString()
        historyDetail = id
    }
    fun closeHistoryRecord() {
        historyDetail = null
        historyDetailDay = null
    }
    fun closeWeek() {
        openWeek = null
        weekSelection = null
        showWeekRecords = false
    }
    fun backFromHistoryWeek() {
        if (showWeekRecords) showWeekRecords = false else closeWeek()
    }

    val refreshAfterBackupRestore = {
        planner.refresh()
        revision++
        CalendarSync.publishSoon(context)
    }
    fun saveReminder(version: PlanVersion, reminder: GentleConfig, itemId: String?, fromInline: Boolean,
                     dateChanged: Boolean, calendar: CalendarSharing, close: () -> Unit) {
        val result = bridge.savePlanned(version, reminder, itemId, enableFirstAlert = true, calendar = calendar)
        if (fromInline) clearInline()
        close()
        revision++
        val refreshed = runCatching { planner.refresh() }.isSuccess
        val calendarPublished = runCatching { CalendarSync.publishSoon(context) }.isSuccess
        if (!calendarPublished) notice = "Saved. Calendar sync needs attention; review Settings."
        val blocking = reminder.enabled && (!notificationsAllowed || reminder.precise && !exactAllowed || !legacyStore.remindersEnabled)
        if (reminder.enabled && !notificationsAllowed && legacyStore.remindersEnabled) allowNotifications()
        val confirmation = when {
            blocking -> ReminderSaveNotice.NEEDS_SETUP
            result.warning != null -> ReminderSaveNotice.CHECK_ALERTS
            itemId == null -> ReminderSaveNotice.CREATED
            else -> ReminderSaveNotice.UPDATED
        }
        val next = if (fromInline && refreshed) {
            planner.nextDates(result.id, version.from, count = 1).firstOrNull()
        } else null
        if (next != null) {
            dateString = next.takeUnless { it == LocalDate.now() }?.toString()
            addedItem = result.id
            addedDay = next.toString()
        }
        if (next == null || confirmation != ReminderSaveNotice.CREATED || dateChanged) {
            nav.currentBackStackEntry?.let {
                saveFeedback = ReminderSaveFeedback(it.id, confirmation, result.id, version.from, dateChanged)
            }
        }
    }
    val dashboard: @Composable (Int, String) -> Unit = { tab, entryId ->
        val activeDashboard = currentRoute?.id == entryId
        val feedback = saveFeedback?.takeIf { activeDashboard && it.entryId == entryId }
        LaunchedEffect(feedback) {
            if (feedback == null || snackbar.showSnackbar(feedback) != SnackbarResult.ActionPerformed) return@LaunchedEffect
            if (nav.currentBackStackEntry?.id != entryId || saveFeedback !== feedback) return@LaunchedEffect
            saveFeedback = null
            val reminderId = feedback.reminderId
            if (reminderId !in planner.state.items || reminderId in planner.state.deleted) return@LaunchedEffect
            when (feedback.notice) {
                ReminderSaveNotice.CREATED -> {
                    val next = planner.nextDates(reminderId, feedback.starts, count = 1).firstOrNull()
                    val occurrence = next?.let { day -> planner.occurrences(day).firstOrNull { it.itemId == reminderId && it.scheduled } }
                    if (occurrence != null) {
                        dateString = occurrence.date.takeUnless { it == localToday }?.toString()
                        detail = occurrence.id
                    } else {
                        nav.editReminder(reminderId, feedback.starts)
                    }
                }
                ReminderSaveNotice.UPDATED -> nav.editReminder(reminderId, feedback.starts)
                ReminderSaveNotice.NEEDS_SETUP, ReminderSaveNotice.CHECK_ALERTS -> Unit
            }
        }
        val shown = if (tab == 2) selectedHistory else date
        val setDate: (LocalDate) -> Unit = { next ->
            if (tab == 2) applyHistoryDates(DateWindow(next.coerceAtMost(localToday)))
            else {
                if (next != shown) {
                    addedItem = null
                    snackbar.currentSnackbarData?.dismiss()
                }
                dateString = next.takeUnless { it == localToday }?.toString()
            }
        }
        val agenda = remember(rows, revision, tab) {
            if (tab == 0) rows.filter { row ->
                row.visibleOnAgenda(planner.state.deleted[row.itemId])
            } else emptyList()
        }
        val draftDay = inlineDay?.let(LocalDate::parse)
        val inlineCreate = tab == 0 && draftDay != null && (draftDay == shown || dateString == null && draftDay < shown)
        val selectedTime = inlineTime?.let(LocalTime::parse)
        val scheduledDay = inlineScheduleDay?.let(LocalDate::parse) ?: draftDay ?: shown
        val previewDay = if (inlineCreate) oneTimeDateFor(scheduledDay, selectedTime, now.atZone(localZone)) else scheduledDay
        val createReminder: () -> Unit = {
            if (tab == 0 && date >= localToday) {
                clearInline()
                inlineDay = date.toString()
                addedItem = null
            } else nav.editReminder(null, if (tab == 0) date.coerceAtLeast(localToday) else localToday)
        }
        val inlineDraft: (@Composable () -> Unit)? = if (inlineCreate) ({
            InlineReminderDraft(previewDay, localToday, inlineTitle, selectedTime, inlineAnytime, inlineError,
                onTitle = { inlineTitle = it; inlineError = null },
                onTime = { inlinePicker = true },
                onMore = { nav.editInlineReminder(scheduledDay, inlineTitle, selectedTime, inlineAnytime) },
                onCancel = ::clearInline,
                onAnytime = { inlineAnytime = true; inlineScheduleDay = null; inlineTime = null; inlineError = null },
                onSave = {
                    try {
                        require(inlineTitle.isNotBlank()) { "Give the reminder a title." }
                        val saveDay = oneTimeDateFor(scheduledDay, selectedTime, ZonedDateTime.now())
                        val version = PlanVersion(saveDay, inlineTitle.trim(), time = selectedTime,
                            rule = RepeatRule(RepeatKind.ONCE, oneDate = saveDay))
                        saveReminder(version, GentleConfig(enabled = selectedTime != null), null,
                            fromInline = true, dateChanged = saveDay != scheduledDay, calendar = CalendarSharing()) {}
                    } catch (e: IllegalArgumentException) {
                        inlineError = e.message ?: "Check the reminder details."
                    } catch (_: Exception) {
                        inlineError = "Couldn’t save. Try again."
                    }
                })
        }) else null
        BackHandler(enabled = activeDashboard && inlineCreate && !inlinePicker, onBack = ::clearInline)
        BackHandler(enabled = activeDashboard && tab == 1 && reorderLibrary) { reorderLibrary = false }
        BackHandler(enabled = activeDashboard && tab == 2 && openWeek != null, onBack = ::backFromHistoryWeek)
        if (tab == 2 && openWeek != null) {
            val detailWindow = requireNotNull(openWeek)
            val weekRows = remember(revision, detailWindow, historyReminder, historyFilter, localToday) { weekRows(detailWindow) }
            val selected = weekSelection?.let(LocalDate::parse) ?: detailWindow.end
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
                QuietRoute(shortDate(selected), ::backFromHistoryWeek, activeSession, { alarmOpen = true },
                    largeHeader = true, supporting = "This week · $weekScope", footer = {
                        Button(onClick = ::backFromHistoryWeek, modifier = Modifier.fillMaxWidth()) { Text("Back to week") }
                    }) {
                    Text("Day total", style = MaterialTheme.typography.titleMedium)
                    Text("${counts.done} of ${counts.planned} completed", style = MaterialTheme.typography.headlineMedium)
                    HistoryRecords(planner, selected, localToday, localZone, dayRows, dayActivity, matchesHistory) {
                        openHistoryRecord(it, selected)
                    }
                }
            } else HistoryWeekDetail(detailWindow, weekRows, weekScope, selected, now, localZone, activeSession,
                { alarmOpen = true }, { weekSelection = it.toString() }, { showWeekRecords = true }, ::closeWeek)
        } else if (activeDashboard && inlineCreate && inlinePicker) {
            val localNow = now.atZone(localZone).toLocalTime().withSecond(0).withNano(0)
            val suggestedTime = if (shown == localToday && localNow.hour < 23) localNow.plusHours(1).withMinute(0)
                else LocalTime.of(9, 0)
            ReminderTimePicker(selectedTime ?: suggestedTime, onDismiss = { inlinePicker = false },
                onAnytime = {
                    inlineTime = null
                    inlineScheduleDay = null
                    inlineAnytime = true
                    inlineError = null
                    inlinePicker = false
                },
                onTime = { time ->
                    inlineScheduleDay = oneTimeDateFor(shown, time, Instant.now().atZone(localZone)).toString()
                    inlineTime = time.toString()
                    inlineAnytime = false
                    inlineError = null
                    inlinePicker = false
                }, day = shown, rollElapsed = true, alarmActive = activeSession, onAlarm = { alarmOpen = true })
        } else {
            val useFirstReminderButton = tab == 0 && agenda.isEmpty() && date >= localToday &&
                LocalDensity.current.fontScale < 1.35f && LocalConfiguration.current.screenHeightDp >= 640
            val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
            val shortWithKeyboard = keyboardHeight > 0 && with(LocalDensity.current) {
                LocalConfiguration.current.screenHeightDp.dp - keyboardHeight.toDp() < 400.dp
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                snackbarHost = { if (activeDashboard) AgendaSnackbarHost(snackbar, feedback) },
                bottomBar = {
                    if (tab == 1 && reorderLibrary) {
                        Surface(color = MaterialTheme.colorScheme.background) {
                            Button(onClick = { reorderLibrary = false },
                                modifier = Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)
                                    .fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
                        }
                    } else {
                        val add = createReminder.takeIf {
                            tab == 1 || tab == 0 && !inlineCreate && !useFirstReminderButton
                        }
                        if (!shortWithKeyboard) AgendaDock(tab, onCreate = add) { next ->
                            if (next == 0 && tab != 0) dateString = null
                            if (next != tab) {
                                addedItem = null
                                nav.showTab(next)
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (activeSession) AlertAccess { alarmOpen = true }
                    if (tab == 2) {
                        val keyboard = LocalSoftwareKeyboardController.current
                        val focus = LocalFocusManager.current
                        val chooseDate = {
                            keyboard?.hide()
                            focus.clearFocus()
                            chooseDates = true
                        }
                        val railGutter = if (LocalDensity.current.fontScale >= 1.5f) 16.dp else 24.dp
                        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                            if (!shortWithKeyboard) Box(Modifier.padding(horizontal = 24.dp)) {
                                AgendaMasthead(2, selectedHistory, localToday, onDate = chooseDate,
                                    onSettings = { nav.navigate(SettingsRoute) },
                                    onExport = if (!journalMode && latestActivityDay != null) ({ confirmHistoryExport = true }) else null)
                            }
                            if (!shortWithKeyboard) Box(Modifier.padding(start = railGutter, end = railGutter, top = 10.dp)) {
                                HistoryTabs(historyPane) { next ->
                                    if (next != historyPane) {
                                        keyboard?.hide()
                                        focus.clearFocus()
                                        historyPane = next
                                    }
                                }
                            }
                            HistoryPaneTransition(historyPane, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) { pane ->
                                historyState.SaveableStateProvider(pane.name) {
                                    when (pane) {
                                        HistoryPane.ACTIVITY -> {
                                            val acrossDays = historyQuery.isNotBlank() || activityDates?.single != true
                                            val matches = remember(revision, historyQuery, historyFilter, historyReminder, localToday,
                                                localZone, activityDates, acrossDays) {
                                                if (!acrossDays) emptyList() else searchHistory(planner, live, preferences.legacyReportDates(),
                                                    historyQuery, historyFilter, localZone, historyReminder, activityDates)
                                            }
                                            LazyColumn(Modifier.fillMaxSize(), state = historyScroll,
                                                contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
                                                item {
                                                    Column {
                                                        HistoryActivityControls(activityDates, chooseDate,
                                                            weekScope.takeIf { historyReminder != null || historyFilterLabel != null },
                                                            onFilters = { chooseHistoryFilters = true },
                                                            query = historyQuery, onQueryChange = { historyQuery = it },
                                                            searchOpen = historySearchOpen, onSearchOpenChange = { historySearchOpen = it })
                                                        if (acrossDays && matches.isEmpty()) {
                                                            EmptyLabel("No matching history", "Try another date, search or filter.")
                                                            if (historyDates != null) TextButton(onClick = { applyHistoryDates(null) }) {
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
                                                                HistoryListRow(match.title, match.label, DateWindow(match.date).label(), index > 0) {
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
                                                            TextButton(onClick = { setDate(localToday) }) { Text("Back to today") }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        HistoryPane.WEEK -> LazyColumn(Modifier.fillMaxSize(), state = weeksScroll,
                                            contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
                                            item {
                                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    HistoryDateButton(historyDates ?: DateWindow(selectedHistory), chooseDate)
                                                    TextButton(onClick = { chooseHistoryFilters = true }) { Text("Filters") }
                                                }
                                            }
                                            items(weeks.weekCount) { index ->
                                                val window = weeks.week(index)
                                                val summaries = remember(revision, window, historyReminder, historyFilter, localToday) {
                                                    weekRows(window)
                                                }
                                                HistoryWeekPreview(window, summaries, weekScope) {
                                                    openWeek = window
                                                    weekSelection = window.end.toString()
                                                }
                                            }
                                        }
                                        HistoryPane.JOURNAL -> {
                                            val records = remember(revision) { journalRecords(planner) }
                                            JournalHistory(records, localToday, historyDates, chooseDate, { applyHistoryDates(null) },
                                                onToday = { dateString = null; nav.showTab(0) },
                                                onOpen = { openHistoryRecord(it.id, it.date) })
                                        }
                                    }
                                }
                            }
                        }
                        return@Column
                    }
                    val scroll = if (tab == 0) todayScroll else if (reorderLibrary) libraryReorderScroll else planScroll
                    Column(Modifier.widthIn(max = 680.dp).fillMaxSize().onGloballyPositioned {
                        if (activeDashboard) boardViewport = it.boundsInRoot()
                    }
                        .verticalScroll(scroll).padding(horizontal = if (tab == 0) 0.dp else 24.dp)) {
                        val canReorderLibrary = tab == 1 && scheduleDates == null && reminderQuery.isBlank() && reminderFilter == ReminderFilter.ALL &&
                            items.count { (item, version) -> !planner.isArchived(item, version) } > 1
                        if (tab == 1 && reorderLibrary) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { reorderLibrary = false }, modifier = Modifier.semantics {
                                    contentDescription = "Back"
                                }) { ReminderIcon(ReminderGlyph.BACK) }
                                QuietHeading("Reorder reminders")
                            }
                            Text("Choose the order of your saved schedules.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 12.dp))
                        } else AgendaMasthead(tab, shown, localToday, onDate = { pickDay(shown, onPick = setDate) },
                            onSettings = { nav.navigate(SettingsRoute) },
                            onExport = null,
                            onReorder = if (canReorderLibrary) ({
                                reorderLibrary = true
                                scope.launch { libraryReorderScroll.scrollTo(0) }
                            }) else null,
                            onImport = if (tab == 1) ({
                                nav.navigate(ReminderImportRoute) { launchSingleTop = true }
                            }) else null,
                            onSamples = if (tab == 1 && items.isNotEmpty()) ({ showSamples = true }) else null,
                            dayType = if (tab == 0) ({
                                val type = planner.dayType(shown)
                                AgendaDayType(type, shown >= localToday && type != DayType.WEEKEND,
                                    onSelect = { next -> mutate { planner.setDayType(shown, next) } },
                                    onReset = if (planner.state.officeChanges[shown].orEmpty().isNotEmpty()) {
                                        { mutate { planner.undoOffice(shown) }; Unit }
                                    } else null)
                            }) else null)
                        Column(Modifier.fillMaxWidth().padding(horizontal = if (tab == 0) 24.dp else 0.dp)) {
                            if (tab == 0 && shown != localToday) {
                                TextButton(onClick = { setDate(localToday) },
                                    contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Back to today") }
                            }
                            if (tab == 0) RecoveredBackup(refreshAfterBackupRestore)
                            if (!(tab == 1 && reorderLibrary) && alertItems.isNotEmpty()) {
                                when {
                                    !legacyStore.remindersEnabled -> SetupAction("Alerts are paused", "Resume alerts") { mutate { legacyStore.remindersEnabled = true } }
                                    !notificationsAllowed -> SetupAction("Allow notifications to receive reminders", "Allow notifications", ::allowNotifications)
                                    alertItems.any { live.configs[it.first.id]?.precise == true } && !exactAllowed ->
                                        SetupAction("Alarms need permission", "Allow exact alarms") { openAlarmAccess(context) }
                                    blockedChannel != null -> SetupAction("An alert is muted in Android settings", "Open settings") {
                                        openSystem(context, notificationSettingsIntent(context, blockedChannel))
                                    }
                                }
                            }
                        }

                        when (tab) {
                            0 -> {
                                DayOverview(agenda, past = date < localToday)
                                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                                    TodayAgenda(agenda, localToday, localZone, live,
                                        onOpen = { detail = it }, onDone = { markDone(it) },
                                        onUndo = { id -> mutate {
                                            if (planner.entry(id).outcome in setOf(Outcome.DONE, Outcome.LATE)) planner.report(id, Entry())
                                        } },
                                        onSnooze = { snoozeAlert = it },
                                        added = addedItem.takeIf { addedDay == date.toString() },
                                        draft = inlineDraft,
                                        journalIds = planner.state.journalEntries.keys)
                                    if (agenda.isEmpty() && date >= localToday && !inlineCreate) {
                                        TodayFirstUse(createReminder.takeIf { useFirstReminderButton },
                                            onSamples = { showSamples = true })
                                    }
                                }
                            }
                            1 -> {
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
                                                EmptyLabel("No archived reminders", "Archived schedules will appear here.")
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
                                    ReminderTile(item.id, version.title, clockLabel(version.time), summary,
                                        primary = if (!archived) TileAction("Archive") { archive = item.id } else null,
                                        secondary = TileAction("Delete", destructive = true) { delete = item.id },
                                        onOpen = { nav.editReminder(item.id, localToday) }, category = version.category,
                                        onClone = { nav.navigate(EditReminderRoute(null, localToday.toString(), cloneOf = item.id)) })
                                }
                                if (tiles.isNotEmpty()) {
                                    ReminderBoard(tiles, "reminders", boardOrder, scroll, boardViewport,
                                        allowReorder = reorderLibrary, library = true) {
                                        notice = "Couldn’t save this order."
                                    }
                                }
                                if (!reorderLibrary) {
                                    if (reminderFilter != ReminderFilter.ALL || scheduleDates != null) {
                                        TextButton(onClick = { reminderFilter = ReminderFilter.ALL; scheduleDates = null }) { Text("Clear filter") }
                                    }
                                    if (items.isEmpty() && reminderFilter == ReminderFilter.ALL && reminderQuery.isBlank()) TextButton(onClick = { showSamples = true }) {
                                        Text("Sample routines")
                                        Spacer(Modifier.width(4.dp))
                                        ReminderIcon(ReminderGlyph.NEXT, Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
    if (chooseDates && tab in 1..2) {
        val library = tab == 1
        DateFilterDialog(if (library) scheduleDates else historyDates,
            if (library || journalMode) localToday else selectedHistory, if (library) null else localToday,
            onDismiss = { chooseDates = false }) { dates ->
            chooseDates = false
            if (library) scheduleDates = dates else applyHistoryDates(dates)
        }
    }
    if (tab == 1 && chooseReminderFilter) {
        ChoiceSheet("Filter reminders", reminderFilter, ReminderFilter.entries.map { ReminderChoice(it, it.label) },
            groupBreak = ReminderFilter.OFFICE.ordinal, onDismiss = { chooseReminderFilter = false }, onPick = {
                reminderFilter = it
                chooseReminderFilter = false
            })
    }
    if (tab == 2 && chooseHistoryFilters) {
        ReminderDialog("Filters", onDismiss = { chooseHistoryFilters = false }, footer = {
            if (historyReminder != null || historyFilter != ReminderFilter.ALL || historyDates != null) {
                TextButton(onClick = {
                    historyReminder = null
                    historyFilter = ReminderFilter.ALL
                    if (historyDates != null) applyHistoryDates(null)
                    chooseHistoryFilters = false
                }) { Text("Clear filters") }
            }
            TextButton(onClick = { chooseHistoryFilters = false }) { Text("Done") }
        }) {
            SettingsRow("Filter by reminder", historyItemLabel) {
                chooseHistoryFilters = false
                chooseHistoryReminder = true
            }
            SettingsRow("Filter by date", historyDates?.label() ?: "Any date") {
                chooseHistoryFilters = false
                chooseDates = true
            }
            SettingsRow("Filter by type", historyFilter.label) {
                chooseHistoryFilters = false
                chooseHistoryType = true
            }
        }
    }
    if (tab == 2 && chooseHistoryReminder) {
        val historyChoices = historyCandidates.map { (id, version) ->
            val caption = listOfNotNull("Archived".takeIf { planner.isArchived(id, maxOf(localToday, version.from)) }, ReminderDraft.repeat(version.rule),
                clockLabel(version.time)).joinToString(" · ")
            ReminderChoice<String?>(id, version.title, caption)
        }
        ChoiceSheet("Filter by reminder", historyReminder,
            listOf(ReminderChoice<String?>(null, "All reminders")) + historyChoices,
            onDismiss = { chooseHistoryReminder = false }, onPick = {
                historyReminder = it
                chooseHistoryReminder = false
            })
    }
    if (tab == 2 && chooseHistoryType) {
        ChoiceSheet("Filter by type", historyFilter,
            ReminderFilter.entries.map { ReminderChoice(it, it.label) },
            groupBreak = ReminderFilter.OFFICE.ordinal, onDismiss = { chooseHistoryType = false }, onPick = {
                historyFilter = it
                chooseHistoryType = false
            })
    }
    if (tab == 2 && confirmHistoryExport) {
        ReminderDialog("Export history", onDismiss = { confirmHistoryExport = false }, footer = {
            TextButton(onClick = { confirmHistoryExport = false }) { Text("Cancel") }
            Button(onClick = {
                confirmHistoryExport = false
                runCatching { exportHistory.launch("Daily Reminders history.ics") }
                    .onFailure { scope.launch { snackbar.showSnackbar("Couldn’t open the file picker") } }
            }) { Text("Choose location") }
        }) {
            Text("Reminder history", style = MaterialTheme.typography.titleMedium)
            Text("Calendar file · iCalendar (.ics)", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(historyDates?.let { "Export recorded reminder activity for ${it.label()}. Other filters don’t affect the export." }
                ?: "Export all recorded reminder activity. Android’s file picker will ask where to save it.")
        }
    }
    if (showSamples) ModalBottomSheet(onDismissRequest = { showSamples = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            QuietHeading("Sample routines")
            ReminderSample.entries.forEach { sample ->
                val repeat = ReminderDraft.repeat(RepeatRule(sample.repeat))
                val summary = if (sample.steps.isEmpty()) repeat else "$repeat · ${sample.steps.size} steps"
                AgendaRow(sample.title, summary, clockLabel(sample.time)) {
                    showSamples = false
                    nav.editReminder(null, if (tab == 0) date.coerceAtLeast(localToday) else localToday, sample)
                }
            }
        }
    }
    historyDetail?.takeIf { tab == 2 && action?.second != "report" && journalEditor != it }?.let { id ->
        val recordDay = historyDetailDay?.let(LocalDate::parse) ?: selectedHistory
        val events = QuietPresentation.reminderActivity(live.events, recordDay, localZone).filter { it.first.id == id }
        val occurrence = remember(revision, recordDay, id) { planner.occurrences(recordDay).firstOrNull { it.id == id } }
        val journal = planner.state.journalEntries[id]
        val title = if (journalMode) journal?.titleAtSave ?: historyReminderTitle(planner, id, occurrence)
            else historyReminderTitle(planner, id, occurrence)
        val canLog = occurrence != null && recordDay <= localToday
        ModalBottomSheet(onDismissRequest = ::closeHistoryRecord) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
                QuietHeading(title, dayLabel(recordDay))
                Spacer(Modifier.height(8.dp))
                if (journal != null) OccurrenceJournal(journal) { journalEditor = id }
                val outcome = occurrence?.state?.takeIf { it in setOf(HistoryState.DONE, HistoryState.LATE, HistoryState.SKIPPED) }
                    ?.let(QuietPresentation::stateLabel)
                LabeledRow("Outcome", outcome ?: "No record")
                planner.entry(id).loggedAt?.atZone(localZone)?.let { logged ->
                    val time = clockLabel(logged.toLocalTime())
                    LabeledRow("Logged at", if (logged.toLocalDate() == recordDay) time else "${shortDate(logged.toLocalDate())} · $time")
                }
                occurrence?.actual?.let { LabeledRow("Completed at", clockLabel(it)) }
                if (events.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Alert activity", Modifier.padding(top = 12.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    events.forEach { (event, label) ->
                        LabeledRow(label, clockLabel(event.at.atZone(localZone).toLocalTime()))
                    }
                }
                if (canLog) {
                    Button(onClick = { actionDate = recordDay; action = id to "report" },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Log outcome") }
                }
                TextButton(onClick = ::closeHistoryRecord, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showWeekRecords) "Back to day" else "Back to history")
                }
            }
        }
    }
    detail?.takeIf { journalEditor != it }?.let { id -> rows.firstOrNull { it.id == id }?.let { row ->
        val inOccurrenceActions = occurrenceActionsFor == id
        val simpleDetails = row.version.note.isBlank() && row.version.checklist.isEmpty()
        // Give the actions page its own anchors. Expanding the details sheet
        // before the actions page is measured can leave it at the halfway anchor.
        val sheet = key(id, inOccurrenceActions) {
            rememberModalBottomSheetState(skipPartiallyExpanded = inOccurrenceActions || simpleDetails)
        }
        val config = live.configs[row.itemId]
        val canEdit = row.itemId in planner.state.items && row.itemId !in planner.state.deleted
        val active = id in live.active
        val completed = row.state in setOf(HistoryState.DONE, HistoryState.LATE)
        val canComplete = row.date == localToday && row.state == HistoryState.UNLOGGED &&
            row.scheduled && row.version.kind == ItemKind.ROUTINE
        val lastChange = planner.state.changes[id]?.lastOrNull()
        val hasOccurrenceActions = canEdit && row.date >= localToday &&
            (row.scheduled || lastChange != null)
        fun closeDetail() {
            occurrenceActionsFor = null
            detail = null
        }
        fun editPlacement(kind: String) {
            actionDate = row.date
            action = id to kind
        }
        ModalBottomSheet(
            onDismissRequest = { if (inOccurrenceActions) occurrenceActionsFor = null else closeDetail() },
            sheetState = sheet,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = {
                val expanded = sheet.currentValue == SheetValue.Expanded
                val resize = if (sheet.hasPartiallyExpandedState) {
                    Modifier.clickable(role = Role.Button) {
                        scope.launch { if (expanded) sheet.partialExpand() else sheet.expand() }
                    }
                    .semantics { contentDescription = if (expanded) "Collapse reminder details" else "Expand reminder details" }
                } else Modifier
                Box(Modifier.fillMaxWidth().height(48.dp).then(resize),
                    contentAlignment = Alignment.Center) {
                    BottomSheetDefaults.DragHandle(width = 34.dp, height = 4.dp)
                }
            }
        ) {
            val detailScroll = key(inOccurrenceActions) { rememberScrollState() }
            Column(Modifier.fillMaxWidth().verticalScroll(detailScroll)
                .padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                if (inOccurrenceActions) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { occurrenceActionsFor = null },
                            modifier = Modifier.semantics { contentDescription = "Back" }) {
                            ReminderIcon(ReminderGlyph.BACK)
                        }
                        Text("This occurrence", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    }
                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                    if (lastChange != null) {
                        val label = when (lastChange.kind) {
                            ExceptionKind.MOVE -> "Undo move"
                            ExceptionKind.SKIP -> "Restore schedule"
                            ExceptionKind.EXTRA -> "Remove added occurrence"
                        }
                        FilledTonalButton(
                            onClick = { if (mutate { planner.undoItem(id) }) closeDetail() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text(label) }
                    }
                    OccurrencePlacement(row, if (row.state == HistoryState.SKIPPED) "Skipped" else "Scheduled")
                    if (row.scheduled) {
                        AgendaPanel {
                            SettingsRow("Move this occurrence", grouped = true) { editPlacement("move") }
                            AgendaPanelDivider()
                            SettingsRow("Skip", "Add an optional reason", grouped = true) { editPlacement("skip") }
                            AgendaPanelDivider()
                            SettingsRow("Add another occurrence", grouped = true) { editPlacement("extra") }
                        }
                    }
                    TextButton(onClick = ::closeDetail, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                    return@ModalBottomSheet
                }
                val status = when {
                    active && config?.ringing == true -> "Alarm ringing"
                    active -> "Notification active"
                    completed || row.state == HistoryState.SKIPPED -> QuietPresentation.stateLabel(row.state)
                    config?.enabled == true -> ReminderDraft.label(config)
                    else -> null
                }
                val journal = planner.state.journalEntries[id]
                Text(listOfNotNull(shortDate(row.date), clockLabel(row.time), status).joinToString("  ·  "),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(row.title, Modifier.padding(top = 10.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium)
                row.version.category?.let { CategoryLabel(it, Modifier.padding(top = 12.dp)) }
                if (row.version.checklist.isNotEmpty()) {
                    val checked = planner.state.checkedSteps[id].orEmpty()
                    val total = row.version.checklist.size
                    val progress = if (completed) total else row.version.checklist.count { it in checked }
                    FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Checklist", style = MaterialTheme.typography.titleMedium)
                        Text("$progress of $total steps", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LinearProgressIndicator(progress = { progress.toFloat() / total },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    row.version.checklist.forEach { step ->
                        val checkedStep = completed || step in checked
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = checkedStep, enabled = canComplete, role = Role.Checkbox) { value ->
                                mutate { planner.setStep(id, step, value, Instant.now()) }
                            }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checkedStep, enabled = canComplete, onCheckedChange = null)
                            Text(step, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (row.version.note.isNotBlank()) Text(row.version.note, Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(24.dp))
                val actionButton = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                val buttonShape = RoundedCornerShape(18.dp)
                when {
                    active && config?.ringing == true -> Button(onClick = { closeDetail(); alarmOpen = true },
                        modifier = actionButton, shape = buttonShape) { Text("Alarm controls") }
                    row.version.kind == ItemKind.RITUAL -> {
                        val (rounds, target) = QuietPresentation.rounds(planner.state, row, legacyStore.rounds(row.anchor))
                        ReadingProgress(rounds, target)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { openReading(id, row.date) }, modifier = actionButton, shape = buttonShape) {
                            Text(if (rounds in 1 until target) "Continue reading" else "Open reading")
                        }
                    }
                    canComplete -> Button(onClick = {
                        if (markDone(id) && row.version.checklist.isEmpty()) closeDetail()
                    }, modifier = actionButton, shape = buttonShape) { Text("Mark done") }
                    completed -> FilledTonalButton(onClick = { mutate { planner.report(id, Entry()) } },
                        modifier = actionButton, shape = buttonShape) { Text("Undo completion") }
                }
                if (journal != null) {
                    OccurrenceJournal(journal, preview = true) { journalEditor = id }
                } else if (row.date == localToday && row.state != HistoryState.NOT_SCHEDULED) {
                    AgendaPanel(Modifier.padding(top = 18.dp)) {
                        SettingsRow("Journal", "Add entry", grouped = true) { journalEditor = id }
                    }
                }
                if (active && config?.ringing != true) {
                    AgendaPanel(Modifier.padding(top = 20.dp)) {
                        SettingsRow("Dismiss notification", grouped = true) {
                            if (mutate { bridge.action(id, "stop") }) closeDetail()
                        }
                        AgendaPanelDivider()
                        SettingsRow("Snooze…", grouped = true) {
                            snoozeAlert = live.active[id]
                            closeDetail()
                        }
                    }
                }
                val canLog = row.date <= localToday
                if (hasOccurrenceActions || canEdit || canLog) {
                    AgendaPanel(Modifier.padding(top = 20.dp)) {
                        if (hasOccurrenceActions) SettingsRow("Move or skip", "Only this occurrence", grouped = true) {
                            snackbar.currentSnackbarData?.dismiss()
                            occurrenceActionsFor = id
                        }
                        if (canEdit) {
                            if (hasOccurrenceActions) AgendaPanelDivider()
                            SettingsRow("Edit reminder", "Saved schedule", grouped = true) {
                                scope.launch {
                                    sheet.hide()
                                    closeDetail()
                                    nav.editReminder(row.itemId, localToday)
                                }
                            }
                        }
                        if (canLog) {
                            if (hasOccurrenceActions || canEdit) AgendaPanelDivider()
                            SettingsRow("Log outcome", "Record what happened", grouped = true) {
                                closeDetail()
                                editPlacement("report")
                            }
                        }
                    }
                }
                TextButton(onClick = ::closeDetail,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) {
                    Text(if (completed && row.version.checklist.isNotEmpty()) "Back to Today" else "Close")
                }
            }
        }
    } }
    journalEditor?.takeIf { id -> tab == 0 && detail == id || tab == 2 && historyDetail == id }?.let { id ->
        planner.journalOccurrence(id)?.let { occurrence ->
            key(id) {
                JournalEditor(occurrence, planner.state.journalEntries[id], onClose = { journalEditor = null },
                    onSave = { text ->
                        runCatching { planner.saveJournalEntry(id, text, Instant.now()); revision++ }.isSuccess
                    }, onDelete = {
                        runCatching {
                            planner.deleteJournalEntry(id)
                            revision++
                            if (tab == 2 && journalMode) closeHistoryRecord()
                        }.isSuccess
                    })
            }
        }
    }
    snoozeAlert?.let { alert ->
        ReminderDialog("Snooze reminder", onDismiss = { snoozeAlert = null }, footer = {
            TextButton(onClick = { snoozeAlert = null }) { Text("Cancel") }
        }) {
            SnoozeOptions { until ->
                runCatching { bridge.snooze(alert, until) }.onSuccess {
                    revision++
                    snoozeAlert = null
                }.onFailure { notice = it.message ?: "Couldn’t snooze reminder." }
            }
        }
    }
    if(alarmOpen) AlarmControls(bridge,onDismiss={alarmOpen=false},onNotice={notice=it},onChange={revision++},onOpen={alert ->
        planner.refresh()
        val row=planner.occurrences(alert.day).first {it.id==alert.id}
        nav.showTab(0)
        if (row.version.kind == ItemKind.RITUAL) openReading(row.id, row.date) else detail = row.id
        dateString = alert.day.toString()
        revision++
        alarmOpen = false
    })
    val settingsScreen: @Composable () -> Unit = {
        QuietRoute("Settings", { nav.popBackStack() }, activeSession, { alarmOpen = true }, largeHeader = true) {
            AgendaPanel {
                SettingsRow("Appearance", appearance.label, grouped = true) {
                    nav.navigate(SettingsCategoryRoute(SettingsCategory.APPEARANCE))
                }
                AgendaPanelDivider()
                SettingsRow("Alerts & sounds", if (preferences.get(RhythmStore.REMINDERS_KEY) == "false") "Alerts paused" else "Alerts on",
                    grouped = true) {
                    nav.navigate(SettingsCategoryRoute(SettingsCategory.ALERTS))
                }
                AgendaPanelDivider()
                SettingsRow("Schedule & calendar", planner.dayType(localToday).label, grouped = true) {
                    nav.navigate(SettingsCategoryRoute(SettingsCategory.SCHEDULE))
                }
            }
            AgendaPanel {
                SettingsRow("Data & backup", "On this device", grouped = true) {
                    nav.navigate(SettingsCategoryRoute(SettingsCategory.BACKUP))
                }
            }
        }
    }
    val settingsCategoryScreen: @Composable (SettingsCategory) -> Unit = { category ->
        QuietRoute(category.title, { nav.popBackStack() }, activeSession, { alarmOpen = true }, largeHeader = true) {
            when (category) {
                SettingsCategory.APPEARANCE -> {
                    val todayPreview = remember(localToday, revision, storageRevision) {
                        planner.occurrences(localToday).filter { it.visibleOnAgenda(planner.state.deleted[it.itemId]) }
                    }
                    DayOverview(todayPreview, past = false, horizontalPadding = 0.dp)
                    AgendaPanel(Modifier.selectableGroup()) {
                        Appearance.entries.forEachIndexed { index, option ->
                            if (index > 0) AgendaPanelDivider()
                            val selected = appearance == option
                            SettingsRow(option.label, if (selected) "Selected" else option.description,
                                selection = selected, enabled = onAppearanceChange != null, grouped = true) {
                                runCatching { onAppearanceChange?.invoke(option) }
                                    .onFailure { notice = "Couldn’t save appearance. Try again." }
                            }
                        }
                    }
                }
                SettingsCategory.ALERTS -> {
                    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
                    var showDelivery by rememberSaveable { mutableStateOf(false) }
                    var showSnooze by rememberSaveable { mutableStateOf(false) }
                    val selectedSnooze = preferences.get(SNOOZE_PREFERENCE)
                    val currentSnooze = if (selectedSnooze == ASK_SNOOZE) ASK_SNOOZE else preferredSnooze(preferences).toString()
                    val snoozeOptions = listOf("5" to "5 minutes", "10" to "10 minutes", ASK_SNOOZE to "Choose each time")
                    val showTitles = remember(storageRevision) { AlarmTitlePrivacy.showOnLockScreen(preferences) }
                    AgendaPanel {
                        val paused = preferences.get(RhythmStore.REMINDERS_KEY) == "false"
                        SettingsSwitch("Pause alerts", if (paused) "On" else "Off", checked = paused) { pause ->
                            mutate { legacyStore.remindersEnabled = !pause }
                        }
                        AgendaPanelDivider()
                        SettingsRow("Default snooze", snoozeOptions.firstOrNull { it.first == currentSnooze }?.second
                            ?: "${preferredSnooze(preferences)} minutes", grouped = true) { showSnooze = true }
                        AgendaPanelDivider()
                        SettingsSwitch("Show alarm names on lock screen", "Notes and checklist steps stay private.", showTitles) { enabled ->
                            AlarmTitlePrivacy.setShowOnLockScreen(preferences, enabled)
                        }
                    }
                    Text("Android access", Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AgendaPanel {
                        SettingsRow("Notifications", if (notificationsAllowed) "Allowed in Android" else "Permission needed",
                            grouped = true) {
                            openSystem(context, notificationSettingsIntent(context, null))
                        }
                        AgendaPanelDivider()
                        val deliveryNeedsSetup = !exactAllowed || Build.VERSION.SDK_INT >= 34 && !manager.canUseFullScreenIntent()
                        SettingsRow("Android alarm permissions",
                            if (deliveryNeedsSetup) "Setup needed" else "Exact alarms, display access and battery",
                            grouped = true) {
                            showDelivery = true
                        }
                        AgendaPanelDivider()
                        SettingsRow("Alarm diagnostics", "Setup and delivery history", grouped = true) { showDiagnostics = true }
                    }
                    if (showSnooze) ReminderDialog("Default snooze", onDismiss = { showSnooze = false }, footer = {
                        Button(onClick = { showSnooze = false }) { Text("Done") }
                    }) {
                        Column(Modifier.selectableGroup()) {
                            snoozeOptions.forEach { (value, label) ->
                                SettingsRow(label, selection = currentSnooze == value) {
                                    mutate { preferences.put(SNOOZE_PREFERENCE, value) }
                                }
                            }
                        }
                    }
                    if (showDelivery) ReminderDialog("Alarm access", onDismiss = { showDelivery = false }, footer = {
                        TextButton(onClick = { showDelivery = false }) { Text("Done") }
                    }) {
                        if (Build.VERSION.SDK_INT >= 31) {
                            SettingsRow("Exact alarms", if (exactAllowed) "Allowed" else "Permission needed") { openAlarmAccess(context) }
                        }
                        if (Build.VERSION.SDK_INT >= 34) {
                            SettingsRow("Lock-screen alarms", if (manager.canUseFullScreenIntent()) "Allowed" else "Permission needed") {
                                openSystem(context, alarmAccessIntent(context, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT))
                            }
                        }
                        AlarmOverlayAccessRow()
                        val power = context.getSystemService(android.os.PowerManager::class.java)
                        SettingsRow("Battery optimization",
                            if (power.isIgnoringBatteryOptimizations(context.packageName)) "Unrestricted" else "Managed by Android") {
                            openSystem(context, systemActivity(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
                        }
                    }
                    if (showDiagnostics) AlarmDiagnosticsDialog(bridge, planner, onDismiss = { showDiagnostics = false })
                }
                SettingsCategory.SCHEDULE -> {
                    var officePattern by rememberSaveable { mutableStateOf(false) }
                    var overrideDate by rememberSaveable { mutableStateOf<String?>(null) }
                    val dayType = planner.dayType(localToday)
                    AgendaPanel {
                        Box(Modifier.padding(horizontal = 18.dp)) { LabeledRow("Day type", dayType.label) }
                        AgendaPanelDivider()
                        SettingsRow("Usual office days", "Edit weekly pattern", grouped = true) { officePattern = true }
                        AgendaPanelDivider()
                        SettingsRow("Day-type overrides", "Choose dates", grouped = true) {
                            val eligible: (LocalDate) -> Boolean = { it >= localToday && it.dayOfWeek.value <= DayOfWeek.FRIDAY.value }
                            val firstWeekday = generateSequence(localToday) { it.plusDays(1) }.first(eligible)
                            pickDay(firstWeekday, isSelectable = eligible, unavailableMessage = "Choose today or a future weekday.") {
                                overrideDate = it.toString()
                            }
                        }
                    }
                    CalendarSettings(revision)
                    if (officePattern) OfficePatternDialog(planner, onDismiss = { officePattern = false },
                        onSave = { days -> if (mutate { planner.editOffice(days) }) officePattern = false })
                    overrideDate?.let { rawDate ->
                        val start = LocalDate.parse(rawDate)
                        OfficeExceptionDialog(start, onDismiss = { overrideDate = null },
                            onSave = { end, choice, reason ->
                                if (mutate { planner.changeOffice(start, end, choice, reason, weekdaysOnly = true) }) overrideDate = null
                            },
                            onUndo = if (planner.state.officeChanges[start].orEmpty().isEmpty()) null else {
                                { if (mutate { planner.undoOffice(start) }) overrideDate = null }
                            })
                    }
                }
                SettingsCategory.BACKUP -> BackupSettings(refreshAfterBackupRestore)
            }
        }
    }
    val editorScreen: @Composable (EditReminderRoute) -> Unit = { route ->
        val itemId = route.item
        val item = itemId?.let { planner.state.items[it] }
        val newDay = LocalDate.parse(route.date).coerceAtLeast(localToday)
        val sample = route.sample?.let(ReminderSample::valueOf)
        val sourceId = itemId ?: route.cloneOf
        val source = sourceId?.let { planner.state.items[it] }?.takeUnless { it.id in planner.state.deleted }
        val sourceVersion = source?.let { it.at(newDay) ?: it.versions.minByOrNull(PlanVersion::from) }
        val initial = remember(route, sourceVersion, newDay) {
            if (route.cloneOf != null) sourceVersion?.let { ReminderDraft.clone(it, Instant.now().atZone(localZone)) }
            else sourceVersion ?: sample?.draft(newDay)
        }
        val archived = item != null && initial != null && planner.isArchived(item, initial)
        val fromInline = route.draftTitle != null
        val savedAlert = sourceId?.let { bridge.config(it) }
            ?: GentleConfig(enabled = sample == null && !route.draftAnytime)
        ReminderEditorScreen(initial, itemId != null, newDay, savedAlert, bridge, activeSession, { alarmOpen = true },
            onDismiss = { nav.popBackStack() },
            onArchive = itemId?.takeIf { initial != null && !archived }?.let { id -> { archive = id } },
            onDelete = itemId?.let { id -> { delete = id } },
            onRestore = itemId?.takeIf { item != null && initial?.archived == true && !planner.isCompletedOneTime(item, initial) }?.let { id ->
                {
                    if (mutate { planner.restore(id, maxOf(requireNotNull(item).created, localToday)) }) {
                        nav.popBackStack()
                        scope.launch { snackbar.showSnackbar("Reminder restored") }
                    }
                }
            },
            onAndroidSound = itemId?.let { id -> { openSystem(context, notificationSettingsIntent(context, AndroidLivePlatform.channel(id))) } },
            initialCalendar = source?.calendar ?: CalendarSharing(),
            onSaveCalendar = { enabled, now ->
                val id = requireNotNull(itemId)
                planner.setCalendarSharing(id, enabled, now)
                revision++
                nav.popBackStack()
                nav.currentBackStackEntry?.let {
                    saveFeedback = ReminderSaveFeedback(it.id, ReminderSaveNotice.UPDATED, id, newDay)
                }
                runCatching { CalendarSync.publishSoon(context) }
                    .onFailure { notice = "Saved. Calendar sync needs attention. Review Settings." }
            },
            onSave = { version, reminder, dateChanged, calendar ->
                saveReminder(version, reminder, itemId, fromInline, dateChanged, calendar) {
                    nav.popBackStack()
                    if (route.cloneOf != null && nav.currentDestination?.hasRoute<EditReminderRoute>() == true) nav.popBackStack()
                }
            },
            archived = archived,
            onClone = item?.takeIf { it.id !in planner.state.deleted }?.let { sourceItem ->
                { nav.navigate(EditReminderRoute(null, localToday.toString(), cloneOf = sourceItem.id)) }
            },
            inlineTitle = route.draftTitle,
            inlineTime = route.draftTime?.let(LocalTime::parse),
            now = { Instant.now().atZone(localZone) },
            previewNow = now.atZone(localZone))
    }

    val destructiveId = delete ?: archive
    destructiveId?.let { id ->
        val deleting = delete != null
        val item = planner.state.items[id]
        val name = item?.let { it.at(localToday) ?: it.versions.minByOrNull { version -> version.from } }?.title
        val close = { delete = null; archive = null }
        val verb = if (deleting) "Delete" else "Archive"
        ReminderDialog("$verb reminder?", onDismiss = close, footer = {
            TextButton(onClick = close) { Text("Cancel") }
            Button(onClick = {
                if (mutate {
                    if (deleting) planner.delete(id)
                    else planner.archive(id, maxOf(requireNotNull(item).created, localToday))
                }) {
                    close()
                    if (nav.currentDestination?.hasRoute<EditReminderRoute>() == true) nav.popBackStack()
                    detail = null
                    scope.launch { snackbar.showSnackbar(if (deleting) "Reminder deleted" else "Reminder archived") }
                }
            }, colors = if (deleting) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors()) { Text(verb) }
        }) {
            Text(if (deleting) "${name ?: "This reminder"} and its upcoming alerts will be removed. Past activity stays in History."
                else "${name ?: "This reminder"} will leave your active schedules. Logged activity stays in Today and History.")
        }
    }

    action?.let { (id, kind) ->
        fun closeAction() {
            action = null
            actionDate = null
        }
        ItemActionDialog(planner, id, actionDate ?: date, kind, onDismiss = ::closeAction, onApply = { block ->
            mutate(block).also { saved ->
                if (saved) {
                    closeAction()
                    if (kind != "report") {
                        val changes = planner.state.changes[id].orEmpty()
                        detail = null
                        occurrenceActionsFor = null
                        scope.launch {
                            if (kind == "move" && tab == 0 && planner.occurrences(date).none { row ->
                                    row.visibleOnAgenda(planner.state.deleted[row.itemId])
                                }) {
                                todayScroll.scrollTo(0)
                            }
                            snackbar.currentSnackbarData?.dismiss()
                            val result = when (kind) {
                                "move" -> "Occurrence moved"
                                "skip" -> "Occurrence skipped"
                                else -> "Occurrence added"
                            }
                            val reversal = when (kind) {
                                "move" -> "Undo move"
                                "skip" -> "Restore schedule"
                                else -> null
                            }
                            if (snackbar.showSnackbar(result, reversal, duration = SnackbarDuration.Long) ==
                                SnackbarResult.ActionPerformed) {
                                mutate {
                                    if (planner.state.changes[id].orEmpty() == changes) planner.undoItem(id)
                                }
                            }
                        }
                    }
                }
            }
        })
    }
    val ritualScreen: @Composable (RitualRoute) -> Unit = { route ->
        val id = route.occurrence
        val readingDay = route.day?.let(LocalDate::parse)
            ?: planner.state.changes[id]?.lastOrNull()?.date ?: FlexiblePlanner.parts(id).second
        val occurrence = remember(revision, id, readingDay) {
            planner.occurrences(readingDay).firstOrNull { it.id == id }
        }
        val leaveReader: () -> Unit = {
            dateString = readingDay.toString()
            nav.popBackStack()
        }
        BackHandler(onBack = leaveReader)
        planner.state.rituals[id]?.let { content ->
            val canLog = readingDay <= localToday && occurrence?.scheduled == true &&
                occurrence.state == HistoryState.UNLOGGED
            RitualReading(content, readingDay, occurrence?.time, occurrence?.state,
                onBack = leaveReader, onDone = if (canLog) ({ markDone(id) }) else null, onRound = { delta -> mutate {
                    planner.refresh()
                    val latest = planner.state.rituals.getValue(id)
                    planner.setRounds(id, (latest.rounds + delta).coerceIn(0, latest.target))
                } }, alarmActive = activeSession, onAlarm = { alarmOpen = true })
        }
    }
    val dashboardContent by rememberUpdatedState(dashboard)
    val settingsContent by rememberUpdatedState(settingsScreen)
    val settingsCategoryContent by rememberUpdatedState(settingsCategoryScreen)
    val editorContent by rememberUpdatedState(editorScreen)
    val ritualContent by rememberUpdatedState(ritualScreen)
    val readingDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    CompositionLocalProvider(LocalActiveAlarmTitle provides activeAlarmTitle) {
        NavHost(nav, startDestination = TodayRoute,
            enterTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeIn(tween(160)) + if (direction == null) slideInVertically(tween(200)) { it / 20 }
                else slideInHorizontally(tween(200)) { direction * readingDirection * it / 15 }
            },
            exitTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeOut(tween(120)) + if (direction == null) ExitTransition.None
                else slideOutHorizontally(tween(165)) { -direction * readingDirection * it / 22 }
            },
            popEnterTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeIn(tween(150)) + if (direction == null) EnterTransition.None
                else slideInHorizontally(tween(185)) { direction * readingDirection * it / 15 }
            },
            popExitTransition = {
                val direction = agendaRouteDirection(initialState.destination, targetState.destination)
                fadeOut(tween(115)) + if (direction == null) slideOutVertically(tween(160)) { it / 20 }
                else slideOutHorizontally(tween(160)) { -direction * readingDirection * it / 22 }
            }) {
            composable<TodayRoute> { dashboardContent(0, it.id) }
            composable<RemindersRoute> { dashboardContent(1, it.id) }
            composable<ReminderImportRoute> {
                ReminderImportScreen(activeSession, { alarmOpen = true }, onBack = { nav.popBackStack() }, onToday = {
                    dateString = null
                    nav.navigate(TodayRoute) { popUpTo<RemindersRoute>() }
                })
            }
            composable<HistoryRoute> { dashboardContent(2, it.id) }
            composable<SettingsRoute> { settingsContent() }
            composable<SettingsCategoryRoute> { settingsCategoryContent(it.toRoute<SettingsCategoryRoute>().category) }
            composable<EditReminderRoute> { editorContent(it.toRoute()) }
            composable<RitualRoute> { ritualContent(it.toRoute()) }
        }
    }
    notice?.let { message ->
        ReminderDialog("Daily Reminders", onDismiss = { notice = null }, footer = {
            TextButton(onClick = { notice = null }) { Text("OK") }
        }) { Text(message) }
    }
}

private fun agendaRouteDirection(from: NavDestination, to: NavDestination): Int? {
    fun tab(destination: NavDestination): Int? = when {
        destination.hasRoute<TodayRoute>() -> 0
        destination.hasRoute<RemindersRoute>() -> 1
        destination.hasRoute<HistoryRoute>() -> 2
        else -> null
    }
    val previous = tab(from)
    val next = tab(to)
    return when {
        previous != null && next != null -> next.compareTo(previous)
        from.hasRoute<SettingsRoute>() && to.hasRoute<SettingsCategoryRoute>() -> 1
        from.hasRoute<SettingsCategoryRoute>() && to.hasRoute<SettingsRoute>() -> -1
        else -> null
    }
}

private fun openAlarmAccess(context: android.content.Context) {
    if (Build.VERSION.SDK_INT >= 31) openSystem(context, systemActivity(context,
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))))
}

@Composable
internal fun SettingsRow(title: String, supporting: String? = null, selection: Boolean? = null,
                         enabled: Boolean = true, grouped: Boolean = false, onClick: () -> Unit) {
    val action = if (selection == null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    else Modifier.selectable(selected = selection, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = if (grouped) 72.dp else 56.dp).then(action)
        .padding(horizontal = if (grouped) 18.dp else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsRowLabel(title, supporting, Modifier.weight(1f))
        when {
            selection != null && grouped -> {
                val tint = when {
                    !enabled -> colors.onSurfaceVariant
                    selection -> colors.tertiary
                    else -> colors.primary
                }
                CompositionLocalProvider(LocalContentColor provides tint) {
                    ReminderIcon(if (selection) ReminderGlyph.COMPLETE else ReminderGlyph.PENDING, Modifier.size(24.dp))
                }
            }
            selection != null -> RadioButton(selected = selection, onClick = null, enabled = enabled)
            else -> CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                ReminderIcon(ReminderGlyph.NEXT, Modifier.size(if (grouped) 20.dp else 24.dp))
            }
        }
    }
    if (!grouped) HorizontalDivider(color = colors.outlineVariant)
}

@Composable
internal fun SettingsSwitch(title: String, supporting: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).toggleable(value = checked, role = Role.Switch,
        onValueChange = onChange).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsRowLabel(title, supporting, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsRowLabel(title: String, supporting: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        supporting?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun OfficePatternDialog(planner: FlexiblePlanner, onDismiss: () -> Unit, onSave: (Set<DayOfWeek>) -> Unit) {
    var selectedDays by rememberSaveable {
        val days = planner.state.office.filter { it.from <= LocalDate.now() }.maxByOrNull { it.from }?.weekdays.orEmpty()
        mutableStateOf(days.map(DayOfWeek::getValue).toIntArray())
    }
    ReminderDialog("Usual office days", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(onClick = { onSave(selectedDays.map(DayOfWeek::of).toSet()) }) { Text("Save weekdays") }
    }) {
        Text("Choose the weekdays you work at the office.")
        DayOfWeek.entries.forEach { day ->
            val selectable = day.value <= DayOfWeek.FRIDAY.value
            val checked = selectable && day.value in selectedDays
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = selectable, role = Role.Checkbox, onValueChange = {
                selectedDays = if (it) selectedDays + day.value else selectedDays.filter { value -> value != day.value }.toIntArray()
            }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Checkbox(checked, onCheckedChange = null, enabled = selectable)
                Text(day.getDisplayName(TextStyle.FULL, Locale.getDefault()))
            }
        }
    }
}

@Composable
private fun OfficeExceptionDialog(date: LocalDate, onDismiss: () -> Unit,
                                  onSave: (LocalDate, OfficeChoice, String) -> Unit, onUndo: (() -> Unit)?) {
    var choice by rememberSaveable(date) { mutableStateOf(OfficeChoice.OFF) }
    var endDate by rememberSaveable(date) { mutableStateOf(date.toString()) }
    val end = LocalDate.parse(endDate)
    var reason by rememberSaveable { mutableStateOf("") }
    val pickDay = LocalPickDay.current
    val valid = end >= date && end <= date.plusDays(365)
    val count = if (valid) (date.toEpochDay()..end.toEpochDay()).count { LocalDate.ofEpochDay(it).dayOfWeek.value <= 5 } else 0
    ReminderDialog("Day-type override", onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        Button(enabled = valid && count > 0, onClick = { onSave(end, choice, reason) }) { Text("Apply") }
    }) {
        Text("Temporarily change which routines appear on these weekdays.")
        val choices = listOf(OfficeChoice.ON to "At the office", OfficeChoice.OFF to "Work from home",
            OfficeChoice.LEAVE to "Leave", OfficeChoice.USUAL to "Use usual day")
        for ((value, label) in choices) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(choice == value,
                onClick = { choice = value }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioButton(choice == value, onClick = null)
                Text(label)
            }
        }
        LabeledRow("From", shortDate(date))
        EditorButton("Through", shortDate(end), Modifier.fillMaxWidth(), showChevron = true) {
            pickDay(end, isSelectable = { it >= date && it <= date.plusDays(365) },
                unavailableMessage = "Choose an end date within a year of the start.") { endDate = it.toString() }
        }
        OutlinedTextField(reason, { reason = it.take(256) }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth())
        Text(if (!valid) "Choose an end date within a year of the start."
            else if (count == 1) "Applies to 1 weekday" else "Applies to $count weekdays",
            style = MaterialTheme.typography.bodySmall)
        onUndo?.let { TextButton(onClick = it) { Text("Restore usual schedule") } }
    }
}

@Composable
private fun OccurrencePlacement(row: PlannedOccurrence, label: String, supporting: String? = null) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 10.dp), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(dayLabel(row.date), style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(clockLabel(row.time), supporting).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ItemActionDialog(planner: FlexiblePlanner, id: String, date: LocalDate, kind: String,
                             onDismiss: () -> Unit, onApply: (() -> Unit) -> Boolean) {
    val occurrence = planner.occurrences(date).firstOrNull { it.id == id }
    var target by rememberSaveable { mutableStateOf(date.toString()) }
    val prior = planner.entry(id)
    var time by rememberSaveable {
        mutableStateOf((if (kind == "report") prior.actual else occurrence?.time)?.toString().orEmpty())
    }
    var reason by rememberSaveable { mutableStateOf("") }
    val initialOutcome = if (prior.outcome == Outcome.LATE) Outcome.DONE else prior.outcome
    val logged = prior.loggedAt?.takeIf { initialOutcome == Outcome.DONE }?.atZone(ZoneId.systemDefault())
    var outcome by rememberSaveable { mutableStateOf(initialOutcome) }
    var clear by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    val pickDay = LocalPickDay.current
    val title = when (kind) {
        "move" -> "Move occurrence"
        "extra" -> "Add occurrence"
        "skip" -> "Skip occurrence"
        else -> "Log outcome"
    }
    val confirmLabel = when (kind) {
        "skip" -> "Skip this occurrence"
        "report" -> "Save outcome"
        else -> title.substringBefore(' ')
    }
    ReminderDialog(title, onDismiss, footer = {
        TextButton(onClick = onDismiss) { Text(if (kind == "skip") "Keep scheduled" else "Cancel") }
        val unchangedPlacement = kind == "move" && target == date.toString() &&
            time == occurrence?.time?.toString().orEmpty()
        Button(enabled = !unchangedPlacement && (kind != "report" || outcome != Outcome.UNLOGGED), onClick = {
            val actual = time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
            onApply {
                when (kind) {
                    "skip" -> planner.skip(id, reason)
                    "move" -> planner.move(id, LocalDate.parse(target), actual)
                    "extra" -> planner.addExtra(FlexiblePlanner.parts(id).first, LocalDate.parse(target), actual)
                    "report" -> {
                        val completedAt = actual.takeIf { outcome == Outcome.DONE }
                        if (outcome != initialOutcome || completedAt != prior.actual) {
                            val loggedAt = prior.loggedAt.takeIf { outcome == initialOutcome } ?: Instant.now()
                            planner.report(id, Entry(outcome, completedAt, loggedAt))
                        }
                    }
                }
            }
        }) { Text(confirmLabel) }
    }) {
        if (kind != "report" && occurrence != null) {
            Text(occurrence.title, style = MaterialTheme.typography.titleLarge)
            when (kind) {
                "move" -> OccurrencePlacement(occurrence, "Currently scheduled")
                "skip" -> OccurrencePlacement(occurrence, "This occurrence")
                "extra" -> OccurrencePlacement(occurrence, "Original occurrence", "Stays scheduled")
            }
        }
        if (kind == "report") {
            listOf(Outcome.DONE to "Done", Outcome.SKIPPED to "Skipped").forEach { (value, label) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(outcome == value, onClick = { outcome = value }, role = Role.RadioButton),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(outcome == value, onClick = null)
                    Text(label)
                }
            }
            if (prior.outcome != Outcome.UNLOGGED) TextButton(onClick = { clear = true }) { Text("Clear outcome") }
        }
        if (kind == "move" || kind == "extra") {
            val day = LocalDate.parse(target)
            EditorButton("Date", shortDate(day), Modifier.fillMaxWidth(), showChevron = true) {
                pickDay(day) { target = it.toString() }
            }
        }
        if (kind == "move" || kind == "extra" || kind == "report" && outcome == Outcome.DONE) {
            val label = if (kind == "report") "Completed at" else "Time"
            val value = time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
            val display = when {
                kind != "report" || value != null -> clockLabel(value)
                initialOutcome != Outcome.DONE -> "When I save"
                logged == null -> "No time recorded"
                logged.toLocalDate() == date -> clockLabel(logged.toLocalTime())
                else -> "${shortDate(logged.toLocalDate())} · ${clockLabel(logged.toLocalTime())}"
            }
            EditorButton(label, display,
                Modifier.fillMaxWidth(), showChevron = true) { pickTime = true }
        }
        if (kind == "skip") OutlinedTextField(reason, { reason = it.take(256) }, label = { Text("Reason (optional)") },
            modifier = Modifier.fillMaxWidth())
    }
    if (pickTime) ReminderTimePicker(time.takeIf(String::isNotBlank)?.let(LocalTime::parse)
        ?: logged?.toLocalTime()?.takeIf { kind == "report" } ?: LocalTime.now(),
        onDismiss = { pickTime = false }, onAnytime = { time = ""; pickTime = false },
        anytimeLabel = when {
            kind != "report" -> "Anytime"
            logged == null -> "When I save"
            else -> "Use logged time"
        },
        onTime = { time = it.toString(); pickTime = false })
    if (clear) ReminderDialog("Clear this outcome?", { clear = false }, footer = {
        TextButton(onClick = { clear = false }) { Text("Cancel") }
        Button(onClick = { if (onApply { planner.report(id, Entry()) }) clear = false }) { Text("Clear outcome") }
    }) { Text("This clears the recorded outcome and completion time.") }
}

@Composable
internal fun FlexiblePlannerLab(onExit:()->Unit) { ReminderDateHost { DailyRhythmApp() } }
