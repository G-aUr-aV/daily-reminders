package dev.gaurav.dailyrhythm

import android.content.Context
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import java.time.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Scoped to MainActivity's composition. The planner remains the source of truth.
 * Every write refreshes the cached view before running its guard or action. */
internal class ReminderSession(
    val context: Context,
    private val source: FlexiblePlanner,
    val nav: NavHostController,
    val scope: CoroutineScope,
    val selection: ReminderSelection,
    private val ringing: State<RingingSnapshot?>
) {
    val preferences = Preferences(context)
    val legacyStore = RhythmStore(preferences)
    val bridge = LiveReminders(context)
    val snackbar = SnackbarHostState()
    val activeSession get() = ringing.value != null
    val currentAlert get() = ringing.value?.alerts?.firstOrNull()
    var alarmOpen by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var snoozeAlert by mutableStateOf<LiveAlert?>(null)
    var saveFeedback by mutableStateOf<ReminderSaveFeedback?>(null)
    var revision by mutableIntStateOf(0)
    var now by mutableStateOf(Instant.now())
    var localToday by mutableStateOf(LocalDate.now())
    var localZone by mutableStateOf(ZoneId.systemDefault())
    // The in-memory planner uses immutable snapshots, but is not itself a Compose state object.
    // Observing revision here also updates detail sheets whose row ID did not change.
    val planner: FlexiblePlanner
        get() {
            revision
            return source
        }
    val date get() = selection.day ?: localToday
    val live: LiveState by derivedStateOf {
        // Reading revision invalidates the bridge snapshot after storage or clock changes.
        revision
        bridge.state()
    }

    fun mutate(block: () -> Unit): Boolean {
        try {
            planner.refresh()
            block()
            revision++
        } catch (_: Exception) {
            notice = "Couldn’t save. Your previous data is still here."
            return false
        }
        runCatching {
            bridge.sync()
            planner.refresh()
        }.onFailure { notice = "Saved. Check reminder delivery in Settings." }
        publishCalendar()
        return true
    }

    fun publishCalendar() {
        runCatching { CalendarSync.publishSoon(context) }
            .onFailure { notice = "Saved. Calendar sync needs attention. Review Settings." }
    }

    fun refreshAfterBackupRestore() {
        planner.refresh()
        revision++
        publishCalendar()
    }

    fun showConfirmation(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, withDismissAction = true)
        }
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
            selection.detail = null
        } catch (_: Exception) {
            notice = "Couldn’t open the reading. Nothing was reset."
        }
    }
}

@Composable
internal fun ReminderSession.ObserveReminders() {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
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
                if (nextDay != localToday || nextZone != localZone) {
                    runCatching { bridge.sync() }
                    revision++
                }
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
    DisposableEffect(nav) {
        val listener = NavController.OnDestinationChangedListener { controller, _, _ ->
            if (saveFeedback?.entryId != controller.currentBackStackEntry?.id) saveFeedback = null
        }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }
}
