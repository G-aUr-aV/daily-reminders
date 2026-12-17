package dev.gaurav.dailyrhythm

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.navigation.NavDestination.Companion.hasRoute
import java.time.*
import kotlinx.coroutines.launch

@Composable
internal fun ReminderSession.EditorDestination(route: EditReminderRoute, access: AlertAccessState) {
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
        ?: SoundDefaults.forNew(preferences, enabled = sample == null && !route.draftAnytime)
    ReminderEditorScreen(initial, itemId != null, newDay, savedAlert, bridge, activeSession, { alarmOpen = true },
        onDismiss = { nav.popBackStack() },
        onArchive = itemId?.takeIf { initial != null && !archived }?.let { id -> { selection.archive = id } },
        onDelete = itemId?.let { id -> { selection.delete = id } },
        onRestore = itemId?.takeIf { item != null && initial?.archived == true && !planner.isCompletedOneTime(item, initial) }?.let { id ->
            {
                if (mutate { planner.restore(id, maxOf(requireNotNull(item).created, localToday)) }) {
                    nav.popBackStack()
                    scope.launch { snackbar.showSnackbar("Reminder restored") }
                }
            }
        },
        notificationChannelId = itemId?.let(AndroidLivePlatform::channel),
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
            publishCalendar()
        },
        onSave = { version, reminder, dateChanged, calendar ->
            saveReminder(access, version, reminder, itemId, fromInline, dateChanged, calendar) {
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


internal fun ReminderSession.saveReminder(access: AlertAccessState, version: PlanVersion, reminder: GentleConfig, itemId: String?, fromInline: Boolean,
                 dateChanged: Boolean, calendar: CalendarSharing, close: () -> Unit) {
    val result = bridge.savePlanned(version, reminder, itemId, enableFirstAlert = true, calendar = calendar)
    if (fromInline) selection.quick = null
    close()
    revision++
    val refreshed = runCatching { planner.refresh() }.isSuccess
    publishCalendar()
    val blocking = reminder.enabled && (!access.notificationsAllowed || reminder.precise && !access.exactAllowed ||
        !legacyStore.remindersEnabled)
    if (reminder.enabled && !access.notificationsAllowed && legacyStore.remindersEnabled) access.requestNotifications()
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
        selection.day = next.takeUnless { it == LocalDate.now() }
        selection.added = NewOccurrence(result.id, next)
    }
    if (next == null || confirmation != ReminderSaveNotice.CREATED || dateChanged) {
        nav.currentBackStackEntry?.let {
            saveFeedback = ReminderSaveFeedback(it.id, confirmation, result.id, version.from, dateChanged)
        }
    }
}
