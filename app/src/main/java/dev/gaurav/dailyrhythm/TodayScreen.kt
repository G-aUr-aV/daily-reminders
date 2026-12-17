package dev.gaurav.dailyrhythm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.time.*

@Composable
internal fun ReminderSession.TodayScreen(scroll: ScrollState, access: AlertAccessState, activeDashboard: Boolean) {
    val pickDay = LocalPickDay.current
    val shown = date
    val schedules = activeSchedules()
    val agenda = remember(revision, shown) {
        planner.agenda(shown)
    }
    val weekProgress: (LocalDate) -> List<DayProgress> = remember(revision, localToday) {
        { first ->
            List(7) { offset ->
                val day = first.plusDays(offset.toLong())
                planner.agenda(day).progress(day < localToday)
            }
        }
    }
    val pending = selection.quick
    val draft = pending?.takeIf { it.day == shown || selection.day == null && it.day < shown }
    fun setDate(next: LocalDate) {
        if (next != shown) {
            selection.added = null
            snackbar.currentSnackbarData?.dismiss()
        }
        selection.day = next.takeUnless { it == localToday }
    }
    val createReminder: () -> Unit = {
        when {
            pending != null -> setDate(pending.day.coerceAtLeast(localToday))
            shown < localToday -> nav.editReminder(null, localToday)
            else -> {
                selection.quick = QuickDraft(shown)
                selection.added = null
            }
        }
    }
    BackHandler(enabled = activeDashboard && draft != null && !draft.pickingTime) { selection.quick = null }
    if (activeDashboard && draft?.pickingTime == true) {
        QuickTimePicker(draft)
        return
    }
    val inlineDraft: (@Composable () -> Unit)? = when {
        draft != null -> ({ QuickCapture(draft, access) })
        pending != null -> ({
            TextButton(onClick = createReminder) {
                Text("Resume draft for ${shortDate(pending.day)}")
            }
        })
        else -> null
    }
    val useFirstReminderButton = agenda.isEmpty() && shown >= localToday && pending == null &&
        LocalDensity.current.fontScale < 1.35f && LocalConfiguration.current.screenHeightDp >= 640
    val add = createReminder.takeIf { pending == null && !useFirstReminderButton }
    var weekOpen by rememberSaveable { mutableStateOf(false) }
    DashboardFrame(0, activeDashboard, onCreate = add) {
        TodayPanes(scroll, overview = {
            DayOverview(shown, localToday, agenda.progress(shown < localToday),
                expanded = weekOpen, onToggleWeek = { weekOpen = !weekOpen },
                onDate = { pickDay(shown, onPick = ::setDate) }, selectDay = ::setDate,
                onSettings = { nav.navigate(SettingsRoute) }, weekProgress = weekProgress)
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                if (shown != localToday) {
                    TextButton(onClick = { setDate(localToday) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Text("Back to today")
                    }
                }
                RecoveredBackup(::refreshAfterBackupRestore)
                AlertSetup(access, schedules)
            }
        }) {
            Column(Modifier.fillMaxWidth().padding(start = 21.dp, end = 18.dp)) {
                TodayAgenda(agenda, localToday, localZone, live,
                    onOpen = { selection.detail = it }, onDone = { markDone(it) },
                    onUndo = { id -> mutate {
                        if (planner.entry(id).outcome in setOf(Outcome.DONE, Outcome.LATE)) planner.report(id, Entry())
                    } },
                    onSnooze = { snoozeAlert = it },
                    added = selection.added?.takeIf { it.day == date }?.item,
                    dayType = {
                        val type = planner.dayType(shown)
                        AgendaDayType(type, shown >= localToday && type != DayType.WEEKEND,
                            onSelect = { next -> mutate { planner.setDayType(shown, next) } },
                            onReset = if (planner.state.officeChanges[shown].orEmpty().isNotEmpty()) {
                                { mutate { planner.undoOffice(shown) } }
                            } else null)
                    },
                    draft = inlineDraft,
                    journalIds = planner.state.journalEntries.keys)
                if (agenda.isEmpty() && date >= localToday && pending == null) {
                    EmptyDay(createReminder.takeIf { useFirstReminderButton }, firstUse = schedules.isEmpty(),
                        onSamples = { selection.showSamples = true },
                        onPick = { nav.editReminder(null, shown, it) })
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Keep the first reminder above the fold in landscape and allow independent scrolling on wide screens. */
@Composable
private fun TodayPanes(scroll: ScrollState, overview: @Composable () -> Unit, timeline: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 1140.dp).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val split = maxWidth >= 960.dp || maxWidth >= 708.dp && maxWidth > maxHeight
        val centered = maxWidth > 680.dp
        val inset = Modifier.padding(top = 14.dp).clip(MaterialTheme.shapes.large)
        if (split) {
            Row(Modifier.fillMaxSize().padding(start = 14.dp, end = 6.dp)) {
                Column(Modifier.weight(.44f).verticalScroll(rememberScrollState()).then(inset)) {
                    overview()
                }
                Column(Modifier.weight(.56f).verticalScroll(scroll).padding(top = 8.dp)) {
                    timeline()
                }
            }
        } else {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(scroll)) {
                if (centered) Column(inset) { overview() } else overview()
                timeline()
            }
        }
    }
}
