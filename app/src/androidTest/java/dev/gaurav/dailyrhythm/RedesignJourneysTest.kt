package dev.gaurav.dailyrhythm

import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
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
    private val searchTerm = "balcony herbs"
    private var step = "seed reminders with alerts off"

    @Test fun navigateAndPreserveChangesAcrossRedesignedSurfaces() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("redesignJourneys") == "true")
        val evidence = requireNotNull(context.getExternalFilesDir(null))
        try {
            seedFixtures()
            val planner = planner()
            val item = planner.state.items.values.single { it.at(today)?.title == agendaTitle }
            val occurrenceId = FlexiblePlanner.identity(item.id, today)

            runEmptyComposeUiTest {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
                        waitUntil("one node matching $matcher", 10_000) {
                            onAllNodes(matcher).fetchSemanticsNodes().size == 1
                        }
                        return onNode(matcher)
                    }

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

                    fun backTo(destination: SemanticsMatcher) {
                        assertTrue("Android Back was not dispatched",
                            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                        await(destination)
                    }

                    fun hideKeyboard() {
                        val ime = WindowInsetsCompat.Type.ime()
                        scenario.onActivity { activity ->
                            val window = activity.window
                            WindowCompat.getInsetsController(window, window.decorView).hide(ime)
                        }
                        waitUntil("keyboard hidden", 5_000) {
                            var hidden = false
                            scenario.onActivity { activity ->
                                hidden = ViewCompat.getRootWindowInsets(activity.window.decorView)?.isVisible(ime) != true
                            }
                            hidden
                        }
                    }

                    fun awaitSelected(value: String) {
                        await(hasText(value) and (isSelected() or isOn())).assertIsDisplayed()
                    }

                    fun pickDay(current: LocalDate, target: LocalDate) {
                        if (YearMonth.from(current) != YearMonth.from(target)) {
                            click(hasContentDescription(if (target > current) "Next month" else "Previous month"))
                        }
                        click(hasContentDescription(dayLabel(target)))
                        click(hasText("Choose date"))
                    }

                    fun captureScreen(name: String) {
                        waitForIdle()
                        capture(evidence, name)
                    }

                    try {
                        step = "complete and undo a Today occurrence"
                        goToTab("Today")
                        captureScreen("today-populated")
                        click(hasContentDescription("Mark $agendaTitle done"))
                        await(hasContentDescription("Undo completion of $agendaTitle"))
                        assertEquals(Outcome.DONE, planner().entry(occurrenceId).outcome)
                        click(hasContentDescription("Undo completion of $agendaTitle"))
                        await(hasContentDescription("Mark $agendaTitle done"))
                        assertEquals(Outcome.UNLOGGED, planner().entry(occurrenceId).outcome)

                        step = "search existing schedules and return from the editor"
                        goToTab("Reminders")
                        await(hasText("Schedules"))
                        captureScreen("library-01-reminders")
                        val search = hasSetTextAction()
                        if (onAllNodes(search).fetchSemanticsNodes().isEmpty()) {
                            click(hasText("Search") or hasContentDescription("Search"))
                        }
                        await(search).performTextReplacement(searchTerm)
                        await(search and editableText(searchTerm))
                        hideKeyboard()
                        await(hasText("1 schedule"))
                        click(hasText(agendaTitle))
                        await(hasText("Edit reminder"))
                        await(search and editableText(agendaTitle))
                        backTo(search and editableText(searchTerm))
                        await(hasText("1 schedule"))
                        await(hasText(agendaTitle))

                        step = "select a reminder by identity and open its older record"
                        goToTab("History")
                        val historyDate = hasContentDescription("Choose date · ${dayLabel(yesterday)}")
                        val chooseDate = hasContentDescription("Choose date · ", substring = true)
                        await(chooseDate)
                        if (onAllNodes(historyDate).fetchSemanticsNodes().isEmpty()) {
                            click(chooseDate)
                            pickDay(today, yesterday)
                        }
                        await(hasContentDescription("Choose date · ${dayLabel(yesterday)}"))
                        captureScreen("history-01-history")
                        await(hasText(originalTitle))
                        await(hasText(otherTitle))
                        click(hasText("All reminders"))
                        await(hasText("Filter by reminder"))
                        click(hasText(renamedTitle))
                        await(hasText(originalTitle))
                        onNode(hasText(otherTitle)).assertDoesNotExist()
                        click(hasText(originalTitle))
                        await(hasText("Outcome"))
                        captureScreen("history-02-record")
                        backTo(hasText(renamedTitle))
                        onNode(hasText("Outcome")).assertDoesNotExist()
                        await(hasText(originalTitle))
                        onNode(hasText(otherTitle)).assertDoesNotExist()

                        step = "open Settings categories and return to History"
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
                        captureScreen("settings-02-dark")
                        click(hasText("Pure black"))
                        awaitSelected("Pure black")
                        scenario.recreate()
                        await(hasText("Appearance") and !hasClickAction())
                        awaitSelected("Pure black")
                        captureScreen("settings-03-pure-black")
                        click(hasText("Light"))
                        awaitSelected("Light")
                        captureScreen("settings-04-light")
                        click(hasText("Follow system"))
                        awaitSelected("Follow system")
                        backTo(hasText("Settings"))
                        backTo(hasText(renamedTitle))
                        await(hasText(originalTitle))

                        step = "move only the selected occurrence to tomorrow"
                        goToTab("Today")
                        click(hasText(agendaTitle))
                        await(hasText("Edit reminder"))
                        captureScreen("occurrence-01-detail")
                        click(hasText("Move or skip"))
                        click(hasText("Move this occurrence"))
                        await(hasText("Move occurrence"))
                        click(hasText("Date"))
                        pickDay(today, tomorrow)
                        click(hasText("Move"))
                        await(hasContentDescription("Choose date · ${dayLabel(today)}"))
                        onNode(hasText(agendaTitle)).assertDoesNotExist()
                        assertTrue("Original occurrence is still scheduled on Today",
                            planner().occurrences(today).none { it.id == occurrenceId && it.scheduled })
                        val moved = planner().occurrences(tomorrow).single { it.id == occurrenceId }
                        assertTrue("Moved occurrence is missing", moved.scheduled)
                        assertEquals(LocalTime.of(8, 15), moved.time)

                        step = "restore the occurrence to its original date"
                        click(hasContentDescription("Choose date · ${dayLabel(today)}"))
                        pickDay(today, tomorrow)
                        click(hasText(agendaTitle))
                        click(hasText("Move or skip"))
                        click(hasText("Restore schedule"))
                        await(hasContentDescription("Choose date · ${dayLabel(tomorrow)}"))
                        onNode(hasText(agendaTitle)).assertDoesNotExist()
                        assertTrue("Restored occurrence is still scheduled for tomorrow",
                            planner().occurrences(tomorrow).none { it.id == occurrenceId && it.scheduled })
                        val restored = planner().occurrences(today).single { it.id == occurrenceId }
                        assertTrue("Restored occurrence is missing from Today", restored.scheduled)
                        assertEquals(LocalTime.of(8, 15), restored.time)
                        assertEquals(item, planner().state.items[item.id])
                        click(hasText("Back to today"))
                        await(hasContentDescription("Mark $agendaTitle done"))
                    } catch (failure: Throwable) {
                        captureFailure(evidence)
                        throw failure
                    }
                }
            }
        } catch (failure: Throwable) {
            throw AssertionError("Redesign journey failed at '$step': ${failure.message}", failure)
        }
    }

    private fun seedFixtures() {
        LiveReminders(context).initialize()
        val planner = planner(yesterday)
        planner.create(PlanVersion(today, agendaTitle, time = LocalTime.of(8, 15),
            rule = RepeatRule(RepeatKind.ONCE, oneDate = today)))

        // Both records appear on the same day. The filter uses the schedule's current title,
        // while the older record keeps the title that was in use when it was logged.
        val original = PlanVersion(yesterday, originalTitle, time = LocalTime.of(7, 30))
        val renamedId = planner.create(original)
        val otherId = planner.create(PlanVersion(yesterday, otherTitle, time = LocalTime.of(7, 0)))
        fun loggedAt(hour: Int) = yesterday.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant()
        planner.report(FlexiblePlanner.identity(renamedId, yesterday), Entry(Outcome.DONE, loggedAt = loggedAt(9)))
        planner.report(FlexiblePlanner.identity(otherId, yesterday), Entry(Outcome.SKIPPED, loggedAt = loggedAt(8)))
        planner.edit(renamedId, original.copy(from = today, title = renamedTitle))
    }

    private fun planner(asOf: LocalDate = today) = FlexiblePlanner(Preferences(context)) { asOf }

    private fun editableText(value: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(value))

    private fun capture(evidence: File, name: String) {
        device.captureSettledScreenshot(evidence, name)
    }

    private fun captureFailure(evidence: File) {
        runCatching { capture(evidence, "redesign-failure") }
        runCatching { device.dumpWindowHierarchy(File(evidence, "redesign-failure.xml")) }
    }
}
