package dev.gaurav.dailyrhythm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.provider.Settings
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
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

/** Real Compose destinations on a consistent six-reminder day, using synthetic local data. */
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
        fun openEditor() {
            compose.onNodeWithText("Call the studio").performScrollTo().performClick()
        }
        val before = snapshot()
        tab("Reminders")
        openEditor()
        compose.onNodeWithText("Sync to calendar").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithText("Duration").performScrollTo().assertIsDisplayed()
        capture("calendar-switch-off")
        compose.onNodeWithText("Save changes").performClick()
        val after = snapshot()
        val updated = after.first.items.getValue(itemId)
        assertTrue(!updated.calendar.enabled)
        assertEquals(before.first.copy(items = before.first.items + (itemId to updated)), after.first)
        assertEquals(before.first.items.getValue(itemId).versions, updated.versions)
        assertEquals(before.second, after.second)
        compose.activityRule.scenario.recreate()
        openEditor()
        compose.onNodeWithText("Sync to calendar").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("Duration").performScrollTo().assertIsDisplayed()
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
        compose.onNodeWithText("Duration").performScrollTo().assertIsDisplayed()
        capture("horizon-editor-expanded-dark")
        compose.onNodeWithText("Title").performScrollTo().performTextReplacement("Unfinished edit")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("Unfinished edit").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.onNodeWithText("Call the studio").assertIsDisplayed()

        compose.onNodeWithContentDescription("Reminder options").performClick()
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
        capture("horizon-compact-pure-black")
        for (label in listOf("Today", "Reminders", "History")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(label) and hasAnyAncestor(hasClickAction()), useUnmergedTree = true)
                .assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("$label stays on one line at 200% text", 1, layout.lineCount)
            assertEquals("$label is complete at 200% text", label.length, layout.getLineEnd(0, visibleEnd = true))
        }
        val firstTarget = compose.onNodeWithContentDescription("Undo completion of Morning walk")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The first reminder stays above the dock at double size", firstTarget.height >= 48f)

        val markDone = compose.onNodeWithContentDescription("Mark Call the studio done")
        markDone.performScrollTo().assertIsDisplayed()
        val target = markDone.fetchSemanticsNode().boundsInRoot
        assertTrue("The completion control must offer a 48 dp touch target",
            target.width >= 48f && target.height >= 48f)
        markDone.performClick()
        compose.onNodeWithText("Undo").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Mark Call the studio done").assertExists()
    }

    @Test fun wideDigitsStayTogetherBeforeTodayStacksTheTime() {
        compose.runOnIdle {
            val today = LocalDate.now()
            FlexiblePlanner(Preferences(compose.activity)) { today }
                .create(PlanVersion(today, "Walk", time = LocalTime.of(8, 8)))
            Settings.System.putString(compose.activity.contentResolver, Settings.System.TIME_12_24, "24")
        }
        RuntimeEnvironment.setFontScale(1.3f)
        compose.activityRule.scenario.recreate()
        val bounds = compose.onNodeWithText("08:08", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The four digits must fit one line", bounds.height < 2 * 19f)
        capture("living-clock-24-1.3")
    }

    @Test fun anytimeStaysWholeInAMixedLibrary() {
        compose.runOnIdle {
            val today = LocalDate.now()
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            planner.create(PlanVersion(today, "Morning reset", checklist = listOf("Open the curtains")))
            planner.create(PlanVersion(today, "Call the studio", time = LocalTime.of(22, 58)))
        }
        compose.activityRule.scenario.recreate()
        tab("Reminders")
        for ((scale, systemClock, time) in listOf(
            Triple(1f, "12", "10:58 PM"), Triple(1.15f, "24", "22:58"), Triple(2f, "12", "10:58 PM")
        )) {
            Settings.System.putString(compose.activity.contentResolver, Settings.System.TIME_12_24, systemClock)
            RuntimeEnvironment.setFontScale(scale)
            compose.activityRule.scenario.recreate()
            compose.onNodeWithText(time, substring = true, useUnmergedTree = true).assertExists()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("Anytime", substring = true, useUnmergedTree = true)
                .performScrollTo().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val start = layout.layoutInput.text.text.indexOf("Anytime")
            assertEquals("Anytime must fit at font scale $scale", layout.getLineForOffset(start),
                layout.getLineForOffset(start + "Anytime".lastIndex))
            capture("living-library-$systemClock-$scale")
        }
    }

    @Test fun everyEditionChangesItsPictureWhileThePickerStaysOpen() {
        addFixture(Appearance.DARK)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").performClick()
        compose.onNodeWithText(Edition.ROOFTOPS.label).assertIsSelected()

        // The selected state and buttons can be correct even with the previous light scene
        // behind white text. Sample the unobstructed sky beside the progress label.
        fun sky(edition: Edition, mode: Appearance): List<Int> {
            compose.onNodeWithText(mode.label).performClick().assertIsSelected()
            compose.checkLayout("appearance-${edition.id}-${mode.name}")
            val y = compose.onNodeWithText("2 of 6 completed").fetchSemanticsNode().boundsInRoot.center.y.toInt()
            return withFrame { bitmap ->
                (64..84).flatMap { x ->
                    val pixel = bitmap.getPixel(bitmap.width * x / 100, y)
                    listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                }
            }
        }

        fun distance(a: List<Int>, b: List<Int>) = a.zip(b).sumOf { (x, y) -> kotlin.math.abs(x - y) }
        for (edition in Edition.entries) {
            compose.onNodeWithText(edition.label).performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("Today").performScrollTo()
            val night = sky(edition, Appearance.DARK)
            val day = sky(edition, Appearance.LIGHT)
            val black = sky(edition, Appearance.PURE_BLACK)
            assertTrue("$edition should change at night", distance(day, night) > 0)
            assertTrue("$edition must show its night scene in Pure black", distance(black, night) < distance(black, day))
        }
    }

    @Test fun chooseAnEditionIndependentlyAndBrowseTheWeek() {
        val studio = addFixture(Appearance.DARK, includePast = true)
        val today = LocalDate.now()
        compose.onNodeWithContentDescription("Show week").performClick()
        capture("living-week")
        val neighbor = today.plusDays(if (today.dayOfWeek.value == 6) -1 else 1)
        compose.onNodeWithContentDescription("View ${dayLabel(neighbor)}").performClick().assertIsSelected()
        compose.onNodeWithText("Back to today").performClick()
        compose.onNodeWithContentDescription("View ${dayLabel(today)}").assertIsSelected()
        compose.onNodeWithContentDescription("Hide week").performClick()
        for (mode in listOf(Appearance.DARK, Appearance.LIGHT, Appearance.PURE_BLACK)) {
            for (edition in Edition.entries) {
                compose.onNodeWithContentDescription("Settings").performScrollTo().performClick()
                compose.onNodeWithText("Appearance").performClick()
                compose.onNodeWithText(mode.label).performScrollTo().performClick().assertIsSelected()
                compose.onNodeWithText(edition.label).performScrollTo().performClick().assertIsSelected()
                if (edition == Edition.CHRISTMAS && mode == Appearance.DARK) {
                    compose.activityRule.scenario.recreate()
                    compose.onNodeWithText(edition.label).assertIsSelected()
                    compose.onNodeWithText(mode.label).assertIsSelected()
                    capture("living-appearance")
                }
                compose.onNodeWithContentDescription("Back").performClick()
                compose.onNodeWithContentDescription("Back").performClick()
                compose.onNodeWithText("2 of 6 completed").assertIsDisplayed()
                compose.runOnIdle {
                    val preferences = Preferences(compose.activity)
                    assertEquals(mode, Appearance.read(preferences))
                    assertEquals(edition, Edition.read(preferences))
                }
                val frame = "living-${edition.id}-${mode.name.lowercase()}"
                capture(frame)
                compose.onNodeWithContentDescription("Show week").performClick()
                compose.onNodeWithContentDescription("View ${dayLabel(today)}").assertIsSelected()
                capture("$frame-week")
                compose.onNodeWithContentDescription("Hide week").performClick()
                compose.onNodeWithContentDescription("Mark Call the studio done").performClick()
                compose.onNodeWithText("3 of 6 completed").assertIsDisplayed()
                capture("$frame-complete")
                compose.onNodeWithText("Undo").performClick()
                compose.onNodeWithText("2 of 6 completed").assertIsDisplayed()
                assertEquals(Outcome.UNLOGGED, savedOutcome(studio))
            }
        }
        assertEquals(Outcome.UNLOGGED, savedOutcome(studio))
    }

    @Test fun browsingOtherDaysKeepsTheUnfinishedDraftAndCanGoBackAWeek() {
        addFixture(Appearance.DARK)
        val today = LocalDate.now()
        compose.onNodeWithContentDescription("Add reminder").performClick()
        compose.onNodeWithText("Reminder title").performTextInput("Bring the library book")
        compose.onNodeWithContentDescription("Show week").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Previous week").performScrollTo().performClick()
        compose.onNodeWithContentDescription("View ${dayLabel(today.minusWeeks(1))}").assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Resume draft for ${shortDate(today)}").performScrollTo().performClick()
        compose.onNodeWithText("Bring the library book").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("View ${dayLabel(today)}").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.onNodeWithText("2 of 6 completed").assertExists()
        compose.runOnIdle { assertEquals(6, FlexiblePlanner(Preferences(compose.activity)) { today }.state.items.size) }
    }

    @Test fun starterChecklistIsEditableAndDoesNotInstallAScheduleByItself() {
        compose.onNodeWithText("Pack your bag").performScrollTo().performClick()
        compose.onNodeWithText("Checklist").assertIsSelected()
        compose.onNodeWithText("Wallet").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertTrue(Preferences(compose.activity).planSnapshot()!!.items.isEmpty()) }
    }

    @Test fun theWeekChartOpensTheTappedDay() {
        addFixture(Appearance.DARK, includePast = true)
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val range = historyWeekRange(DateWindow(today.minusDays(6), today))
        tab("History")
        compose.onNodeWithText("Week").performClick()
        compose.onNodeWithText("15 of 24 completed").assertIsDisplayed()
        compose.onNodeWithText(range).assertIsDisplayed()
        capture("living-history-week")
        compose.onNodeWithText("This week").assertDoesNotExist()
        val day = compose.onNodeWithContentDescription("View ${dayLabel(yesterday)}")
        val bounds = day.fetchSemanticsNode().boundsInRoot
        assertTrue("A chart day needs a 48 dp target", bounds.width >= 48f && bounds.height >= 48f)
        day.performClick()
        val weekday = yesterday.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
        compose.onNodeWithText("View $weekday’s records").performClick()
        compose.onNodeWithText("Day total").assertIsDisplayed()
        compose.onNodeWithText("2 of 3 completed").assertIsDisplayed()
        compose.onNodeWithText("$range · All reminders").assertIsDisplayed()
        compose.onNodeWithText("Back to week").performClick()
        compose.onNodeWithText("View $weekday’s records").assertIsDisplayed()
    }

    @Test fun focusedReadingPersistsThePageAndSizeWithoutLoggingEarly() {
        val today = LocalDate.now()
        val id = compose.runOnIdle {
            val prefs = Preferences(compose.activity)
            val item = FlexiblePlanner(prefs) { today }.create(PlanVersion(today, "Morning pages",
                kind = ItemKind.RITUAL, content = listOf("Take a breath.", "Begin again.")))
            FlexiblePlanner.identity(item, today)
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Morning pages").performClick()
        compose.onNodeWithText("Open reading").performScrollTo().performClick()
        compose.onNodeWithText("Reading settings").performScrollTo().performClick()
        compose.onNodeWithText("One passage at a time").performClick().assertIsOn()
        compose.onNodeWithContentDescription("Larger reading text").performClick()
        compose.onNodeWithText("Back to reading").performClick()
        compose.onNodeWithText("Take a breath.").assertIsDisplayed()
        compose.onNodeWithText("Begin again.").assertDoesNotExist()
        compose.onNodeWithText("Next passage").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Begin again.").assertIsDisplayed()
        compose.onNodeWithText("Take a breath.").assertDoesNotExist()
        capture("living-reading")
        compose.runOnIdle {
            val preferences = Preferences(compose.activity)
            assertEquals("24", preferences.get(READER_SIZE))
            assertEquals("true", preferences.get(READER_FOCUS))
            assertEquals(0, FlexiblePlanner(preferences) { today }.ritual(id).rounds)
        }
        compose.onNodeWithText("Previous passage").performClick()
        compose.onNodeWithText("Next passage").performClick()
        compose.onNodeWithText("I read this round").performClick()
        compose.onNodeWithText("Reading complete").assertIsDisplayed()
        capture("living-reading-complete")
        assertEquals(Outcome.UNLOGGED, savedOutcome(id))
    }

    @Test fun tallerAndWiderScreensKeepTheDayControlsReachable() {
        addFixture(Appearance.DARK)
        for ((name, size) in listOf("tablet" to "w800dp-h1100dp", "landscape" to "w844dp-h390dp")) {
            RuntimeEnvironment.setQualifiers("en-rUS-$size-night-mdpi")
            compose.activityRule.scenario.recreate()
            compose.onNodeWithContentDescription("Add reminder").assertIsDisplayed()
            compose.onNodeWithContentDescription("Show week").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Morning walk").assertIsDisplayed()
            capture("living-$name")
            if (name == "tablet") {
                val add = compose.onNodeWithContentDescription("Add reminder").fetchSemanticsNode().boundsInRoot
                val history = dockTab("History").fetchSemanticsNode().boundsInRoot
                assertTrue("Tablet navigation lives in one rail", add.right < 120f && history.right < 120f && history.top > add.bottom)
                tab("Reminders")
                compose.onNodeWithText("Search reminders").assertIsDisplayed()
                tab("Today")
            }
            compose.onNodeWithContentDescription("Mark Call the studio done").performScrollTo().assertIsDisplayed()
                .performClick()
            compose.onNodeWithContentDescription("Undo completion of Call the studio").assertExists()
            compose.onNodeWithText("Undo").performClick()
            compose.onNodeWithContentDescription("Mark Call the studio done").performScrollTo().assertIsDisplayed()
        }
    }

    private fun addFixture(appearance: Appearance, includePast: Boolean = false): String {
        val studioOccurrence = compose.runOnIdle {
            val prefs = Preferences(compose.activity)
            val today = LocalDate.now()
            val start = if (includePast) today.minusDays(6) else today
            val planner = FlexiblePlanner(prefs) { start }
            val daily = RepeatRule(RepeatKind.DAILY)
            val once = RepeatRule(RepeatKind.ONCE, oneDate = today)

            fun add(title: String, hour: Int, minute: Int, rule: RepeatRule): String {
                val time = LocalTime.of(hour, minute)
                val firstDate = if (rule == daily) start else today
                val item = planner.create(PlanVersion(firstDate, title, time = time, rule = rule))
                return FlexiblePlanner.identity(item, today)
            }

            val walk = add("Morning walk", 7, 0, daily)
            val plants = add("Water the plants", 8, 30, daily)
            val studio = add("Call the studio", 10, 0, once)
            add("Send the revised proposal", 13, 30, once)
            add("Pick up groceries", 18, 0, once)
            val read = add("Read before bed", 21, 30, daily)
            if (includePast) {
                val recurring = listOf(walk, plants, read).map { FlexiblePlanner.parts(it).first }
                listOf(2, 3, 2, 1, 3, 2).forEachIndexed { offset, count ->
                    val day = start.plusDays(offset.toLong())
                    recurring.take(count).forEach { item ->
                        planner.report(FlexiblePlanner.identity(item, day), Entry(Outcome.DONE, LocalTime.of(7, 0)))
                    }
                }
            }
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
        withFrame { bitmap ->
            val file = File("build/reports/quiet-native/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun <T> withFrame(read: (Bitmap) -> T): T = compose.runOnIdle {
        val view = WindowInspector.getGlobalWindowViews().last { it.isShown }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            read(bitmap)
        } finally {
            bitmap.recycle()
        }
    }
}
