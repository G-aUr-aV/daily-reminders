package dev.gaurav.dailyrhythm

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class ReminderJournalTest {
    private var day = LocalDate.of(2026, 12, 5)
    private val savedAt = Instant.parse("2026-12-05T18:01:00Z")
    private val storage = object : KeyValue {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }
    private var planner = FlexiblePlanner(storage, includeLegacyRoutines = false) { day }

    @Test fun repeatsAndExtrasHaveTheirOwnEntriesAndMovingKeepsTheOriginal() {
        val reminder = planner.create(PlanVersion(day, "Balcony plants", time = LocalTime.of(18, 0)))
        val base = FlexiblePlanner.identity(reminder, day)
        val extra = planner.addExtra(reminder, day, LocalTime.of(19, 0))
        val repeat = FlexiblePlanner.identity(reminder, day.plusDays(1))
        planner.saveJournalEntry(base, " Watered the basil 🌿\nMoved it into the light. ", savedAt)
        planner.saveJournalEntry(extra, "Checked the mint.", savedAt.plusSeconds(5))
        assertThrows(IllegalArgumentException::class.java) { planner.saveJournalEntry(repeat, "Too early", savedAt) }
        assertThrows(IllegalArgumentException::class.java) { planner.undoItem(extra) }
        assertEquals(Outcome.UNLOGGED, planner.entry(base).outcome)
        planner.move(base, day.plusDays(1), LocalTime.of(12, 0))
        planner = FlexiblePlanner(storage) { day }
        assertEquals(day.plusDays(1), planner.journalOccurrence(base)?.date)
        assertEquals("Watered the basil 🌿\nMoved it into the light.", planner.state.journalEntries[base]?.text)
        assertNull(planner.state.journalEntries[repeat])
        assertEquals("Checked the mint.", planner.state.journalEntries[extra]?.text)
        assertEquals(listOf(base, extra), journalRecords(planner).map { it.id })
    }

    @Test fun historySearchFindsSavedTitlesAndTextAfterRenameArchiveAndDelete() {
        val reminder = planner.create(PlanVersion(day, "Balcony plants", note = "Schedule-only instructions"))
        val base = FlexiblePlanner.identity(reminder, day)
        planner.saveJournalEntry(base, "Basil perked up.", savedAt)
        planner.edit(reminder, PlanVersion(day, "Potted plants"))
        planner.saveJournalEntry(base, "Basil perked up. Mint needs water.", savedAt.plusSeconds(60))
        assertEquals(JournalEntry("Basil perked up. Mint needs water.", "Balcony plants", savedAt, savedAt.plusSeconds(60)),
            planner.state.journalEntries[base])
        planner.archive(reminder)
        assertEquals(base, journalRecords(planner).single().id)
        planner.delete(reminder)
        day = day.plusDays(1)
        val walk = planner.create(PlanVersion(day, "Morning walk"))
        val walkOccurrence = FlexiblePlanner.identity(walk, day)
        planner.saveJournalEntry(walkOccurrence, "Took the park route.", savedAt.plusSeconds(86_400))

        val records = journalRecords(planner)
        assertEquals(listOf(walkOccurrence, base), records.map { it.id })
        assertEquals(listOf(base), searchJournal(records, "  BALCONY   mint ", null, null).map { it.id })
        assertEquals(listOf(walkOccurrence), searchJournal(records, "", null, DateWindow(day)).map { it.id })
        assertEquals(listOf(base), searchJournal(records, "", reminder, null).map { it.id })
        assertTrue(searchJournal(records, "instructions", null, null).isEmpty())
        assertTrue(searchJournal(records, "mint", walk, null).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { planner.saveJournalEntry(base, "  ", savedAt) }
        assertThrows(IllegalArgumentException::class.java) {
            planner.saveJournalEntry(base, "a".repeat(JournalEntry.MAX_LENGTH + 1), savedAt)
        }
        planner.deleteJournalEntry(base)
        planner.deleteJournalEntry(base)
        assertEquals(listOf(walkOccurrence), journalRecords(planner).map { it.id })
        assertTrue(reminder in planner.state.deleted)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReminderJournalStorageTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.of(2026, 12, 5)
    private val at = Instant.parse("2026-12-05T18:02:00Z")

    @Test fun journalOnlyRoomRowReopensAndAnEditOrDeletePreservesOtherOccurrenceData() {
        val planner = FlexiblePlanner(Preferences(app), includeLegacyRoutines = false) { day }
        val reminder = planner.create(PlanVersion(day, "Balcony plants", checklist = listOf("Water", "Trim")))
        val id = FlexiblePlanner.identity(reminder, day)
        val original = planner.state
        planner.saveJournalEntry(id, "Moved the basil in. 🌿", at)
        fun reopened() = ReminderRepository(app).let { repository ->
            try { requireNotNull(repository.read().plan) } finally { repository.close() }
        }
        val saved = reopened()
        assertEquals(original, saved.copy(journalEntries = emptyMap()))
        assertEquals("Moved the basil in. 🌿", saved.journalEntries.getValue(id).text)
        Preferences(app).savePlan(original)
        assertEquals(saved, reopened())

        planner.setStep(id, "Water", true, at)
        planner.saveJournalEntry(id, "Watered the basil.", at.plusSeconds(1))
        val edited = reopened()
        assertEquals(at, edited.journalEntries.getValue(id).createdAt)
        assertEquals(at.plusSeconds(1), edited.journalEntries.getValue(id).updatedAt)
        assertEquals(setOf("Water"), edited.checkedSteps[id])
        planner.deleteJournalEntry(id)
        assertEquals(edited.copy(journalEntries = emptyMap()), reopened())
    }

    @Test fun encryptedFullBackupRestoresJournalAndOlderBackupHasNoEntries() {
        val storage = Preferences(app)
        val planner = FlexiblePlanner(storage, includeLegacyRoutines = false) { day }
        val reminder = planner.create(PlanVersion(day, "Balcony plants", time = LocalTime.of(18, 0)))
        val id = FlexiblePlanner.identity(reminder, day)
        LiveStore(storage).save(LiveState())
        val password = "journal test backup password".toCharArray()
        fun backup() = ByteArrayOutputStream().also { LocalBackup.export(app, it, password, includeSounds = false) }.toByteArray()
        val previous = backup()
        val text = "Mint needs water. 🌿\nTry again tomorrow."
        planner.saveJournalEntry(id, text, at)
        planner.move(id, day.plusDays(1), LocalTime.NOON)
        val current = backup()
        assertFalse(current.toString(Charsets.ISO_8859_1).contains("Mint needs water"))

        LocalBackup.read(app, ByteArrayInputStream(previous), password).use { it.restore(app) }
        planner.refresh()
        assertTrue(planner.state.journalEntries.isEmpty())
        assertEquals("Balcony plants", planner.state.items[reminder]?.at(day)?.title)

        LocalBackup.read(app, ByteArrayInputStream(current), password).use { it.restore(app) }
        planner.refresh()
        val entry = journalRecords(planner).single()
        assertEquals(id, entry.id)
        assertEquals(day.plusDays(1), entry.date)
        assertEquals(JournalEntry(text, "Balcony plants", at, at), entry.entry)
        assertEquals(Outcome.UNLOGGED, planner.entry(id).outcome)
    }
}
