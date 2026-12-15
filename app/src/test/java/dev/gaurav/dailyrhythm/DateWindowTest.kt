package dev.gaurav.dailyrhythm

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class DateWindowTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2024, 2, 28)
    private val storage = object : KeyValue {
        val data = mutableMapOf<String, String>()
        override fun get(key: String) = data[key]
        override fun put(key: String, value: String?) { if (value == null) data.remove(key) else data[key] = value }
    }
    private val plan = FlexiblePlanner(storage, includeLegacyRoutines = false) { day }

    @Test fun weeksPartitionTheRangeFromTheEndWithoutInventingDates() {
        val window = DateWindow(day, day.plusDays(14))
        assertEquals(3, window.weekCount)
        assertEquals(DateWindow(day), window.week(2))
        assertEquals(DateWindow(day.plusDays(1), day.plusDays(7)), window.week(1))
        assertEquals(DateWindow(day.plusDays(8), day.plusDays(14)), window.week(0))
        assertThrows(IllegalArgumentException::class.java) { DateWindow(day, day.minusDays(1)) }
    }

    @Test fun searchAndExportUseLocalDaysAndActualPlacementAcrossLeapDay() {
        val id = plan.create(PlanVersion(day, "Walk home"))
        val first = FlexiblePlanner.identity(id, day)
        val moved = FlexiblePlanner.identity(id, day.plusDays(1))
        plan.report(first, Entry(Outcome.DONE))
        plan.move(moved, day.plusDays(3), null)
        plan.report(moved, Entry(Outcome.DONE))
        val last = FlexiblePlanner.identity(id, day.plusDays(2))
        plan.skip(last, "Day off")
        val midnight = day.plusDays(1).atStartOfDay(zone).toInstant()
        val live = LiveState(events = listOf(AlertEvent(first, "DISMISSED", "", midnight)))
        fun search(dates: DateWindow?, filter: ReminderFilter = ReminderFilter.ALL) =
            searchHistory(plan, live, emptySet(), "walk", filter, zone, id, dates).map { it.date }
        val dates = DateWindow(day.plusDays(1), day.plusDays(2))
        assertEquals(listOf(dates.end, dates.start), search(dates))
        assertTrue(search(dates, ReminderFilter.WEEKEND).isEmpty())
        assertEquals(listOf(day.plusDays(3)), search(null, ReminderFilter.SATURDAY))
        assertEquals(listOf(dates.start, dates.end),
            calendarHistory(plan, live.events, emptySet(), zone, dates).map { it.day }.toList())
        assertEquals(listOf(day), search(DateWindow(day)))
        assertTrue(search(DateWindow(day.plusDays(5))).isEmpty())
    }

    @Test fun schedulesUseRealDatesIncludingMovesExtrasAndLaterVersions() {
        val reminder = plan.create(PlanVersion(day, "Read", rule = RepeatRule(RepeatKind.ONCE, oneDate = day)))
        fun matches(window: DateWindow) = plan.hasOccurrence(plan.state.items.getValue(reminder), window)
        assertTrue(matches(DateWindow(day)))
        plan.move(FlexiblePlanner.identity(reminder, day), day.plusDays(5), null)
        assertFalse(matches(DateWindow(day, day.plusDays(4))))
        assertTrue(matches(DateWindow(day.plusDays(5))))
        plan.addExtra(reminder, day.plusDays(4), null)
        assertTrue(matches(DateWindow(day.plusDays(3), day.plusDays(4))))
        plan.edit(reminder, PlanVersion(day.plusDays(10), "Read", rule = RepeatRule(RepeatKind.DAILY)))
        assertFalse(matches(DateWindow(day.plusDays(6), day.plusDays(9))))
        assertTrue(matches(DateWindow(day.plusDays(10))))
    }

    @Test fun journalMatchesTheOccurrenceDayAfterAMove() {
        val reminder = plan.create(PlanVersion(day, "Read"))
        val id = FlexiblePlanner.identity(reminder, day)
        plan.saveJournalEntry(id, "Chapter one", day.atStartOfDay(zone).toInstant())
        plan.move(id, day.plusDays(2), null)
        val records = journalRecords(plan)
        assertTrue(searchJournal(records, "Chapter", reminder, DateWindow(day, day.plusDays(1))).isEmpty())
        assertEquals(id, searchJournal(records, "Chapter", reminder, DateWindow(day, day.plusDays(2))).single().id)
    }
}
