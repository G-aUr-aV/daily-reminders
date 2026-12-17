package dev.gaurav.dailyrhythm

import android.view.KeyEvent
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run with `-e redesignJourneys true` on a disposable, unlocked emulator. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class RedesignJourneysTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val today = LocalDate.now()
    private val yesterday = today.minusDays(1)
    private val tomorrow = today.plusDays(1)
    private val agendaTitle = "Water the balcony herbs"
    private val originalTitle = "Sort the recycling"
    private val renamedTitle = "Take out the recycling"
    private val otherTitle = "Pack the lunchbox"
    private val moveTitle = "Refresh the potting soil"
    private val moveTime = LocalTime.of(8, 15)
    private val agendaTime = LocalTime.of(6, 30)

    @Test fun completesAndUndoesTodayOccurrence() = journey("today") {
        val item = seedAgenda(agendaTitle, agendaTime)
        val occurrenceId = FlexiblePlanner.identity(item.id, today)
        planner().report(occurrenceId, Entry())

        screen {
            val markDone = hasContentDescription("Mark $agendaTitle done")
            val markedDone = hasText("Marked done")
            step = "complete the Today reminder"
            goToTab("Today")
            captureScreen("today-populated")
            click(markDone)
            await(markedDone)
            assertTrue(planner().entry(occurrenceId).outcome in setOf(Outcome.DONE, Outcome.LATE))
            assertTrue(planner().isArchived(item.id, today))
            step = "undo the completion"
            click(hasText("Undo"))
            await(markDone)
            assertEquals(Outcome.UNLOGGED, planner().entry(occurrenceId).outcome)
            assertFalse(planner().isArchived(item.id, today))

            step = "let the completion message disappear"
            click(markDone)
            await(markedDone)
            awaitGone(markedDone, timeoutMillis = 15_000)
            assertTrue(planner().entry(occurrenceId).outcome in setOf(Outcome.DONE, Outcome.LATE))
        }
    }

    @Test fun keepsLibrarySearchWhenReturningFromEditor() = journey("library") {
        val matchingTitle = "Water the greenhouse herbs"
        val nonMatchingTitle = "Wash the reusable bottles"
        seedAgenda(matchingTitle, agendaTime)
        seedAgenda(nonMatchingTitle, moveTime)

        screen {
            step = "search for an existing schedule"
            goToTab("Reminders")
            await(hasText("Reminders") and !hasClickAction())
            await(hasText(nonMatchingTitle))
            captureScreen("library-01-reminders")
            val editable = hasSetTextAction()
            await(editable and hasText("Search reminders")).performClick()
            await(editable and isFocused()).performTextInput("greenhouse herbs")
            await(hasText("1 reminder"))
            await(hasText(matchingTitle))
            node(hasText(nonMatchingTitle)).assertDoesNotExist()
            step = "return from the editor to the filtered library"
            click(hasText(matchingTitle))
            await(hasText("Edit reminder"))
            await(editable and editableText(matchingTitle))
            awaitEditorFocus()
            backTo(hasText("Reminders") and !hasClickAction())
            await(hasText("1 reminder"))
            await(hasText(matchingTitle))
            node(hasText(nonMatchingTitle)).assertDoesNotExist()
            click(hasContentDescription("Clear search"))
            await(hasText(nonMatchingTitle))
        }
    }

    @Test fun filtersOlderRecordsByCurrentReminderIdentity() = journey("history") {
        seedHistory()

        screen {
            step = "open the historical date"
            goToTab("History")
            val historyDate = hasContentDescription("Choose date · ${dayLabel(yesterday)}")
            val chooseDate = hasContentDescription("Choose date · ", substring = true)
            await(chooseDate)
            if (all(historyDate) == 0) {
                click(chooseDate)
                pickDay(today, yesterday)
            }
            await(historyDate)
            captureScreen("history-01-history")
            await(hasText(originalTitle))
            await(hasText(otherTitle))
            step = "filter History by the reminder's current identity"
            click(hasText("Filters"))
            click(hasText("Filter by reminder"))
            await(hasText("All reminders"))
            click(hasText(renamedTitle))
            awaitGone(hasText("All reminders"))
            val selectedFilter = hasText(renamedTitle) and !hasClickAction()
            await(selectedFilter)
            await(hasText(originalTitle))
            node(hasText(otherTitle)).assertDoesNotExist()
            step = "open the older record and return without losing the filter"
            click(hasText(originalTitle))
            await(hasText("Outcome"))
            captureScreen("history-02-record")
            backTo(selectedFilter)
            awaitGone(hasText("Outcome"))
            await(historyDate)
            await(hasText(originalTitle) and hasClickAction())
            node(hasText(otherTitle)).assertDoesNotExist()
        }
    }

    @Test fun browsesSettingsAndRestoresAppearanceAfterRecreation() = journey("settings") {
        val preferences = Preferences(context)
        val previous = listOf(Appearance.KEY, Appearance.AMOLED_KEY, Edition.KEY).associateWith(preferences::get)

        try {
            screen {
                click(hasContentDescription("Settings"))
                await(hasText("Settings"))
                captureScreen("settings-01-settings")
                for ((category, control) in listOf(
                    "Alerts & sounds" to "Default snooze",
                    "Schedule & calendar" to "Usual office days",
                    "Data & backup" to "Automatic encrypted backup"
                )) {
                    step = "open and leave the Settings category $category"
                    click(hasText(category))
                    bringIntoView(await(hasText(control)))
                    backTo(hasText("Settings"))
                }

                step = "change appearance and restore it after Activity recreation"
                click(hasText("Appearance"))
                await(hasText("Appearance") and !hasClickAction())
                click(hasText("Dark"))
                awaitSelected("Dark")
                click(hasText("Christmas"))
                awaitSelected("Christmas")
                assertEquals(Edition.CHRISTMAS, Edition.read(preferences))
                captureScreen("settings-02-dark")
                click(hasText("Pure black"))
                awaitSelected("Pure black")
                recreate()
                await(hasText("Appearance") and !hasClickAction())
                awaitSelected("Pure black")
                bringIntoView(await(hasText("Christmas") and isSelected()))
                assertEquals(Appearance.PURE_BLACK, Appearance.read(preferences))
                assertEquals(Edition.CHRISTMAS, Edition.read(preferences))
                captureScreen("settings-03-pure-black")
                click(hasText("Light"))
                awaitSelected("Light")
                captureScreen("settings-04-light")
                click(hasText("Follow system"))
                awaitSelected("Follow system")
                assertEquals(Edition.CHRISTMAS, Edition.read(preferences))
                backTo(hasText("Settings"))
                await(hasText("Christmas · Follow system"))
                backTo(hasContentDescription("Choose date · ${dayLabel(today)}"))

                step = "inspect this week and return to the same day"
                click(hasContentDescription("Show week"))
                await(hasContentDescription("View ${dayLabel(today)}") and isSelected())
                captureScreen("settings-05-christmas-week")
                click(hasContentDescription("Hide week"))
                await(hasContentDescription("Show week"))
            }
        } finally {
            preferences.putAll(previous)
        }
    }

    @Test fun movesAndRestoresOnlyTheSelectedOccurrence() = journey("occurrence") {
        val item = seedAgenda(moveTitle, moveTime)
        val occurrenceId = FlexiblePlanner.identity(item.id, today)
        val planner = planner()
        while (planner.state.changes[occurrenceId].orEmpty().isNotEmpty()) planner.undoItem(occurrenceId)

        screen {
            step = "move an occurrence to tomorrow"
            goToTab("Today")
            click(hasText(moveTitle))
            await(hasText("Edit reminder"))
            captureScreen("occurrence-01-detail")
            click(hasText("Move or skip"))
            click(hasText("Move this occurrence"))
            await(hasText("Move occurrence"))
            click(hasText("Date"))
            pickDay(today, tomorrow)
            click(hasText("Move"))
            await(hasContentDescription("Choose date · ${dayLabel(today)}"))
            await(hasText("Occurrence moved")).assertIsDisplayed()
            node(hasText(moveTitle)).assertDoesNotExist()
            assertTrue("Original occurrence is still scheduled on Today",
                planner().occurrences(today).none { it.id == occurrenceId && it.scheduled })
            val moved = planner().occurrences(tomorrow).single { it.id == occurrenceId }
            assertTrue("Moved occurrence is missing", moved.scheduled)
            assertEquals(moveTime, moved.time)

            step = "restore the occurrence to its original date"
            click(hasContentDescription("Choose date · ${dayLabel(today)}"))
            pickDay(today, tomorrow)
            await(hasContentDescription("Choose date · ${dayLabel(tomorrow)}"))
            awaitGone(hasText("Occurrence moved"))
            awaitGone(hasText("Undo move"))
            click(hasText(moveTitle))
            await(hasText("Edit reminder"))
            click(hasText("Move or skip"))
            click(hasText("Undo move"))
            await(hasContentDescription("Choose date · ${dayLabel(tomorrow)}"))
            node(hasText(moveTitle)).assertDoesNotExist()
            assertTrue("Restored occurrence is still scheduled for tomorrow",
                planner().occurrences(tomorrow).none { it.id == occurrenceId && it.scheduled })
            val restored = planner().occurrences(today).single { it.id == occurrenceId }
            assertTrue("Restored occurrence is missing from Today", restored.scheduled)
            assertEquals(moveTime, restored.time)
            assertEquals(item, planner().state.items[item.id])
            click(hasText("Back to today"))
            await(hasContentDescription("Mark $moveTitle done"))
        }
    }

    private fun journey(name: String, actions: Journey.() -> Unit) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("redesignJourneys") == "true")
        val evidence = requireNotNull(context.getExternalFilesDir(null))
        LiveReminders(context).initialize()
        Journey(name, evidence).actions()
    }

    private inner class Journey(private val name: String, private val evidence: File) {
        fun screen(actions: Screen.() -> Unit) {
            runEmptyComposeUiTest {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    val screen = Screen(this, scenario, evidence)
                    try {
                        screen.actions()
                    } catch (failure: Throwable) {
                        captureFailure(evidence, name)
                        throw AssertionError("Redesign journey '$name' failed at '${screen.step}': ${failure.message}", failure)
                    }
                }
            }
        }
    }

    private inner class Screen(
        private val compose: ComposeUiTest,
        private val scenario: ActivityScenario<MainActivity>,
        private val evidence: File
    ) {
        var step = "open screen"

        fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
            compose.waitUntil("one node matching ${matcher.description}", 10_000) {
                all(matcher) == 1
            }
            return node(matcher)
        }

        fun all(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size

        fun awaitGone(matcher: SemanticsMatcher, timeoutMillis: Long = 5_000) {
            compose.waitUntil("no nodes matching ${matcher.description}", timeoutMillis) { all(matcher) == 0 }
        }

        fun node(matcher: SemanticsMatcher) = compose.onNode(matcher)

        fun bringIntoView(node: SemanticsNodeInteraction) {
            if (!node.isDisplayed()) node.performScrollTo()
            node.assertIsDisplayed()
        }

        fun click(matcher: SemanticsMatcher) {
            val node = await(matcher and hasClickAction())
            bringIntoView(node)
            node.performClick()
        }

        fun goToTab(label: String) = click(hasText(label))

        fun awaitEditorFocus() {
            // Only the full-screen editor owns the activity window. A history sheet
            // has a window of its own and must receive Back while it still has focus.
            compose.waitForIdle()
            val ime = WindowInsetsCompat.Type.ime()
            compose.waitUntil("app window focused and keyboard hidden", 5_000) {
                var ready = false
                scenario.onActivity { activity ->
                    val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
                    ready = activity.hasWindowFocus() && insets?.isVisible(ime) == false
                }
                ready
            }
        }

        fun backTo(destination: SemanticsMatcher) {
            compose.waitForIdle()
            // UiDevice.pressBack() also requires an accessibility event within one second.
            // Check actual key delivery here and use the Compose destination as the result.
            assertTrue("Android Back was not dispatched", device.pressKeyCode(KeyEvent.KEYCODE_BACK))
            await(destination)
        }

        fun awaitSelected(value: String) {
            await(hasText(value) and (isSelected() or isOn())).assertIsDisplayed()
        }

        fun recreate() = scenario.recreate()

        fun pickDay(current: LocalDate, target: LocalDate) {
            if (YearMonth.from(current) != YearMonth.from(target)) {
                click(hasContentDescription(if (target > current) "Next month" else "Previous month"))
            }
            click(hasContentDescription(dayLabel(target)))
            click(hasText("Choose date"))
        }

        fun captureScreen(name: String) {
            compose.waitForIdle()
            capture(evidence, name)
        }
    }

    private fun seedAgenda(title: String, time: LocalTime): PlanItem {
        val planner = planner()
        val existing = planner.state.items.values.singleOrNull { it.at(today)?.title == title }
        if (existing != null) return existing
        val id = planner.create(PlanVersion(today, title, time = time,
            rule = RepeatRule(RepeatKind.ONCE, oneDate = today)))
        return planner.state.items.getValue(id)
    }

    private fun seedHistory() {
        val planner = planner(yesterday)
        val original = PlanVersion(yesterday, originalTitle, time = LocalTime.of(7, 30))
        val renamedId = planner.state.items.values.singleOrNull { it.at(today)?.title == renamedTitle }?.id
            ?: planner.create(original)
        val otherId = planner.state.items.values.singleOrNull { it.at(today)?.title == otherTitle }?.id
            ?: planner.create(PlanVersion(yesterday, otherTitle, time = LocalTime.of(7, 0)))
        fun loggedAt(hour: Int) = yesterday.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant()
        planner.report(FlexiblePlanner.identity(renamedId, yesterday), Entry(Outcome.DONE, loggedAt = loggedAt(9)))
        planner.report(FlexiblePlanner.identity(otherId, yesterday), Entry(Outcome.SKIPPED, loggedAt = loggedAt(8)))
        planner.edit(renamedId, original.copy(from = today, title = renamedTitle))
    }

    private fun planner(asOf: LocalDate = today) = FlexiblePlanner(Preferences(context)) { asOf }

    private fun capture(evidence: File, name: String) {
        device.captureSettledScreenshot(evidence, name)
    }

    private fun captureFailure(evidence: File, journey: String) {
        runCatching { capture(evidence, "redesign-$journey-failure") }
        runCatching { device.dumpWindowHierarchy(File(evidence, "redesign-$journey-failure.xml")) }
    }
}
