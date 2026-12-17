package dev.gaurav.dailyrhythm

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarPreservationTest {
    /** Requires a disposable emulator with runtime Calendar permissions granted at install. */
    @SuppressLint("MissingPermission")
    @Test fun disconnectRemovesAppEventAndPreservesUnrelatedEventInTheSameCalendar() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("calendarPreservation") == "true")
        val context = instrumentation.targetContext
        val provider = context.contentResolver
        val sync = CalendarSync(context)
        assertTrue("The test app needs READ_CALENDAR and WRITE_CALENDAR", CalendarSync.allowed(context))
        assertNull("Begin with Calendar sync off on the disposable emulator", sync.target())
        requireNotNull(provider.acquireContentProviderClient(CalendarContract.AUTHORITY)) {
            "The Android image has no Calendar Provider"
        }.close()

        LiveReminders(context).initialize()
        val today = LocalDate.now()
        val day = today.plusDays(1)
        val zone = ZoneId.systemDefault()
        val planner = FlexiblePlanner(Preferences(context)) { today }
        val originalTime = LocalTime.of(12, 0)
        val movedTime = LocalTime.of(19, 0)
        val start = day.atTime(originalTime).atZone(zone).toInstant().toEpochMilli()
        val moved = day.atTime(movedTime).atZone(zone).toInstant().toEpochMilli()
        val title = "Water the basil"
        val note = "An independently created event"
        val account = "reminders-test-${UUID.randomUUID()}"
        val insertCalendar = Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
            .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        val calendar = requireNotNull(provider.insert(insertCalendar, ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, account)
            put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, account)
            put(Calendars.CALENDAR_DISPLAY_NAME, "Reminder test calendar")
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
            put(Calendars.OWNER_ACCOUNT, account)
            put(Calendars.CALENDAR_TIME_ZONE, zone.id)
            put(Calendars.CALENDAR_COLOR, 0xff6655aa.toInt())
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
        })) { "The Android Calendar Provider rejected the synthetic local calendar" }
        val calendarId = ContentUris.parseId(calendar)
        var item: String? = null
        try {
            // Matching title and time ensure the unrelated event is preserved by ownership.
            val unrelatedUri = requireNotNull(provider.insert(Events.CONTENT_URI, ContentValues().apply {
                put(Events.CALENDAR_ID, calendarId)
                put(Events.TITLE, title)
                put(Events.DESCRIPTION, note)
                put(Events.DTSTART, start)
                put(Events.DTEND, start + 15 * 60_000L)
                put(Events.EVENT_TIMEZONE, zone.id)
            }))
            val unrelated = events(provider, calendarId).single()
            assertEquals(ContentUris.parseId(unrelatedUri), unrelated.id)
            assertEquals(note, unrelated.description)

            val target = sync.calendars().single {
                it.id == calendarId && it.account == account && it.type == CalendarContract.ACCOUNT_TYPE_LOCAL
            }
            val reminder = planner.create(PlanVersion(day, title, time = originalTime,
                rule = RepeatRule(RepeatKind.ONCE, oneDate = day), durationMinutes = 15))
            item = reminder
            val occurrence = FlexiblePlanner.identity(reminder, day)
            fun relatedEvents(rows: List<ProviderEvent>) =
                rows.filter { it.uid.orEmpty().endsWith("/$occurrence@dev.gaurav.dailyrhythm") }

            sync.select(target)
            assertFalse("Publishing should complete without a provider retry", sync.reconcile())
            assertEquals("Saved to calendar on this phone", sync.status())
            val createdRows = events(provider, calendarId)
            assertTrue(createdRows.contains(unrelated))
            val created = relatedEvents(createdRows).single()
            assertEquals(title, created.title)
            assertEquals(start, created.start)
            assertEquals(start + 15 * 60_000L, created.end)

            planner.move(occurrence, day, movedTime)
            assertFalse("Updating should complete without a provider retry", sync.reconcile())
            assertEquals("Saved to calendar on this phone", sync.status())
            val updatedRows = events(provider, calendarId)
            assertTrue(updatedRows.contains(unrelated))
            assertEquals(created.copy(start = moved, end = moved + 15 * 60_000L),
                relatedEvents(updatedRows).single())

            sync.select(null)
            assertFalse("Disconnecting should complete without a provider retry", sync.reconcile())
            assertEquals("Off", sync.status())
            assertEquals(listOf(unrelated), events(provider, calendarId))
        } finally {
            try {
                if (sync.target()?.id == calendarId) {
                    sync.select(null)
                    sync.reconcile()
                }
                item?.let(planner::delete)
            } finally {
                assertEquals("Remove only the synthetic local calendar", 1,
                    provider.delete(ContentUris.withAppendedId(insertCalendar, calendarId), null, null))
            }
        }
    }

    private data class ProviderEvent(
        val id: Long,
        val uid: String?,
        val title: String,
        val description: String?,
        val start: Long,
        val end: Long,
    )

    @SuppressLint("MissingPermission")
    private fun events(provider: ContentResolver, calendarId: Long): List<ProviderEvent> {
        val columns = arrayOf(Events._ID, Events.UID_2445, Events.TITLE, Events.DESCRIPTION,
            Events.DTSTART, Events.DTEND)
        val selection = "${Events.CALENDAR_ID}=? AND ${Events.DELETED}=0"
        return requireNotNull(provider.query(Events.CONTENT_URI, columns, selection,
            arrayOf(calendarId.toString()), Events._ID)).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    add(ProviderEvent(rows.getLong(0), rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getLong(4), rows.getLong(5)))
                }
            }
        }
    }
}
