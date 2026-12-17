package dev.gaurav.dailyrhythm

import java.time.LocalDate

/** Today, the week strip, theme previews and widgets count the same set of occurrences.
 * Skipping is an outcome. It removes the task from pending actions but keeps it in the total. */
internal fun FlexiblePlanner.agenda(date: LocalDate): List<PlannedOccurrence> =
    occurrences(date).filter { it.visibleOnAgenda(state.deleted[it.itemId]) }

internal data class DayProgress(val done: Int, val total: Int, val skipped: Int, val past: Boolean) {
    companion object { const val MAX_SEGMENTS = 14 }

    val fraction get() = if (total == 0) 0f else done.toFloat() / total
    val summary get() = when {
        total == 0 && past -> "No reminders were planned for this day."
        total == 0 -> "Nothing scheduled"
        else -> "$done of $total completed" + if (skipped > 0) " · $skipped skipped" else ""
    }
}

internal fun List<PlannedOccurrence>.progress(past: Boolean) = DayProgress(
    count { it.state == HistoryState.DONE || it.state == HistoryState.LATE }, size,
    count { it.state == HistoryState.SKIPPED }, past
)
