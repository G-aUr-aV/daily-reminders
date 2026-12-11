package dev.gaurav.dailyrhythm

import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

class ReminderImportScheduleTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 7)
    private val picked = day.atTime(16, 15).atZone(zone).toInstant()
    private val empty = FlexState(day, emptyMap(), listOf(OfficeVersion(day, setOf(DayOfWeek.FRIDAY))))

    @Test fun previewsLocalDateAndPreservesFutureScheduleEdits() {
        val evening = item("Evening", LocalTime.of(18, 0))
        val edited = evening.copy(versions = evening.versions + evening.versions.single()
            .copy(from = day.plusDays(2), time = LocalTime.of(20, 0)))
        val equal = item("Equal", LocalTime.of(16, 15))
        val anytime = item("Anytime", null)
        val friday = item("Office", LocalTime.of(17, 0), RepeatRule(RepeatKind.OFFICE))
        val expired = item("One time", LocalTime.of(11, 0), RepeatRule(RepeatKind.ONCE, oneDate = day))
        val future = item("Future", null, RepeatRule(RepeatKind.ONCE, oneDate = day.plusDays(10)))
        val completed = item("Completed", LocalTime.NOON, RepeatRule(RepeatKind.ONCE, oneDate = day))
        val source = ReminderImport(empty.copy(items = listOf(edited, equal, anytime, friday, expired, future, completed)
            .associateBy { it.id }), setOf(FlexiblePlanner.identity(completed.id, day)))
        val preview = source.preview(empty, picked, picked, zone)
        val rows = preview.rows.associateBy { it.version.title }
        assertEquals(day, rows.getValue("Evening").firstDay)
        assertEquals(LocalTime.of(20, 0), rows.getValue("Evening").item.at(day.plusDays(2))?.time)
        assertEquals(day.plusDays(1), rows.getValue("Equal").firstDay)
        assertEquals(day.plusDays(1), rows.getValue("Anytime").firstDay)
        assertEquals(day.plusDays(4), rows.getValue("Office").firstDay)
        assertEquals(day.plusDays(10), rows.getValue("Future").firstDay)
        assertEquals(day.plusDays(1), rows.getValue("One time").version.rule.oneDate)
        assertTrue(rows.getValue("One time").moveToTomorrow)
        assertEquals(1, preview.skipped.size)
        assertFalse(rows.containsKey("Completed"))

        val afterMidnight = day.plusDays(1).atTime(1, 0).atZone(zone).toInstant()
        val refreshed = source.preview(empty, picked, afterMidnight, zone).rows.associateBy { it.version.title }
        assertEquals(day.plusDays(1), refreshed.getValue("Evening").firstDay)
        assertEquals(day.plusDays(2), refreshed.getValue("Anytime").firstDay)
    }

    @Test fun keepsBaseOneOffWhenOnlyAnExtraWasCompletedOrLegacyHistoryWasCleared() {
        val once = RepeatRule(RepeatKind.ONCE, oneDate = day)
        val hasCompletedExtra = item("Has an extra", LocalTime.of(18, 0), once)
        val cleared = item("History cleared", LocalTime.of(19, 0), once)
        val completed = item("Completed", LocalTime.of(20, 0), once)
        val source = ReminderImport(empty.copy(
            items = listOf(hasCompletedExtra, cleared, completed).associateBy { it.id },
            reports = mapOf(
                FlexiblePlanner.identity(hasCompletedExtra.id, day, "extra") to Report(Entry(Outcome.DONE), "Extra"),
                FlexiblePlanner.identity(cleared.id, day) to Report(Entry(), "History cleared"),
                FlexiblePlanner.identity(completed.id, day) to Report(Entry(Outcome.DONE), "Completed")
            )
        ), setOf(FlexiblePlanner.identity(cleared.id, day)))

        val preview = source.preview(empty, picked, picked, zone)
        assertEquals(listOf(day, day), preview.rows.map { it.firstDay })
        assertEquals(listOf(hasCompletedExtra.id, cleared.id), preview.rows.map { it.item.id })
        assertEquals(listOf(ReminderImport.Skipped("Completed", "Already completed")), preview.skipped)
    }

    @Test fun rechecksOneOffAgainstCurrentZoneAndUsesPlannerResolutionForSpringGap() {
        val plannedTime = LocalTime.of(18, 0)
        val oneOff = item("Plane ticket", plannedTime, RepeatRule(RepeatKind.ONCE, oneDate = day))
        val source = ReminderImport(empty.copy(items = mapOf(oneOff.id to oneOff)), emptySet())
        assertEquals(day, source.preview(empty, picked, picked, zone).rows.single().firstDay)
        val afterTravel = source.preview(empty, picked, picked, ZoneId.of("Asia/Tokyo")).rows.single()
        assertEquals(day.plusDays(1), afterTravel.firstDay)
        assertTrue(afterTravel.moveToTomorrow)
        assertEquals(plannedTime, afterTravel.version.time)

        val gapDay = LocalDate.of(2027, 3, 14)
        val newYork = ZoneId.of("America/New_York")
        val beforeGap = gapDay.atTime(1, 59).atZone(newYork).toInstant()
        val shiftedTime = gapDay.atTime(2, 30).atZone(newYork).toInstant()
        val gap = item("During spring gap", LocalTime.of(2, 30))
        val gapSource = ReminderImport(empty.copy(items = mapOf(gap.id to gap)), emptySet())
        assertEquals(gapDay, gapSource.preview(empty, beforeGap, beforeGap, newYork).rows.single().firstDay)
        assertEquals(gapDay.plusDays(1), gapSource.preview(empty, beforeGap, shiftedTime, newYork).rows.single().firstDay)
    }

    @Test fun findsKnownDayTypeDatesBeyondTheUsualPreviewWindow() {
        val futureOffice = day.plusWeeks(260)
        val futureLeave = futureOffice.plusDays(1)
        val receiving = empty.copy(
            office = listOf(OfficeVersion(day, emptySet()), OfficeVersion(futureOffice, setOf(futureOffice.dayOfWeek))),
            officeChanges = mapOf(
                futureOffice to listOf(OfficeChange(OfficeChoice.OFF, "")),
                futureLeave to listOf(OfficeChange(OfficeChoice.LEAVE, ""))
            )
        )
        val office = item("Office", LocalTime.of(18, 0), RepeatRule(RepeatKind.OFFICE))
        val leave = item("Leave", LocalTime.of(18, 0), RepeatRule(RepeatKind.LEAVE))
        val source = ReminderImport(empty.copy(items = listOf(office, leave).associateBy { it.id }), emptySet())

        val rows = source.preview(receiving, picked, picked, zone).rows.associateBy { it.version.title }
        assertEquals(futureOffice.plusWeeks(1), rows.getValue("Office").firstDay)
        assertEquals(futureLeave, rows.getValue("Leave").firstDay)
        assertNull(source.preview(empty, picked, picked, zone).rows.first { it.item.id == leave.id }.firstDay)
    }

    @Test fun expiredOneOffVersionDoesNotHideAFutureScheduleInTheLibrary() {
        val old = item("Original one-off", LocalTime.NOON, RepeatRule(RepeatKind.ONCE, oneDate = day))
        val tomorrow = day.plusDays(1)
        val recurring = PlanVersion(tomorrow, "Future repeat", time = LocalTime.NOON)
        val versioned = old.copy(versions = old.versions + recurring)
        val source = ReminderImport(empty.copy(items = mapOf(versioned.id to versioned)), emptySet())

        val row = source.preview(empty, picked, picked, zone).rows.single()
        assertEquals(tomorrow, row.firstDay)
        assertEquals(tomorrow, row.item.created)
        assertEquals(listOf(recurring), row.item.versions)
        assertFalse(row.moveToTomorrow)
    }

    @Test fun keepsSameTitleAsDifferentReminderAndDisclosesInactiveSchedules() {
        val existing = item("Pay rent", LocalTime.of(18, 0))
        val distinct = item("Pay rent", LocalTime.of(18, 0))
        val deleted = item("Deleted locally", LocalTime.NOON)
        val archived = item("Archived in source", LocalTime.NOON).let {
            it.copy(versions = listOf(it.versions.single().copy(archived = true)))
        }
        val sourceDeleted = item("Deleted in source", LocalTime.NOON)
        val legacy = item("Read a legacy reminder", LocalTime.of(18, 0)).copy(id = "breakfast")
        val receiving = empty.copy(items = listOf(existing, deleted).associateBy { it.id },
            deleted = mapOf(deleted.id to day))
        val source = ReminderImport(empty.copy(
            items = listOf(existing, distinct, deleted, archived, sourceDeleted, legacy).associateBy { it.id },
            deleted = mapOf(sourceDeleted.id to day)
        ), emptySet())

        val preview = source.preview(receiving, picked, picked, zone)
        val importedLegacy = preview.rows.single { it.version.title == "Read a legacy reminder" }.item
        assertNotEquals(legacy.id, importedLegacy.id)
        assertEquals(setOf(distinct.id, importedLegacy.id), preview.rows.map { it.item.id }.toSet())
        assertEquals(listOf("Archived in the backup", "Deleted in the backup", "Already on this phone", "Already on this phone"),
            preview.skipped.map { it.reason })

        val receivingAfterImport = receiving.copy(items = receiving.items + preview.rows.associate { it.item.id to it.item })
        assertTrue(source.preview(receivingAfterImport, picked, picked, zone).rows.isEmpty())
    }

    private fun item(title: String, time: LocalTime?, rule: RepeatRule = RepeatRule(RepeatKind.DAILY)): PlanItem =
        PlanItem(UUID.randomUUID().toString(), day, listOf(PlanVersion(day, title, time = time, rule = rule)))
}
