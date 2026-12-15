package dev.gaurav.dailyrhythm

import java.io.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Inclusive calendar dates in the phone's local time zone. */
internal data class DateWindow(val start: LocalDate, val end: LocalDate = start) : Serializable {
    init { require(start <= end) }

    operator fun contains(day: LocalDate) = day in start..end
    val single get() = start == end
    val days get() = (end.toEpochDay() - start.toEpochDay() + 1).toInt()
    val weekCount get() = (days + 6) / 7

    fun week(index: Int): DateWindow {
        require(index in 0 until weekCount)
        val last = end.minusWeeks(index.toLong())
        return DateWindow(maxOf(start, last.minusDays(6)), last)
    }

    fun label(today: LocalDate = LocalDate.now()): String {
        val format = DateTimeFormatter.ofPattern(if (start.year == today.year && end.year == today.year) "d MMM" else "d MMM yyyy")
        return when {
            !single -> "${start.format(format)} – ${end.format(format)}"
            start.year == today.year -> shortDate(start)
            else -> start.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        }
    }
}
