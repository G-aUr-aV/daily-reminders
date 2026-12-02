package dev.gaurav.dailyrhythm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CalendarLabelsTest {
    @Test fun emailMatchingTheCalendarNameAppearsOnce() {
        val target = CalendarTarget(3, "  Planner@Example.test  ", "planner@example.test\t", "com.google")
        assertEquals(CalendarLabel("Planner@Example.test"), target.displayLabel())
        assertEquals(listOf(CalendarLabel("Planner@Example.test")), calendarPickerLabels(listOf(target)))
        assertEquals(CalendarLabel("Planner Team"), target.copy(name = "Planner\u00a0Team", account = "planner  team").displayLabel())
    }

    @Test fun missingDisplayNamesFallBackToTheAccountOrCalendar() {
        val target = CalendarTarget(3, " ", "planner@example.test", "com.google")
        assertEquals(CalendarLabel("planner@example.test"), target.displayLabel())
        assertEquals(CalendarLabel("Calendar"), target.copy(account = " ").displayLabel())
    }

    @Test fun sameNamesInDifferentAccountsRetainTheirAccountLabels() {
        val first = CalendarTarget(3, "Personal", "one@example.test", "com.google")
        val second = CalendarTarget(4, "Personal", "two@example.test", "com.google")
        assertEquals(listOf(CalendarLabel("Personal", "one@example.test"), CalendarLabel("Personal", "two@example.test")),
            calendarPickerLabels(listOf(first, second)))
    }

    @Test fun indistinguishableCalendarsStaySelectableWithStableLabels() {
        val first = CalendarTarget(3, "Planner@example.test", "planner@example.test", "com.google")
        val second = first.copy(id = 9)
        val local = first.copy(id = 7, type = "LOCAL")
        val labels = calendarPickerLabels(listOf(second, local, first))
        assertEquals(listOf("Google · Calendar 2", "On this device", "Google · Calendar 1"), labels.map { it.detail })
        assertEquals(3, labels.distinct().size)
        assertFalse(first.isSameCalendar(second))
    }

    @Test fun fallbackLabelsAvoidCollidingWithAnExistingAccount() {
        val first = CalendarTarget(2, "Shared", "", "")
        val second = first.copy(id = 4)
        val named = first.copy(id = 6, account = "Calendar 1")
        assertEquals(listOf("Calendar 2", "Calendar 3", "Calendar 1"),
            calendarPickerLabels(listOf(first, second, named)).map { it.detail })
    }
}
