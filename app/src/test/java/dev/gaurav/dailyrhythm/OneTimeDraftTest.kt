package dev.gaurav.dailyrhythm

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class OneTimeDraftTest {
    @Test fun newOneTimeDraftUsesNextAvailableDateAtSave() {
        val day = LocalDate.of(2026, 12, 5)
        val zone = ZoneId.of("Asia/Kolkata")
        val time = LocalTime.of(9, 0)
        val before = day.atTime(8, 59).atZone(zone)
        val afterMidnight = day.plusDays(1).atTime(0, 1).atZone(zone)

        assertEquals(day, oneTimeDateFor(day, time, before))
        assertEquals(day.plusDays(1), oneTimeDateFor(day, time, before.plusMinutes(1)))
        assertEquals(day.plusDays(1), oneTimeDateFor(day, time, afterMidnight))
        assertEquals(day.plusDays(2), oneTimeDateFor(day, time, afterMidnight.plusHours(10)))
        assertEquals(day.plusDays(1), oneTimeDateFor(day, null, afterMidnight))
        assertEquals(day.plusDays(4), oneTimeDateFor(day.plusDays(4), time, afterMidnight))
    }
}
