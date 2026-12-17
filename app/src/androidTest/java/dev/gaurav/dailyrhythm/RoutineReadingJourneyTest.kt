package dev.gaurav.dailyrhythm

import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run with `-e routineReading true` on a disposable, unlocked emulator. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class RoutineReadingJourneyTest {
    @Test fun keepsChecklistAndReadingProgressOnTheirOpeningDates() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("routineReading") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val evidence = requireNotNull(context.getExternalFilesDir(null))
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        fun planner() = FlexiblePlanner(Preferences(context)) { today }
        val existingTitles = planner().state.items.values.flatMap { it.versions }.map { it.title }.toSet()
        fun fixtureTitle(title: String) =
            generateSequence(1) { it + 1 }.map { if (it == 1) title else "$title ($it)" }
                .first { it !in existingTitles }
        fun create(title: String, day: LocalDate, build: (PlanVersion) -> PlanVersion = { it }): String {
            val item = planner().create(build(PlanVersion(day, title, rule = RepeatRule(RepeatKind.ONCE, oneDate = day))))
            return FlexiblePlanner.identity(item, day)
        }

        val checkTitle = fixtureTitle("Plan the morning")
        val steps = listOf("Write down one priority", "Set out a notebook")
        val checklist = create(checkTitle, today) { it.copy(time = LocalTime.of(8, 0), checklist = steps) }
        val preserved = create(fixtureTitle("Drink a glass of water"), today)
        planner().report(preserved, Entry(Outcome.DONE, loggedAt = Instant.now()))
        val readingTitle = fixtureTitle("Read a chapter")
        val passage = "Read for ten quiet minutes."
        val reading = create(readingTitle, tomorrow) { it.copy(kind = ItemKind.RITUAL, content = listOf(passage), target = 2) }

        var step = "open the checklist"
        try {
            runEmptyComposeUiTest {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
                        waitUntil("one node matching $matcher", 10_000) {
                            onAllNodes(matcher).fetchSemanticsNodes().size == 1
                        }
                        return onNode(matcher)
                    }

                    fun click(matcher: SemanticsMatcher) {
                        val node = await(matcher and hasClickAction())
                        if (!node.isDisplayed()) node.performScrollTo()
                        node.performClick()
                    }

                    fun capture(name: String) {
                        waitForIdle()
                        device.captureSettledScreenshot(evidence, name)
                    }

                    click(hasText(checkTitle))
                    await(hasText("0 of 2 steps"))
                    click(hasText(steps.first()))
                    await(hasText("1 of 2 steps"))
                    assertEquals(setOf(steps.first()), planner().state.checkedSteps[checklist])
                    assertEquals(Outcome.UNLOGGED, planner().entry(checklist).outcome)
                    capture("routine-01-checklist")

                    step = "complete the checklist and undo only its occurrence"
                    click(hasText(steps.last()))
                    await(hasText("Undo completion"))
                    assertTrue(planner().entry(checklist).outcome in setOf(Outcome.DONE, Outcome.LATE))
                    assertEquals(Outcome.DONE, planner().entry(preserved).outcome)
                    capture("routine-02-checklist-complete")
                    click(hasText("Undo completion"))
                    await(hasText("Mark done"))
                    assertEquals(Outcome.UNLOGGED, planner().entry(checklist).outcome)
                    assertEquals(Outcome.DONE, planner().entry(preserved).outcome)
                    click(hasText("Close"))

                    step = "open the next day's reader and record one round"
                    click(hasContentDescription("Choose date · ${dayLabel(today)}"))
                    if (YearMonth.from(today) != YearMonth.from(tomorrow)) click(hasContentDescription("Next month"))
                    click(hasContentDescription(dayLabel(tomorrow)))
                    click(hasText("Choose date"))
                    click(hasText(readingTitle))
                    click(hasText("Open reading"))
                    await(hasText("Round 1 of 2"))
                    capture("routine-03-reading")
                    click(hasText("I read this round"))
                    await(hasText("Round 2 of 2"))
                    assertEquals(1, planner().state.rituals.getValue(reading).rounds)

                    step = "keep the reader's settings and round across Activity recreation"
                    click(hasText("Reading settings"))
                    await(hasText("Passage"))
                    await(hasText(passage))
                    capture("routine-04-reading-settings")
                    scenario.recreate()
                    await(hasText("Back to reading"))
                    assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                    await(hasText("Round 2 of 2"))
                    assertEquals(1, planner().state.rituals.getValue(reading).rounds)

                    step = "complete the reading, undo one round, and return to its opening date"
                    click(hasText("I read this round"))
                    await(hasText("Reading complete"))
                    assertEquals(2, planner().state.rituals.getValue(reading).rounds)
                    assertEquals(Outcome.UNLOGGED, planner().entry(reading).outcome)
                    onNode(hasText("Mark done")).assertDoesNotExist()
                    capture("routine-05-reading-complete")
                    click(hasText("Undo one round"))
                    await(hasText("Round 2 of 2"))
                    assertEquals(1, planner().state.rituals.getValue(reading).rounds)
                    click(hasText("I read this round"))
                    click(hasText("Back to Today"))
                    await(hasContentDescription("Choose date · ${dayLabel(tomorrow)}"))
                    assertEquals(2, planner().state.rituals.getValue(reading).rounds)
                    assertEquals(Outcome.DONE, planner().entry(preserved).outcome)
                }
            }
        } catch (failure: Throwable) {
            runCatching { device.captureSettledScreenshot(evidence, "routine-failure") }
            runCatching { device.dumpWindowHierarchy(evidence.resolve("routine-failure.xml")) }
            throw AssertionError("Routine journey failed at '$step': ${failure.message}", failure)
        }
    }
}
