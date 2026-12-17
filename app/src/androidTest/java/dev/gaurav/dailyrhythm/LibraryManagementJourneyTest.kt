package dev.gaurav.dailyrhythm

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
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
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run with `-e libraryManagement true` on a disposable, unlocked emulator. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LibraryManagementJourneyTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    @Test fun reorderingAndManagingPreservesOrderAndPastActivity() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("libraryManagement") == "true")
        val evidence = requireNotNull(context.getExternalFilesDir(null))
        val preferences = Preferences(context)
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val planner = FlexiblePlanner(preferences) { yesterday }
        val order = ReminderOrder(preferences)
        val originalOrder = preferences.get("reminder.order.v1")
        val fixtures = mutableListOf<String>()
        val run = System.currentTimeMillis().toString().takeLast(6)
        val first = "Prep the gym bag $run"
        val second = "Water the window box $run"
        var step = "seed two library fixtures with a past report"

        try {
            val firstId = planner.create(PlanVersion(yesterday, first)).also(fixtures::add)
            val secondId = planner.create(PlanVersion(yesterday, second)).also(fixtures::add)
            val reportId = FlexiblePlanner.identity(secondId, yesterday)
            val completedAt = LocalTime.of(8, 45)
            val loggedAt = yesterday.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant()
            planner.report(reportId, Entry(Outcome.DONE, completedAt, loggedAt))
            val activeIds = planner.state.items.values.filter { item ->
                item.id !in planner.state.deleted && item.id !in fixtures &&
                    (item.at(today) ?: item.versions.minByOrNull { it.from })?.archived == false
            }.map(PlanItem::id)
            order.save("reminders", orderTiles(activeIds, order.read("reminders")) + listOf(firstId, secondId))

            runEmptyComposeUiTest {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
                        waitUntil("one node matching $matcher", 10_000) {
                            onAllNodes(matcher).fetchSemanticsNodes().size == 1
                        }
                        return onNode(matcher)
                    }

                    fun show(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
                        if (!node.isDisplayed()) node.performScrollTo()
                        return node.assertIsDisplayed()
                    }

                    fun click(matcher: SemanticsMatcher) {
                        show(await(matcher and hasClickAction())).performClick()
                    }

                    fun label(text: String) = click(hasText(text))
                    fun description(text: String) = click(hasContentDescription(text))
                    fun capture(name: String) {
                        waitForIdle()
                        assertTrue(device.takeScreenshot(File(evidence, "library-management-$name.png")))
                    }

                    fun assertStoredOrder() {
                        val saved = order.read("reminders")
                        assertTrue(firstId in saved && secondId in saved)
                        assertTrue(saved.indexOf(secondId) < saved.indexOf(firstId))
                    }

                    try {
                        step = "enter Reorder and move the second schedule up"
                        label("Reminders")
                        description("Reminder options")
                        label("Reorder")
                        show(await(hasText("Reorder reminders")))
                        description("Move $second up")
                        assertStoredOrder()
                        capture("01-reordered")
                        label("Done")
                        onNode(hasContentDescription("Move $second up")).assertDoesNotExist()

                        step = "recreate the app and verify the saved visual order"
                        scenario.recreate()
                        await(hasText("Reminders") and !hasClickAction())
                        val firstRow = show(await(hasText(first)))
                        val secondRow = show(await(hasText(second)))
                        assertTrue(secondRow.fetchSemanticsNode().positionInRoot.y < firstRow.fetchSemanticsNode().positionInRoot.y)
                        assertStoredOrder()

                        step = "archive through the schedule editor"
                        label(second)
                        label("Manage reminder")
                        label("Archive reminder")
                        await(hasText("Archive reminder?"))
                        label("Cancel")
                        await(hasText("Manage reminder") and !hasClickAction())
                        label("Archive reminder")
                        label("Archive")
                        await(hasText("Reminders") and !hasClickAction())
                        onNode(hasText(second)).assertDoesNotExist()
                        planner.refresh()
                        assertTrue(requireNotNull(planner.state.items[secondId]?.at(today)).archived)
                        assertEquals(Outcome.DONE, planner.entry(reportId).outcome)

                        step = "show Archived, restore and keep the filter"
                        description("Filter reminders")
                        await(hasText("Filter reminders"))
                        label("Archived")
                        show(await(hasText(second)))
                        description("Reminder options")
                        onNode(hasText("Reorder")).assertDoesNotExist()
                        device.pressBack()
                        capture("02-archived")
                        label(second)
                        label("Manage reminder")
                        await(hasText("Archived reminder"))
                        label("Restore reminder")
                        await(hasText("Reminders") and !hasClickAction())
                        await(hasText("Archived") and hasClickAction())
                        onNode(hasText(second)).assertDoesNotExist()
                        label("Clear filter")
                        show(await(hasText(second)))
                        assertStoredOrder()
                        planner.refresh()
                        assertFalse(requireNotNull(planner.state.items[secondId]?.at(today)).archived)
                        assertEquals(Outcome.DONE, planner.entry(reportId).outcome)
                        assertEquals(completedAt, planner.entry(reportId).actual)
                        capture("03-restored")
                    } catch (failure: Throwable) {
                        runCatching { device.takeScreenshot(File(evidence, "library-management-failure.png")) }
                        runCatching { device.dumpWindowHierarchy(File(evidence, "library-management-failure.xml")) }
                        throw failure
                    }
                }
            }
        } catch (failure: Throwable) {
            throw AssertionError("Library management failed at '$step': ${failure.message}", failure)
        } finally {
            if (fixtures.isNotEmpty()) {
                val state = FlexiblePlanner(preferences) { today }.state
                val reportIds = fixtures.map { FlexiblePlanner.identity(it, yesterday) }
                preferences.savePlan(state.copy(items = state.items - fixtures, reports = state.reports - reportIds))
                preferences.put("reminder.order.v1", originalOrder)
            }
        }
    }
}
