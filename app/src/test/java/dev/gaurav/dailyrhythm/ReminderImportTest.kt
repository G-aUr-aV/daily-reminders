package dev.gaurav.dailyrhythm

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.crypto.AEADBadTagException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReminderImportTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 7)
    private val picked = day.atTime(16, 15).atZone(zone).toInstant()
    private val empty = FlexState(day, emptyMap(), listOf(OfficeVersion(day, setOf(DayOfWeek.FRIDAY))))

    @Test fun importsAnEncryptedBatchOnceAndKeepsLocalHistoryAndAlerts() {
        val prefs = Preferences(app)
        val evening = item("Water the plants", LocalTime.of(18, 0)).let {
            it.copy(versions = listOf(it.versions.single().copy(
                note = "Water both planters", durationMinutes = 35, category = ReminderCategory.PERSONAL,
                checklist = listOf("Balcony", "Kitchen"), gentleEnabled = true
            )))
        }
        val morning = item("Get the newspaper", LocalTime.of(8, 0)).copy(calendar = CalendarSharing(pausedAt = picked))
        val existing = item("Read ten pages", null)
        val id = FlexiblePlanner.identity(existing.id, day)
        val sourceOccurrence = FlexiblePlanner.identity(evening.id, day)
        val incoming = empty.copy(items = listOf(evening, morning, existing).associateBy { it.id })
        prefs.put(FlexiblePlanner.KEY, FlexCodec.encode(incoming.copy(
            changes = mapOf(sourceOccurrence to listOf(ItemChange(ExceptionKind.SKIP, day, null, "Source skip"))),
            reports = mapOf(sourceOccurrence to Report(Entry(Outcome.DONE, loggedAt = picked), "Source history")),
            checkedSteps = mapOf(sourceOccurrence to setOf("Balcony")),
            journalEntries = mapOf(sourceOccurrence to JournalEntry("Source journal", "Water the plants", picked, picked))
        )))
        prefs.saveLive(LiveState(configs = mapOf(evening.id to GentleConfig(true))))
        val password = "fixture import password".toCharArray()
        val bytes = ByteArrayOutputStream().also { LocalBackup.export(app, it, password) }.toByteArray()
        val source = LocalBackup.read(app, bytes.inputStream(), password).use { it.remindersForImport() }

        val receiver = empty.copy(items = mapOf(existing.id to existing),
            reports = mapOf(id to Report(Entry(Outcome.SKIPPED), existing.versions.single().title)),
            journalEntries = mapOf(id to JournalEntry("Local journal", "Read ten pages", picked, picked)))
        val snooze = LiveAlert(id, day, picked.plusSeconds(300), "local-snooze", "local-signature",
            precise = false, snooze = true, zoneId = zone.id)
        val live = LiveState(configs = mapOf(existing.id to GentleConfig(true)),
            pending = mapOf(id to snooze),
            events = listOf(AlertEvent(id, "DISMISSED", "Existing alert", picked)))
        val localSettings = mapOf("calendar.connection.v1" to "keep", "theme.amoled" to "true",
            "reminder.order.v1" to existing.id, SNOOZE_PREFERENCE to "10")
        prefs.put(FlexiblePlanner.KEY, FlexCodec.encode(receiver))
        prefs.saveLive(live, localSettings)

        val review = source.preview(receiver, picked, picked, zone)
        assertEquals(1, review.skipped.size)
        prefs.importReminders(source, picked, review.rows, { picked }, { zone })
        val stored = requireNotNull(prefs.planSnapshot())
        assertEquals(incoming.items.keys, stored.items.keys)
        assertEquals(receiver, stored.copy(items = stored.items.filterKeys { it in receiver.items }))
        assertEquals(receiver.journalEntries, stored.journalEntries)
        assertEquals(live, prefs.liveSnapshot())
        localSettings.forEach { (key, value) -> assertEquals(value, prefs.get(key)) }
        assertEquals(evening.versions.single().copy(gentleEnabled = false), stored.items.getValue(evening.id).versions.single())

        val planner = FlexiblePlanner(prefs) { day }
        assertTrue(planner.occurrences(day).any { it.itemId == evening.id && it.scheduled })
        assertFalse(planner.occurrences(day).any { it.itemId == morning.id && it.scheduled })
        assertTrue(planner.occurrences(day.plusDays(1)).any { it.itemId == morning.id && it.scheduled })
        val eventId = FlexiblePlanner.identity(evening.id, day)
        val projected = calendarOccurrences(planner, day, zone, day, emptySet(), picked)
        assertEquals(day.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(), projected.getValue(eventId).start)
        assertFalse(stored.items.getValue(morning.id).calendar.enabled)
        assertTrue(projected.keys.none { it.startsWith("${morning.id}@") })

        prefs.importReminders(source, picked, review.rows, { picked }, { zone })
        assertEquals(stored, prefs.planSnapshot())
        LocalBackup.read(app, bytes.inputStream(), password).use {
            val repeated = it.remindersForImport().preview(stored, picked, picked, zone)
            assertTrue(repeated.rows.isEmpty())
            assertEquals(3, repeated.skipped.size)
        }
        planner.delete(evening.id)
        assertTrue(source.preview(planner.state, picked, picked, zone).rows.isEmpty())
        val exported = ByteArrayOutputStream().also { LocalBackup.export(app, it, password, includeSounds = false) }
        LocalBackup.read(app, exported.toByteArray().inputStream(), password).use {
            val preview = it.remindersForImport().preview(empty, picked, picked, zone)
            assertTrue(preview.rows.any { row -> row.item.id == morning.id })
        }
    }

    @Test fun importsOnlySelectedBuiltInAlarmsOnRequestAndRespectsPausedAlerts() {
        val prefs = Preferences(app)
        val alarm = GentleConfig(true, precise = true, ringing = true, sound = BuiltInAlarm.DAYBREAK.key)
        val wake = item("Wake", LocalTime.of(7, 0))
        val skip = item("Skip", LocalTime.of(8, 0))
        val phone = item("Phone", LocalTime.of(9, 0))
        val source = ReminderImport(empty.copy(items = listOf(wake, skip, phone).associateBy { it.id }),
            emptySet(), mapOf(wake.id to alarm, skip.id to alarm, phone.id to alarm.copy(sound = "tone:local")))
        val rows = source.preview(empty, picked, picked, zone).rows.filter { it.item.id != skip.id }
        assertNull(rows.single { it.item.id == phone.id }.alarm)
        prefs.saveLive(LiveState(), plan = empty)
        prefs.importReminders(source, picked, rows, { picked }, { zone })
        assertEquals(LiveState(), prefs.liveSnapshot())
        assertNull(prefs.get(RhythmStore.REMINDERS_KEY))

        for (pause in listOf(null, "false")) {
            prefs.saveLive(LiveState(), mapOf(RhythmStore.REMINDERS_KEY to pause), empty)
            prefs.importReminders(source, picked, rows, { picked }, { zone }, includeAlarms = true)
            assertEquals(mapOf(wake.id to alarm), prefs.liveSnapshot()?.configs)
            assertEquals(setOf(wake.id, phone.id), prefs.planSnapshot()?.items?.keys)
            assertEquals(pause == null, RhythmStore(prefs).remindersEnabled)
        }
    }

    @Test fun requiresAnotherConfirmationWhenTimePassesOrAnIdentityIsAddedDuringReview() {
        val prefs = Preferences(app)
        val evening = item("Water the plants", LocalTime.of(18, 0))
        val morning = item("Get the newspaper", LocalTime.of(8, 0))
        val source = ReminderImport(empty.copy(items = listOf(evening, morning).associateBy { it.id }), emptySet())
        prefs.savePlan(empty)
        val review = source.preview(empty, picked, picked, zone)
        val passed = day.atTime(18, 0).atZone(zone).toInstant()
        val refreshed = prefs.importReminders(source, picked, review.rows, { passed }, { zone })
        assertEquals(empty, prefs.planSnapshot())
        assertTrue(refreshed.rows.all { it.firstDay == day.plusDays(1) })

        val newerLocalVersion = morning.copy(versions = listOf(morning.versions.single().copy(title = "Local edit")))
        val concurrent = empty.copy(items = mapOf(morning.id to newerLocalVersion))
        prefs.savePlan(concurrent)
        val refreshedAgain = prefs.importReminders(source, picked, refreshed.rows, { passed }, { zone })
        assertEquals(concurrent, prefs.planSnapshot())
        assertEquals(listOf(evening.id), refreshedAgain.rows.map { it.item.id })
        prefs.importReminders(source, picked, refreshedAgain.rows, { passed }, { zone })
        val result = requireNotNull(prefs.planSnapshot())
        assertEquals(newerLocalVersion, result.items.getValue(morning.id))
        assertEquals(day.plusDays(1), result.items.getValue(evening.id).created)
        val reopened = ReminderRepository(app)
        try {
            assertEquals(result, reopened.read().plan)
        } finally {
            reopened.close()
        }
    }

    @Test fun wrongPasswordAndTamperedBackupLeaveReceiverUnchangedAndClearStaging() {
        val prefs = Preferences(app)
        val item = item("An existing reminder", LocalTime.NOON)
        val state = empty.copy(items = mapOf(item.id to item))
        val live = LiveState(configs = mapOf(item.id to GentleConfig(false)))
        prefs.saveLive(live, plan = state)
        val password = "fixture import password".toCharArray()
        val bytes = ByteArrayOutputStream().also { LocalBackup.export(app, it, password) }.toByteArray()
        val folder = app.cacheDir.resolve("backup-restore")
        val stagedBefore = folder.list()?.toSet().orEmpty()
        assertThrows(AEADBadTagException::class.java) {
            LocalBackup.read(app, bytes.inputStream(), "the wrong password".toCharArray()).close()
        }
        val tampered = bytes.clone().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        assertThrows(AEADBadTagException::class.java) {
            LocalBackup.read(app, tampered.inputStream(), password).close()
        }
        assertEquals(stagedBefore, folder.list()?.toSet().orEmpty())
        assertEquals(state, prefs.planSnapshot())
        assertEquals(live, prefs.liveSnapshot())
        assertTrue(LocalBackup.read(app, bytes.inputStream(), password).use {
            it.remindersForImport().preview(state, picked, picked, zone).rows.isEmpty()
        })
    }

    private fun item(title: String, time: LocalTime?, rule: RepeatRule = RepeatRule(RepeatKind.DAILY)): PlanItem =
        PlanItem(UUID.randomUUID().toString(), day, listOf(PlanVersion(day, title, time = time, rule = rule)))
}
