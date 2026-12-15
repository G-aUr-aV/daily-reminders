package dev.gaurav.dailyrhythm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/** Exercises the normal Android app routes with the six reminders from the Horizon Figma frame. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w411dp-h891dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HorizonNativeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun todayCompletionUpdatesProgressAndSurvivesRecreation() {
        val studioOccurrence = addFixture(Appearance.DARK)
        val markDone = compose.onNodeWithContentDescription("Mark Call the studio done")
        val undoCompletion = compose.onNodeWithContentDescription("Undo completion of Call the studio")
        val laterReminder = compose.onNodeWithText("Send the revised proposal")

        compose.onNodeWithText("2 of 6 completed").assertIsDisplayed()
        markDone.assertIsDisplayed()
        val laterPosition = laterReminder.fetchSemanticsNode().boundsInRoot.top
        capture("horizon-before")

        compose.onNodeWithText("Call the studio").performClick()
        compose.onNodeWithText("Mark done").assertIsDisplayed()
        compose.onNodeWithText("Add entry").assertIsDisplayed()
        compose.onNodeWithText("Move or skip").performScrollTo().assertIsDisplayed()
        capture("horizon-occurrence-dark")
        compose.onNodeWithText("Close").performScrollTo().performClick()

        markDone.performClick()
        compose.onNodeWithText("3 of 6 completed").assertIsDisplayed()
        undoCompletion.assertIsDisplayed()
        assertEquals("Completing a reminder keeps the later rows in place",
            laterPosition, laterReminder.fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNodeWithText("Marked done").assertIsDisplayed()
        capture("horizon-after")

        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("2 of 6 completed").assertIsDisplayed()
        markDone.assertIsDisplayed()
        assertEquals(Outcome.UNLOGGED, savedOutcome(studioOccurrence))

        // Cancel an unrelated inline draft without losing the schedule or progress.
        compose.onNodeWithContentDescription("Add reminder").performClick()
        compose.onNodeWithText("Reminder title").assertIsDisplayed()
        compose.onNodeWithText("Anytime").assertIsDisplayed()
        assertFullWidthDock()
        capture("horizon-quick-entry-blank-dark")
        compose.onNodeWithText("Reminder title").performTextInput("Unfinished draft")
        compose.onNodeWithText("Choose time", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Hour").performTextReplacement("10")
        compose.onNodeWithText("Minute").performTextReplacement("00")
        compose.onNodeWithText("AM").performClick()
        compose.onNodeWithText("Set time").performClick()
        compose.onNodeWithText("Create reminder").performScrollTo().assertIsDisplayed()
        capture("horizon-quick-entry-scheduled-dark")
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.onNodeWithText("Unfinished draft").assertDoesNotExist()
        compose.onNodeWithText("2 of 6 completed").performScrollTo().assertIsDisplayed()

        markDone.performScrollTo().performClick()
        assertTrue(savedOutcome(studioOccurrence) in setOf(Outcome.DONE, Outcome.LATE))
        tab("History")
        compose.onNodeWithText("Activity").assertIsSelected()
        compose.onNodeWithText("Call the studio").assertIsDisplayed()
        compose.onNodeWithText("Send the revised proposal").assertDoesNotExist()
        assertFullWidthDock()
        capture("horizon-history")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Call the studio").assertIsDisplayed()
        tab("Today")
        compose.onNodeWithText("3 of 6 completed").assertIsDisplayed()
        undoCompletion.assertIsDisplayed()
    }

    @Test fun calendarChoiceSavesIndependentlyOfTheScheduleAndAlerts() {
        val itemId = FlexiblePlanner.parts(addFixture(Appearance.DARK)).first
        fun snapshot() = compose.runOnIdle {
            val prefs = Preferences(compose.activity)
            requireNotNull(prefs.planSnapshot()) to prefs.liveSnapshot()
        }
        fun openSettings() {
            compose.onNodeWithText("Call the studio").performScrollTo().performClick()
            compose.onNodeWithText("More settings").performScrollTo().performClick()
        }
        val before = snapshot()
        tab("Reminders")
        openSettings()
        compose.onNodeWithText("Sync to calendar").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithText("Calendar duration").assertDoesNotExist()
        capture("calendar-switch-off")
        compose.onNodeWithText("Save changes").performClick()
        val after = snapshot()
        val updated = after.first.items.getValue(itemId)
        assertTrue(!updated.calendar.enabled)
        assertEquals(before.first.copy(items = before.first.items + (itemId to updated)), after.first)
        assertEquals(before.first.items.getValue(itemId).versions, updated.versions)
        assertEquals(before.second, after.second)
        compose.activityRule.scenario.recreate()
        openSettings()
        compose.onNodeWithText("Sync to calendar").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("Calendar duration").performScrollTo().assertIsDisplayed()
        capture("calendar-switch-resume")
        compose.onNodeWithText("Save changes").performClick()
        assertTrue(snapshot().first.items.getValue(itemId).calendar.resumedAt != null)
    }

    @Test fun themeAndLargeTextKeepReminderActionsReachable() {
        addFixture(Appearance.LIGHT)
        capture("horizon-light")

        tab("Reminders")
        compose.onNodeWithText("Search reminders").assertIsDisplayed()
        capture("horizon-library-light")
        compose.onNodeWithText("Call the studio").performScrollTo().performClick()
        compose.onNodeWithText("Save changes").assertIsDisplayed()
        capture("horizon-editor-light")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Data & backup").assertIsDisplayed()
        capture("horizon-settings-light")

        compose.onNodeWithText("Appearance").performClick()
        compose.onNodeWithText("Dark").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("2 of 6 completed").assertIsDisplayed()
        capture("horizon-appearance-dark")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Alerts & sounds").performClick()
        compose.onNodeWithText("Android access").assertIsDisplayed()
        capture("horizon-alert-settings-dark")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").performClick()

        compose.onNodeWithText("Call the studio").performScrollTo().performClick()
        compose.onNodeWithText("Type date and time").assertIsDisplayed()
        compose.onNodeWithText("More settings").performScrollTo().performClick()
        compose.onNodeWithText("Calendar duration").performScrollTo().assertIsDisplayed()
        capture("horizon-editor-expanded-dark")
        compose.onNodeWithText("Title").performScrollTo().performTextReplacement("Unfinished edit")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("Unfinished edit").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.onNodeWithText("Call the studio").assertIsDisplayed()

        compose.onNodeWithContentDescription("Schedule options").performClick()
        compose.onNodeWithText("Import reminders").performClick()
        compose.onNodeWithText("Keep your existing reminders").assertIsDisplayed()
        compose.onNodeWithText("Choose backup").assertIsDisplayed()
        capture("horizon-import-dark")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").performClick()
        compose.onNodeWithText("Pure black").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        tab("Today")
        RuntimeEnvironment.setQualifiers("en-rUS-w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Add reminder").assertIsDisplayed()
        compose.onNodeWithText("2 of 6 completed").performScrollTo().assertIsDisplayed()
        for (label in listOf("Reminders", "History")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("$label stays on one line at 200% text", 1, layout.lineCount)
            assertEquals("$label is complete at 200% text", label.length, layout.getLineEnd(0, visibleEnd = true))
        }
        capture("horizon-compact-pure-black")

        val markDone = compose.onNodeWithContentDescription("Mark Call the studio done")
        markDone.performScrollTo().assertIsDisplayed()
        val target = markDone.fetchSemanticsNode().boundsInRoot
        assertTrue("The completion control must offer a 48 dp touch target",
            target.width >= 48f && target.height >= 48f)
        markDone.performClick()
        compose.onNodeWithText("Undo").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Mark Call the studio done").assertExists()
    }

    private fun addFixture(appearance: Appearance): String {
        val studioOccurrence = compose.runOnIdle {
            val prefs = Preferences(compose.activity)
            val today = LocalDate.now()
            val planner = FlexiblePlanner(prefs) { today }
            val daily = RepeatRule(RepeatKind.DAILY)
            val once = RepeatRule(RepeatKind.ONCE, oneDate = today)

            fun add(title: String, hour: Int, minute: Int, rule: RepeatRule): String {
                val time = LocalTime.of(hour, minute)
                val item = planner.create(PlanVersion(today, title, time = time, rule = rule))
                return FlexiblePlanner.identity(item, today)
            }

            val walk = add("Morning walk", 7, 0, daily)
            val plants = add("Water the plants", 8, 30, daily)
            val studio = add("Call the studio", 10, 0, once)
            add("Send the revised proposal", 13, 30, once)
            add("Pick up groceries", 18, 0, once)
            add("Read before bed", 21, 30, daily)
            planner.report(walk, Entry(Outcome.DONE, LocalTime.of(7, 0)))
            planner.report(plants, Entry(Outcome.DONE, LocalTime.of(8, 30)))
            if (today.dayOfWeek.value <= 5) planner.setDayType(today, DayType.HOME)
            appearance.save(prefs)
            Settings.System.putString(compose.activity.contentResolver, Settings.System.TIME_12_24, "12")
            studio
        }
        compose.activityRule.scenario.recreate()
        return studioOccurrence
    }

    private fun savedOutcome(occurrence: String): Outcome = compose.runOnIdle {
        FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }.entry(occurrence).outcome
    }

    private fun dockTab(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun tab(label: String) = dockTab(label).performClick()

    private fun assertFullWidthDock() {
        compose.onNodeWithContentDescription("Add reminder").assertDoesNotExist()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val tabs = listOf("Today", "Reminders", "History").map {
            dockTab(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertEquals("Dock starts 8 dp from the left edge", root.left + 8f, tabs.first().left, 1f)
        assertEquals("Dock ends 8 dp from the right edge", root.right - 8f, tabs.last().right, 1f)
        for ((left, right) in tabs.zipWithNext()) {
            assertEquals("Adjacent tabs meet without a gap", left.right, right.left, 1f)
            assertEquals("Adjacent tabs have equal widths", left.width, right.width, 1f)
        }
    }

    private fun capture(name: String) {
        compose.checkLayout(name)
        compose.waitForIdle()
        compose.runOnIdle {
            val view = WindowInspector.getGlobalWindowViews().last { it.isShown }
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/reports/quiet-native/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
