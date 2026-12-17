package dev.gaurav.dailyrhythm

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a disposable emulator with `-e reminderJournalScenario true`. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ReminderJournalJourneyTest {
    @Test fun todayEntrySurvivesRecreationAndCanBeFoundEditedAndDeletedInHistory() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminderJournalScenario") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val storage = Preferences(context)
        val day = LocalDate.now()
        val suffix = Instant.now().toEpochMilli().toString().takeLast(6)
        val title = "Balcony basil $suffix"
        val otherTitle = "Morning walk $suffix"
        val text = "Basil perked up $suffix.\nCheck the mint tomorrow."
        val edited = "Basil perked up $suffix.\nWatered the mint."
        val planner = FlexiblePlanner(storage) { day }
        val fixture = planner.create(PlanVersion(day, title))
        val other = planner.create(PlanVersion(day, otherTitle))
        val id = FlexiblePlanner.identity(fixture, day)
        val otherId = FlexiblePlanner.identity(other, day)
        planner.saveJournalEntry(otherId, "Took the park route.", Instant.now())

        try {
            runEmptyComposeUiTest {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun await(matcher: SemanticsMatcher) = onNode(matcher).also {
                        waitUntil("one node matching $matcher", 12_000) {
                            onAllNodes(matcher).fetchSemanticsNodes().size == 1
                        }
                    }
                    fun button(label: String) = await(hasText(label) and hasClickAction()).also {
                        if (!it.isDisplayed()) it.performScrollTo()
                    }
                    fun click(label: String) = button(label).performClick()
                    fun editor() = await(hasTestTag("journal-entry-editor") and hasSetTextAction())
                    fun entry(value: String) = await(hasTestTag("journal-entry-body") and hasText(value))
                    fun searchFor(value: String) {
                        val search = await(hasSetTextAction())
                        search.performTextReplacement(value)
                        search.performImeAction()
                    }

                    click(title)
                    click("Add entry")
                    await(hasText("Add journal entry"))
                    button("Save entry").assertIsNotEnabled()
                    editor().performTextReplacement(text)
                    button("Save entry").assertIsEnabled().performClick()
                    entry(text)
                    click("Close")
                    assertEquals(text, storage.planSnapshot()?.journalEntries?.get(id)?.text)
                    assertNull(storage.planSnapshot()?.journalEntries?.get(FlexiblePlanner.identity(fixture, day.plusDays(1))))
                    assertEquals(Outcome.UNLOGGED, storage.planSnapshot()?.reports?.get(id)?.entry?.outcome ?: Outcome.UNLOGGED)

                    scenario.recreate()
                    click("History")
                    click("Journal")
                    searchFor("mint tomorrow")
                    await(hasText("1 entry"))
                    click(title)
                    entry(text)
                    click("Edit entry")
                    editor().performTextReplacement("An unsaved draft")
                    click("Cancel")
                    await(hasText("Discard changes?"))
                    click("Discard changes")
                    entry(text)
                    click("Edit entry")
                    editor().performTextReplacement(edited)
                    click("Save entry")
                    entry(edited)
                    click("Back to history")
                    await(hasText("No matching entries"))
                    searchFor(suffix)
                    await(hasText("2 entries"))
                    click("All reminders")
                    await(hasText("Filter by reminder"))
                    await(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()
                    await(hasText("1 entry"))
                    click(edited)
                    click("Edit entry")
                    click("Delete entry")
                    await(hasText("Delete journal entry?"))
                    click("Delete")
                    await(hasText("No matching entries"))
                    assertNull(storage.planSnapshot()?.journalEntries?.get(id))
                    assertEquals("Took the park route.", storage.planSnapshot()?.journalEntries?.get(otherId)?.text)
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                planner.deleteJournalEntry(id)
                planner.deleteJournalEntry(otherId)
                planner.delete(fixture)
                planner.delete(other)
            }
        }
    }

    @Test fun encryptedBackupCanRestoreAnUncompletedRemindersJournal() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminderJournalScenario") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = Preferences(context)
        val day = LocalDate.now()
        val planner = FlexiblePlanner(storage) { day }
        val at = Instant.now()
        val reminder = planner.create(PlanVersion(day, "Backup journal fixture"))
        val id = FlexiblePlanner.identity(reminder, day)
        val password = "journal device test password".toCharArray()
        val text = "Repotted the basil.\nWater it on Friday."
        try {
            val live = LiveStore(storage)
            if (live.read() == null) live.save(LiveState())
            planner.saveJournalEntry(id, text, at)
            val encrypted = ByteArrayOutputStream()
            LocalBackup.export(context, encrypted, password)
            planner.deleteJournalEntry(id)
            assertNull(storage.planSnapshot()?.journalEntries?.get(id))
            LocalBackup.read(context, ByteArrayInputStream(encrypted.toByteArray()), password).use { it.restore(context) }
            planner.refresh()
            assertEquals(JournalEntry(text, "Backup journal fixture", at, at), planner.state.journalEntries[id])
            assertEquals(Outcome.UNLOGGED, planner.entry(id).outcome)
        } finally {
            planner.deleteJournalEntry(id)
            planner.delete(reminder)
        }
    }
}
