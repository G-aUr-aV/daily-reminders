package dev.gaurav.dailyrhythm

import androidx.compose.runtime.*
import java.io.Serializable
import java.time.*

/** A single, unsaved entry. The day the user was looking at differs from the effective
 * schedule when a time earlier than now rolls over to tomorrow. */
internal data class QuickDraft(
    val day: LocalDate, val title: String = "", val time: LocalTime? = null,
    val scheduledDay: LocalDate = day, val anytime: Boolean = false,
    val pickingTime: Boolean = false, val error: String? = null
) : Serializable {
    fun withoutTime() = copy(time = null, scheduledDay = day, anytime = true, pickingTime = false, error = null)

    fun at(time: LocalTime, now: ZonedDateTime) = copy(
        time = time, scheduledDay = oneTimeDateFor(day, time, now), anytime = false, pickingTime = false, error = null
    )
}

@Composable
internal fun ReminderSession.QuickTimePicker(draft: QuickDraft) {
    val clock = now.atZone(localZone).toLocalTime().withSecond(0).withNano(0)
    val suggestion = if (draft.day == localToday && clock.hour < 23) clock.plusHours(1).withMinute(0) else LocalTime.of(9, 0)
    ReminderTimePicker(draft.time ?: suggestion,
        onDismiss = { selection.quick = draft.copy(pickingTime = false) },
        onAnytime = { selection.quick = draft.withoutTime() },
        onTime = { selection.quick = draft.at(it, Instant.now().atZone(localZone)) },
        day = draft.day, rollElapsed = true, alarmActive = activeSession, onAlarm = { alarmOpen = true })
}

@Composable
internal fun ReminderSession.QuickCapture(draft: QuickDraft, access: AlertAccessState) {
    val preview = oneTimeDateFor(draft.scheduledDay, draft.time, now.atZone(localZone))
    InlineReminderDraft(preview, localToday, draft.title, draft.time, draft.anytime, draft.error,
        onTitle = { selection.quick = draft.copy(title = it, error = null) },
        onTime = { selection.quick = draft.copy(pickingTime = true) },
        onMore = { nav.editInlineReminder(draft.scheduledDay, draft.title, draft.time, draft.anytime) },
        onCancel = { selection.quick = null },
        onAnytime = { selection.quick = draft.withoutTime() },
        onSave = {
            try {
                require(draft.title.isNotBlank()) { "Give the reminder a title." }
                val saveDay = oneTimeDateFor(draft.scheduledDay, draft.time, ZonedDateTime.now())
                val version = PlanVersion(saveDay, draft.title.trim(), time = draft.time,
                    rule = RepeatRule(RepeatKind.ONCE, oneDate = saveDay))
                saveReminder(access, version, SoundDefaults.forNew(preferences, enabled = draft.time != null), null,
                    fromInline = true, dateChanged = saveDay != draft.scheduledDay, calendar = CalendarSharing()) {}
            } catch (e: IllegalArgumentException) {
                selection.quick = draft.copy(error = e.message ?: "Check the reminder details.")
            } catch (_: Exception) {
                selection.quick = draft.copy(error = "Couldn’t save. Try again.")
            }
        })
}
