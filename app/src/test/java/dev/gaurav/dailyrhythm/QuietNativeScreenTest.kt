package dev.gaurav.dailyrhythm

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.ProviderInfo
import android.media.AudioManager
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowMediaPlayer
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Robolectric native-graphics captures, NOT emulator/device screenshots or alarm-delivery proof. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class QuietNativeScreenTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private fun shot(name:String) {
        if (!name.contains("in-flight")) compose.checkLayout(name)
        compose.waitForIdle()
        compose.runOnIdle {
            val root=android.view.inspector.WindowInspector.getGlobalWindowViews().last {it.isShown}
            val bitmap=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val output=File("build/reports/quiet-native/$name.png");output.parentFile?.mkdirs()
            output.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    @Test fun appearanceOverridesTheDeviceAndSurvivesActivityRecreation() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-night-mdpi")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").performClick()
        fun select(label: String) {
            compose.onNodeWithText(label).performScrollTo().performClick().assertIsSelected()
        }
        select("Light")
        compose.activityRule.scenario.recreate()
        compose.runOnIdle {
            assertEquals(Appearance.LIGHT, Appearance.read(Preferences(compose.activity)))
            assertTrue(androidx.core.view.WindowCompat.getInsetsController(
                compose.activity.window, compose.activity.window.decorView).isAppearanceLightStatusBars)
        }
        select("Dark")
        select("Pure black")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Pure black").assertIsSelected()
        compose.runOnIdle { assertEquals(Appearance.PURE_BLACK, Appearance.read(Preferences(compose.activity))) }
        select("Follow system")
        compose.runOnIdle { assertEquals(Appearance.SYSTEM, Appearance.read(Preferences(compose.activity))) }
    }

    @Test fun legacyPureBlackFollowsTheDeviceUntilAnotherAppearanceIsSelected() {
        val preferences = Preferences(compose.activity)
        compose.runOnIdle {
            preferences.putAll(mapOf(Appearance.KEY to "SYSTEM", Appearance.AMOLED_KEY to "true"))
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").performClick()
        val system = compose.onNodeWithText("Follow system")
        system.assertIsSelected().performClick()
        compose.runOnIdle { assertEquals("true", preferences.get(Appearance.AMOLED_KEY)) }
        compose.onNodeWithText("Dark").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals("false", preferences.get(Appearance.AMOLED_KEY)) }
    }

    private fun add() {
        tab("Reminders")
        compose.onNodeWithContentDescription("Add reminder").performClick()
    }
    private fun tab(label: String) = compose.onNode(hasText(label) and hasClickAction()).performClick()
    private fun assertEditorWithoutTimePresets() {
        compose.onNodeWithText("Date and time").assertExists()
        compose.onNodeWithText("In 30 min").assertDoesNotExist()
        for (preset in listOf("Morning", "Afternoon", "Evening")) {
            compose.onNodeWithText("$preset ·", substring = true).assertDoesNotExist()
        }
    }

    private fun pickSuggestedTime() {
        compose.onNodeWithText("Date and time").performClick()
        compose.onNode(hasText("Set time") and hasClickAction()).performClick()
    }

    @Test fun reviewSearchMatchesCategoriesAndChecklistStepsAndOpensTheRightEditor() {
        compose.runOnIdle {
            val day = LocalDate.now()
            val bridge = LiveReminders(compose.activity)
            bridge.createPlanned(PlanVersion(day, "Pack bag", category = ReminderCategory.WORK,
                checklist = listOf("Laptop charger")), GentleConfig(false))
            bridge.createPlanned(PlanVersion(day, "Water the plants", category = ReminderCategory.PERSONAL), GentleConfig(false))
        }
        compose.onNodeWithText("Pack bag").assertIsDisplayed()
        compose.onNodeWithText("Anytime").assertIsDisplayed()
        compose.onNodeWithText("Needs attention").assertDoesNotExist()
        shot("070-today-week-strip")
        tab("Reminders")
        compose.onNodeWithText("Search reminders").performTextInput("work charger")
        compose.onNodeWithText("Water the plants").assertDoesNotExist()
        compose.onNodeWithText("Pack bag").assertIsDisplayed()
        shot("070-reminder-search")
        compose.onNodeWithText("Pack bag").performClick()
        compose.onNodeWithText("Edit reminder").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Pack bag").assertIsDisplayed()
    }

    @Test fun cleanInstallCreatesThenEditsInOneSaveEach() {
        compose.onNodeWithText("Nothing scheduled").assertIsDisplayed()
        shot("032-today-empty-light")
        add()
        compose.onNodeWithText("New reminder").assertIsDisplayed()
        assertEditorWithoutTimePresets()
        compose.onNodeWithText("Notes").assertDoesNotExist()
        compose.onNodeWithText("Title").performTextInput("Water the plants")
        compose.onNodeWithText("Date and time").performClick()
        shot("032-time-picker-light")
        compose.onNode(hasText("Set time") and hasClickAction()).performClick()
        shot("032-editor-light")
        compose.onNodeWithText("Create reminder").performClick()
        compose.runOnIdle {
            val kv = Preferences(compose.activity)
            assertTrue(RhythmStore(kv).remindersEnabled)
            assertEquals("Water the plants", FlexiblePlanner(kv) { LocalDate.now() }.state.items.values.single().versions.single().title)
        }
        tab("Reminders")
        compose.onNodeWithText("Water the plants").performClick()
        compose.onNodeWithText("Edit reminder").assertIsDisplayed()
        assertEditorWithoutTimePresets()
        compose.onNodeWithText("Title").performTextReplacement("Water the plants tonight")
        compose.onNodeWithText("Save changes").performClick()
        compose.runOnIdle {
            val state = FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }.state
            assertEquals(1, state.items.size)
            assertEquals("Water the plants tonight", state.items.values.single().versions.last().title)
        }
    }

    @Test fun saveConfirmationBelongsToTheReturningTab() {
        add()
        compose.onNodeWithText("Title").performTextInput("Review notes")
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Create reminder").performClick()
        compose.onNodeWithText("Reminder added").assertIsDisplayed()
        compose.onNodeWithContentDescription("Dismiss").assertIsDisplayed()
        shot("reminder-added-confirmation")

        tab("History")
        compose.onNodeWithText("Reminder added").assertDoesNotExist()
        tab("Reminders")
        compose.onNodeWithText("Reminder added").assertDoesNotExist()
        compose.onNodeWithText("Review notes").performClick()
        compose.onNodeWithText("Title").performTextReplacement("Review tomorrow’s notes")
        compose.onNodeWithText("Save changes").performClick()
        compose.onNodeWithText("Reminder updated").assertIsDisplayed()
        compose.onNodeWithContentDescription("Dismiss").performClick()
        compose.onNodeWithText("Reminder updated").assertDoesNotExist()

        tab("History")
        compose.onNodeWithText("Reminder updated").assertDoesNotExist()
        tab("Today")
        compose.onNodeWithText("Reminder added").assertDoesNotExist()
        tab("Reminders")
        compose.onNodeWithText("Reminder updated").assertDoesNotExist()
        compose.onNodeWithText("Review tomorrow’s notes").assertIsDisplayed()
    }

    @Test fun saveConfirmationActionsOpenTheSavedReminder() {
        add()
        compose.onNodeWithText("Title").performTextInput("Review notes")
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Create reminder").performClick()

        compose.onNodeWithText("View").performClick()
        compose.onNodeWithText("Edit reminder").performClick()
        compose.onNodeWithText("Review notes").assertIsDisplayed()
        compose.onNodeWithText("Title").performTextReplacement("Review tomorrow’s notes")
        compose.onNodeWithText("Save changes").performClick()

        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("Edit reminder").assertIsDisplayed()
        compose.onNodeWithText("Review tomorrow’s notes").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Reminder updated").assertDoesNotExist()
    }

    @Test fun directTimePickerCreatesAnOccurrenceAndProgressRespondsToDoneAndUndo() {
        val before = java.time.ZonedDateTime.now().plusMinutes(4).withSecond(0).withNano(0)
        add()
        compose.onNodeWithText("Title").performTextInput("Call the studio")
        pickSuggestedTime()
        compose.onNodeWithText("Create reminder").performClick()
        val scheduledDay = compose.runOnIdle {
            val plan = FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }
            val saved = plan.state.items.values.single().versions.single()
            val scheduled = saved.rule.oneDate!!.atTime(saved.time!!).atZone(before.zone)
            assertTrue(scheduled in before..java.time.ZonedDateTime.now().plusMinutes(5))
            scheduled.toLocalDate()
        }
        // The new reminder may roll over to tomorrow if this test runs just before midnight.
        if (scheduledDay == LocalDate.now()) {
            tab("Today")
            compose.onNodeWithText("0 of 1 completed").assertIsDisplayed()
            compose.onNodeWithContentDescription("Mark Call the studio done").performClick()
            compose.onNodeWithText("1 of 1 completed").assertIsDisplayed()
            compose.onNodeWithContentDescription("Undo completion of Call the studio").performClick()
            compose.onNodeWithText("0 of 1 completed").assertIsDisplayed()
        }
    }

    @Test fun elapsedInlineTimeCarriesTomorrowIntoEditorAndSavesThere() {
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        compose.runOnIdle {
            android.provider.Settings.System.putString(compose.activity.contentResolver,
                android.provider.Settings.System.TIME_12_24, "24")
        }
        compose.onNodeWithContentDescription("Add reminder").performClick()
        compose.onNodeWithText("Reminder title").performTextInput("Return the library books")
        compose.onNodeWithText("Choose time", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Hour").performTextReplacement("00")
        compose.onNodeWithText("Minute").performTextReplacement("00")
        compose.onNodeWithText("Set time").performClick()
        compose.onNodeWithText("Tomorrow,", substring = true).assertExists()
        compose.onNodeWithText("More options").performScrollTo().performClick()
        assertEditorWithoutTimePresets()
        compose.onNodeWithText(dayLabel(tomorrow)).assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Tomorrow,", substring = true).assertExists()
        compose.onNodeWithText("More options").performScrollTo().performClick()
        compose.onNodeWithText("Create reminder").performClick()
        compose.onNodeWithContentDescription("Choose date · ${dayLabel(today)}").assertExists()
        compose.onNodeWithText("Return the library books").assertDoesNotExist()
        compose.onNodeWithText("for ${shortDate(tomorrow)}", substring = true).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(4_500)
        compose.onNodeWithText("for ${shortDate(tomorrow)}", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Return the library books").assertDoesNotExist()
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            val version = planner.state.items.values.single().versions.single()
            assertEquals(tomorrow, version.rule.oneDate)
            assertEquals(LocalTime.MIDNIGHT, version.time)
            assertTrue(planner.occurrences(today).none { it.scheduled })
            assertEquals("Return the library books", planner.occurrences(tomorrow).single { it.scheduled }.title)
        }
    }

    @Test fun inlineSaveUsesTheRegularRowAndKeepsItsScheduleVisible() {
        compose.onNodeWithContentDescription("Add reminder").performClick()
        compose.onNodeWithText("Reminder title").performTextInput("Buy stamps")
        compose.onNodeWithText("Anytime").performScrollTo().performClick()
        compose.onNodeWithText("Create reminder").performScrollTo().performClick()
        compose.onNodeWithText("Buy stamps").assertIsDisplayed()
        compose.onNodeWithText("Once").assertIsDisplayed()
        compose.onNodeWithText("Added", substring = true).assertDoesNotExist()
        shot("today-inline-saved")
    }

    @Test fun narrowDarkLargeTextKeepsEditorActionsReachable() {
        RuntimeEnvironment.setQualifiers("w320dp-h780dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        add()
        compose.onNodeWithText("Title").performTextInput("Evening reminder with a deliberately long title")
        val save = compose.onNodeWithText("Create reminder").assertIsDisplayed()
        val root = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val before = save.fetchSemanticsNode().boundsInRoot.bottom
        fun applyInsets(keyboardHeight: Int) = compose.runOnIdle {
            val bars = WindowInsetsCompat.Type.navigationBars()
            val keyboard = WindowInsetsCompat.Type.ime()
            ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
                .setInsets(bars, Insets.of(0, 0, 0, 36)).setVisible(bars, true)
                .setInsets(keyboard, Insets.of(0, 0, 0, keyboardHeight)).setVisible(keyboard, keyboardHeight > 0).build())
        }
        applyInsets(0)
        val after = save.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("Bottom inset must lift the full button: before=$before, after=$after", before - after >= 36f)
        shot("032-editor-dark-320-font200")
        applyInsets(240)
        val afterKeyboard = save.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("Save must move above the keyboard: before=$after, after=$afterKeyboard", after - afterKeyboard >= 204f)
        save.performTouchInput { click(center) }
        compose.onNodeWithText("Choose a time for a reminder, or select Off for Anytime.").assertIsDisplayed()
        applyInsets(0)
        compose.onNodeWithText("Date and time").performScrollTo().performClick()
        compose.onNode(hasText("Set time") and hasClickAction()).assertIsDisplayed()
        if (!android.text.format.DateFormat.is24HourFormat(compose.activity)) {
            compose.onNodeWithText("AM").assertIsDisplayed()
            compose.onNodeWithText("PM").assertIsDisplayed()
        }
        shot("060-time-dark-320-font200")
        compose.onNodeWithText("Minute").performTextReplacement("99")
        compose.onNodeWithText("Set time").assertIsNotEnabled()
        compose.onNodeWithText("Use clock face").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("0–59").assertIsDisplayed()
        compose.onNodeWithText("Minute").performTextReplacement("10")
        compose.onNodeWithText("Set time").assertIsEnabled()
        compose.onNodeWithText("Use clock face").performScrollTo().assertIsEnabled()
    }

    @Test fun timeEntryKeepsValidEditsAcrossModesAndFollowsTheDeviceClockFormat() {
        fun useClockFormat(format: String) = compose.runOnIdle {
            android.provider.Settings.System.putString(compose.activity.contentResolver,
                android.provider.Settings.System.TIME_12_24, format)
        }
        useClockFormat("12")
        add()
        compose.onNodeWithText("Date and time").performClick()
        compose.onNodeWithText("Hour").performTextReplacement("12")
        compose.onNodeWithText("Minute").performTextReplacement("05")
        compose.onNodeWithText("AM").performClick()
        compose.onNodeWithText("Use clock face").performClick()
        compose.onNodeWithText("Type time").performScrollTo().performClick()
        compose.onNodeWithText("AM").assertIsSelected()
        compose.onNodeWithText("Set time").performClick()
        val midnight = LocalTime.of(0, 5).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
        compose.onNodeWithText(midnight).assertIsDisplayed()

        useClockFormat("24")
        compose.onNodeWithText("Date and time").performClick()
        compose.onNodeWithText("AM").assertDoesNotExist()
        compose.onNodeWithText("PM").assertDoesNotExist()
        compose.onNodeWithText("Hour").performTextReplacement("24")
        compose.onNodeWithText("Use clock face").assertIsNotEnabled()
        compose.onNodeWithText("Hour").performTextReplacement("23")
        compose.onNodeWithText("Minute").performTextReplacement("47")
        compose.onNodeWithText("Set time").performClick()
        compose.onNodeWithText("23:47").assertIsDisplayed()
    }

    @Test fun editingDurationWithSyncOffPreservesExistingNotesAndChecklist() {
        val day = LocalDate.now()
        val original = PlanVersion(day, "Pack a bag", time = LocalTime.NOON,
            note = "For the trip", checklist = listOf("Keys", "Charger"))
        val item = compose.runOnIdle {
            FlexiblePlanner(Preferences(compose.activity)) { day }.create(original)
        }
        compose.activityRule.scenario.recreate()
        tab("Reminders")
        compose.onNodeWithText(original.title).performScrollTo().performClick()
        compose.onNodeWithText("Checklist & notes").assertDoesNotExist()
        compose.onNodeWithText("Sync to calendar").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithText("Duration").performScrollTo().performClick()
        compose.onNodeWithText("30").performClick()
        compose.onNodeWithText("Set duration").performClick()
        compose.onNodeWithText("Save changes").performClick()
        compose.runOnIdle {
            val saved = FlexiblePlanner(Preferences(compose.activity)) { day }.state.items.getValue(item)
            assertFalse(saved.calendar.enabled)
            assertEquals(original.copy(durationMinutes = 30), saved.at(day))
        }
    }

    @Test fun checklistDraftValidatesKeepsItsStepsAndCompletesTheOccurrence() {
        val title = "Pack for the train"
        val today = LocalDate.now()
        fun planner() = FlexiblePlanner(Preferences(compose.activity)) { today }
        add()
        compose.onNodeWithText("Title").performTextInput(title)
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Checklist").performScrollTo().performClick()
        compose.onNodeWithText("Step 1").performScrollTo().performTextInput("Charger")
        compose.onNodeWithText("Add step").performScrollTo().performClick()
        compose.onNodeWithText("Step 2").performScrollTo().performTextInput("Charger")
        compose.onNodeWithText("Create reminder").performClick()
        compose.onNodeWithText("Give each step a different name.").assertIsDisplayed()
        compose.runOnIdle { assertTrue(planner().state.items.isEmpty()) }
        compose.onNodeWithText("Step 2").performScrollTo().performTextReplacement("Keys")
        compose.onNodeWithText("More settings").performScrollTo().performClick()
        compose.onNodeWithText("Note").performScrollTo().performTextInput("Platform 4")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Simple").performScrollTo().performClick()
        compose.onNodeWithText("Create reminder").performClick()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("Checklist").performScrollTo().performClick()
        compose.onNodeWithText("Keys").performScrollTo().assertIsDisplayed()
        shot("living-checklist-editor")
        compose.onNodeWithText("Create reminder").performClick()
        val id = compose.runOnIdle {
            val item = planner().state.items.values.single()
            assertEquals(listOf("Charger", "Keys"), item.versions.last().checklist)
            assertEquals("Platform 4", item.versions.last().note)
            FlexiblePlanner.identity(item.id, today)
        }
        tab("Today")
        compose.onNodeWithText(title).performScrollTo().performClick()
        compose.onNodeWithText("Charger").performScrollTo().performClick()
        compose.onNodeWithText("Keys").performScrollTo().assertIsDisplayed()
        shot("living-checklist")
        compose.onNodeWithText("Keys").performClick()
        compose.runOnIdle { assertEquals(Outcome.DONE, planner().entry(id).outcome) }
        compose.onNodeWithText("Back to Today").performScrollTo().performClick()
        compose.onNodeWithText("1 of 1 completed").assertIsDisplayed()
    }

    @Test fun compactReadingEditorSupportsAddingAndRemovingPassages() {
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        add()
        compose.onNodeWithText("Reading").performScrollTo().performClick()
        compose.onNodeWithText("Add passage").performScrollTo().performClick()
        compose.onNodeWithText("Passage 2").performScrollTo().performTextReplacement("Keep going")
        shot("reading-editor-compact")
        compose.onNodeWithContentDescription("Remove passage 2").performScrollTo().performClick()
        compose.onNodeWithText("Remove").assertIsDisplayed().performClick()
        compose.onNodeWithText("Passage 2").assertDoesNotExist()
        compose.onNodeWithText("Passage 1").performScrollTo().assertIsDisplayed()
    }

    @Test fun readingPassagesSurviveRecreationAndCanBeLoggedFromTheReader() {
        val title = "A note to myself"
        val first = "Start small.\nChoose one thing that matters."
        val second = "I have time to do it well."
        fun planner() = FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }
        add()
        compose.onNodeWithText("Title").performTextInput(title)
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Reading").performScrollTo().performClick()
        compose.onNodeWithContentDescription("More rounds").performScrollTo().performClick()
        compose.onNodeWithText("Passage 1").performScrollTo().performTextReplacement(first)
        compose.onNodeWithText("Add passage").performScrollTo().performClick()
        compose.onNodeWithText("Passage 2").performScrollTo().performTextReplacement(second)
        compose.onNodeWithContentDescription("Remove passage 2").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Add passage").performScrollTo()
        shot("reading-editor")
        compose.onNodeWithText("Create reminder").performClick()
        val id = compose.runOnIdle {
            val item = planner().state.items.values.single()
            assertEquals(listOf(first, second), item.versions.last().content)
            assertEquals(2, item.versions.last().target)
            FlexiblePlanner.identity(item.id, LocalDate.now())
        }
        tab("Today")
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithText("Open reading").performScrollTo().performClick()
        compose.onNodeWithText(first).assertIsDisplayed()
        compose.onNodeWithText(second).assertIsDisplayed()
        shot("reading-round")
        compose.onNodeWithText("I read this round").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithText("Continue reading").performScrollTo().performClick()
        compose.onNodeWithText("Round 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("I read this round").performClick()
        compose.onNodeWithText("Reading complete").assertIsDisplayed()
        shot("reading-complete")
        compose.runOnIdle { assertEquals(Entry(), planner().entry(id)) }
        compose.onNodeWithText("Mark done").performClick()
        compose.onNodeWithText("Marked done").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(Outcome.DONE, planner().entry(id).outcome)
            assertNotNull(planner().entry(id).loggedAt)
        }
        compose.onNodeWithText("Undo").performClick()
        compose.runOnIdle {
            assertEquals(Entry(), planner().entry(id))
            assertEquals(2, planner().ritual(id).rounds)
        }
    }

    @Test fun narrowRitualKeepsRoundAndUndoAboveTheSystemGestureArea() {
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        val day = LocalDate.now()
        compose.runOnIdle {
            FlexiblePlanner(Preferences(compose.activity)) { day }.create(PlanVersion(
                from = day,
                title = "Morning reading",
                kind = ItemKind.RITUAL,
                content = List(12) { "Taking time to think before I start helps me focus on the day ahead." },
                target = 2
            ))
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Morning reading").performScrollTo().performClick()
        compose.onNodeWithText("Open reading").performClick()

        val rootNode = compose.onRoot().fetchSemanticsNode()
        val root = (rootNode.root as ViewRootForTest).view
        val record = compose.onNodeWithText("I read this round").assertIsDisplayed()
        val before = record.fetchSemanticsNode().boundsInRoot.bottom
        val gestureHeight = 40
        compose.runOnIdle {
            val navigation = WindowInsetsCompat.Type.navigationBars()
            val gestures = WindowInsetsCompat.Type.mandatorySystemGestures()
            ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
                .setInsets(navigation, Insets.NONE).setVisible(navigation, false)
                .setInsets(gestures, Insets.of(0, 0, 0, gestureHeight)).build())
        }
        val after = record.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("Gesture insets must lift the round button: before=$before, after=$after", before - after >= gestureHeight)
        assertTrue(after <= rootNode.boundsInRoot.bottom - gestureHeight)
        shot("052-ritual-dark-320-font200")

        record.performTouchInput { click(center) }
        // At large font sizes, the Undo button can push progress below the visible reading area.
        compose.onNodeWithText("Round 2 of 2").performScrollTo().assertIsDisplayed()
        val undo = compose.onNodeWithText("Undo one round").assertIsDisplayed()
        assertTrue(undo.fetchSemanticsNode().boundsInRoot.bottom <= rootNode.boundsInRoot.bottom - gestureHeight)
        undo.performTouchInput { click(center) }
        compose.onNodeWithText("Round 1 of 2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Morning reading").assertIsDisplayed()
    }

    @Test fun samplePrefillsEditorWithoutChangingThePlan() {
        tab("Reminders")
        compose.onNodeWithText("Sample routines").performClick()
        compose.onNodeWithText("Morning reset").performClick()
        compose.onNodeWithText("New reminder").assertIsDisplayed()
        compose.onNodeWithText("Morning reset").assertIsDisplayed()
        assertEditorWithoutTimePresets()
        compose.onNodeWithText("Every day").assertIsDisplayed()
        compose.onNodeWithText("Off").assertIsDisplayed()
        compose.runOnIdle { assertTrue(FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }.state.items.isEmpty()) }
        compose.onNodeWithText("Create reminder").performClick()
        compose.runOnIdle {
            val today = LocalDate.now()
            val plan = FlexiblePlanner(Preferences(compose.activity)) { today }
            val reminder = plan.state.items.values.single()
            assertEquals(ReminderSample.MORNING.steps, reminder.at(today)?.content)
            assertFalse(LiveReminders(compose.activity).config(reminder.id).enabled)
        }
    }

    @Test fun monthlyControlsAreDisclosedAndSaveStaysReachable() {
        add()
        compose.onNodeWithText("Title").performTextInput("Monthly reset")
        pickSuggestedTime()
        compose.onNodeWithText("Repeat").performClick()
        shot("050-repeat-sheet")
        compose.onNodeWithText("Monthly").performClick()
        compose.onNodeWithText("31").performScrollTo().performClick()
        compose.onNodeWithText("Use last day").performScrollTo().performClick()
        compose.onNodeWithText("Create reminder").assertIsDisplayed()
        compose.onNodeWithText("Checklist & notes").assertDoesNotExist()
        compose.onNodeWithText("Notes").assertDoesNotExist()
    }

    @Test fun savedAlarmShowsOnlyItsCurrentPermissionBlocker() {
        org.robolectric.Shadows.shadowOf(compose.activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        compose.activityRule.scenario.recreate()
        add()
        compose.onNodeWithText("Title").performTextInput("Morning alarm")
        pickSuggestedTime()
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Full-screen alarm").performClick()
        compose.onNodeWithText("Display over other apps").assertDoesNotExist()
        compose.onNodeWithText("Create reminder").performClick()
        compose.onNodeWithText("Allow exact alarms").assertIsDisplayed()
        compose.onNodeWithText("Allow notifications").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }.state.items.size) }
        shot("032-exact-access")
    }

    @Test fun todayHasOneRowPerReminderAndHistoryOmitsUnrecordedRows() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-night-mdpi")
        compose.runOnIdle {
            val today = LocalDate.now()
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            for ((title, time) in listOf("Wake up" to LocalTime.of(6,30), "Water the plants" to LocalTime.of(8,15),
                "Stretch" to LocalTime.of(18,0), "Bedtime" to LocalTime.of(22,30))) {
                val id = planner.create(PlanVersion(today, title, time = time))
                if (title == "Wake up") planner.report(FlexiblePlanner.identity(id, today), Entry(Outcome.DONE, time))
            }
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Mark Water the plants done").assertIsDisplayed()
        compose.onNodeWithText("Not reported").assertDoesNotExist()
        shot("060-today-dark")
        compose.onAllNodesWithText("Wake up").assertCountEquals(1)
        tab("History")
        compose.onNodeWithText("Wake up").assertIsDisplayed()
        compose.onNodeWithText("Water the plants").assertDoesNotExist()
        shot("032-outcomes-dark")
    }
    @Test fun rangeSurvivesSearchDetailJournalAndWeek() {
        RuntimeEnvironment.setQualifiers("w360dp-h800dp-night-mdpi")
        val today = LocalDate.now()
        val start = today.minusDays(2)
        val dates = DateWindow(start, today)
        compose.runOnIdle {
            val prefs = Preferences(compose.activity)
            val planner = FlexiblePlanner(prefs) { start.minusDays(10) }
            fun record(day: LocalDate, title: String, done: Boolean) {
                val item = planner.create(PlanVersion(day, title, rule = RepeatRule(RepeatKind.ONCE, oneDate = day)))
                val id = FlexiblePlanner.identity(item, day)
                if (done) planner.report(id, Entry(Outcome.DONE))
                if (title.endsWith("walk")) FlexiblePlanner(prefs) { day }.saveJournalEntry(id, "Outside", java.time.Instant.now())
            }
            record(start.minusDays(10), "Earlier walk", true)
            record(start, "Morning walk", true)
            record(start, "Read", true)
            repeat(8) { record(today.minusDays(1), "Monday $it", it < 7) }
            record(today, "Evening walk", true)
            repeat(7) { record(today, "Tuesday $it", it < 4) }
        }
        compose.activityRule.scenario.recreate()
        tab("History")
        compose.onNodeWithText("Week").performClick()
        compose.onNodeWithText("14 of 18 completed").assertIsDisplayed()
        shot("week-sparse-dark")
        compose.onNodeWithText("Activity").performClick()
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Search history").performTextReplacement("walk")
        compose.onNodeWithText("Earlier walk").assertExists()
        compose.onNodeWithText("Any date").performClick()
        compose.onNode(hasText("Date range") and hasClickAction()).performClick()
        compose.onNodeWithText("Type dates").performScrollTo().performClick()
        compose.onNodeWithText("Start (YYYY-MM-DD)").performTextReplacement(start.toString())
        compose.onNodeWithText("End (YYYY-MM-DD)").performTextReplacement(today.plusDays(1).toString())
        compose.onNodeWithText("Apply range").assertIsNotEnabled()
        compose.onNodeWithText("End (YYYY-MM-DD)").performTextReplacement(today.toString())
        compose.onNodeWithText("Show calendar").performScrollTo().performClick()
        shot("history-range-dark")
        compose.onNodeWithText("Apply range").performClick()
        compose.onNodeWithText("Earlier walk").assertDoesNotExist()
        compose.onNodeWithText("Evening walk").assertIsDisplayed()
        compose.onNodeWithText("Morning walk").assertIsDisplayed().performClick()
        compose.onNodeWithText("Back to history").performScrollTo().performClick()
        compose.onNodeWithText("Search history").assertTextContains("walk")
        compose.onNodeWithText(dates.label()).assertIsDisplayed()
        shot("history-results-dark")
        compose.onNodeWithText("Journal").performClick()
        compose.onNodeWithText("2 entries").assertIsDisplayed()
        compose.onNodeWithText("Earlier walk").assertDoesNotExist()
        compose.onNodeWithText("Week").performClick()
        compose.onNodeWithText("14 of 18 completed").assertIsDisplayed()
        compose.onNodeWithText("View week details").performClick()
        compose.onNodeWithText("14 of 18 completed").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Activity").performClick()
        compose.onNodeWithText(dates.label()).performClick()
        compose.onNode(hasText("Any date") and hasClickAction()).performClick()
        compose.onNodeWithText("Earlier walk").assertExists()
    }

    @Test fun scheduleRangeIncludesBothEndpointsAndCanBeCleared() {
        val today = LocalDate.now()
        val nextMonth = today.plusMonths(1).withDayOfMonth(1)
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            listOf("First" to 0L, "Last" to 4L, "Later" to 5L).forEach { (title, offset) ->
                planner.create(PlanVersion(today, title, rule = RepeatRule(RepeatKind.ONCE, oneDate = nextMonth.plusDays(offset))))
            }
        }
        compose.activityRule.scenario.recreate()
        tab("Reminders")
        compose.onNodeWithText("Any date").performClick()
        compose.onNode(hasText("Date range") and hasClickAction()).performClick()
        compose.onNodeWithContentDescription("Next month").performClick()
        compose.onNodeWithContentDescription(dayLabel(nextMonth)).performClick()
        compose.onNodeWithText("Apply range").assertIsNotEnabled()
        compose.onNodeWithContentDescription(dayLabel(nextMonth.plusDays(4))).performClick()
        compose.onNodeWithText("Apply range").performClick()
        compose.onNodeWithText("First").assertExists()
        compose.onNodeWithText("Last").assertExists()
        compose.onNodeWithText("Later").assertDoesNotExist()
        shot("schedule-range-light")
        compose.onNodeWithText("Clear filter").performScrollTo().performClick()
        compose.onNodeWithText("Later").assertExists()
    }

    @Test fun compactRangeAndEmptyResultsKeepRecoveryActionsReachable() {
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        tab("History")
        compose.onNodeWithContentDescription("Choose date · ", substring = true).performScrollTo().performClick()
        compose.onNode(hasText("Date range") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("Last 30 days").performScrollTo().performClick()
        compose.onNodeWithText("Apply range").assertIsDisplayed()
        shot("history-range-compact")
        compose.onNodeWithText("Apply range").performClick()
        compose.onNodeWithText("Clear dates").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Any date").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Week").performClick()
        compose.onNodeWithText("View week details", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun todayCompletionCanBeUndoneAndHistoryShowsTheLastSevenDays() {
        lateinit var id: String
        compose.runOnIdle {
            val today = LocalDate.now()
            val plan = FlexiblePlanner(Preferences(compose.activity)) { today }
            id = FlexiblePlanner.identity(plan.create(PlanVersion(today, "Take a walk")), today)
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Mark Take a walk done").performClick()
        compose.onNodeWithContentDescription("Undo completion of Take a walk").assertIsDisplayed()
        compose.runOnIdle {
            val entry = FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }.entry(id)
            assertNotNull(entry.loggedAt)
            assertNull(entry.actual)
        }
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithContentDescription("Mark Take a walk done").assertIsDisplayed()
        compose.onNodeWithContentDescription("Mark Take a walk done").performClick()
        tab("History")
        compose.onNodeWithText("Activity").assertIsSelected()
        compose.onNodeWithText("Take a walk").assertIsDisplayed()
        compose.onNodeWithText("1 of 1 completed").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(4_500)
        shot("history-activity-light")

        val selection = compose.onNodeWithTag("history-tab-selection")
        val weekTab = compose.onNodeWithText("Week")
        val activityPosition = selection.fetchSemanticsNode().boundsInRoot.left
        val weekPosition = weekTab.fetchSemanticsNode().boundsInRoot.left
        val isSelected = SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Selected, true)
        compose.mainClock.autoAdvance = false
        try {
            weekTab.performSemanticsAction(SemanticsActions.OnClick)
            val selectionDeadline = compose.mainClock.currentTime + 96
            while (!isSelected.matches(weekTab.fetchSemanticsNode()) && compose.mainClock.currentTime < selectionDeadline) {
                compose.mainClock.advanceTimeByFrame()
            }
            weekTab.assertIsSelected()
            compose.mainClock.advanceTimeBy(112)
            val duringSlide = selection.fetchSemanticsNode().boundsInRoot.left
            assertTrue("Expected the indicator between Activity ($activityPosition) and Week ($weekPosition), " +
                "but found it at $duringSlide", duringSlide > activityPosition && duringSlide < weekPosition)
            shot("history-tab-in-flight-light")
            compose.mainClock.advanceTimeBy(380)
            assertEquals(weekPosition, selection.fetchSemanticsNode().boundsInRoot.left, 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText("1 of 1 completed").assertIsDisplayed()
        shot("history-week-light")
        compose.onNodeWithText("View week details").performClick()
        compose.onNodeWithText("1 of 1 completed").assertIsDisplayed()
        shot("060-seven-day-history")
        val weekday = LocalDate.now().dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
        val viewRecords = compose.onNodeWithText("View $weekday’s records")
        viewRecords.performClick()
        compose.onNodeWithText("Day total").assertIsDisplayed()
        compose.onNodeWithText("Take a walk").assertIsDisplayed()
        compose.onNodeWithText("Back to week").performClick()
        viewRecords.assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Export").performClick()
        compose.onNodeWithText("Export history").assertIsDisplayed()
        compose.onNodeWithText("Choose location").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Week").assertIsSelected()

        compose.onNodeWithText("Activity").performClick().assertIsSelected()
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Search history").performTextReplacement("walk")
        compose.onNodeWithText("Take a walk").performClick()
        compose.onNodeWithText("Back to history").performClick()
        compose.onNodeWithText("Journal").performClick().assertIsSelected()
        compose.onNodeWithText("Search journal").assertIsDisplayed()
        compose.onNodeWithText("Activity").performClick().assertIsSelected()
        compose.onNodeWithText("Search history").assertTextContains("walk")
        compose.onNodeWithText("Take a walk").assertIsDisplayed()
    }
    @Test fun reminderSheetExpandsAndEditingCanDeleteWithoutLosingHistory() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-night-mdpi")
        lateinit var itemId: String
        compose.runOnIdle {
            val today = LocalDate.now()
            itemId = FlexiblePlanner(Preferences(compose.activity)) { today }
                .create(PlanVersion(today, "Wake up", time = LocalTime.of(6, 0),
                    note = "Bring your keys, check the forecast, and put a bottle of water by the door. ".repeat(10).trim()))
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Wake up").performClick()
        shot("040-reminder-sheet")
        compose.onNodeWithContentDescription("Expand reminder details").performClick()
        compose.onNodeWithContentDescription("Collapse reminder details").assertIsDisplayed()
        compose.onNodeWithText("Move or skip").performScrollTo().performClick()
        compose.onNodeWithText("Move this occurrence").performScrollTo().assertIsDisplayed()
        shot("040-reminder-sheet-expanded")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Mark done").performScrollTo().performClick()
        compose.onNodeWithText("Marked done").assertIsDisplayed()
        compose.onNodeWithText("Wake up").performClick()
        compose.onNodeWithContentDescription("Expand reminder details").performClick()
        compose.onNodeWithText("Undo completion").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Edit reminder").performScrollTo().performClick()
        compose.onNodeWithText("Save changes").assertIsDisplayed()
        compose.onNodeWithText("Manage reminder").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Delete reminder").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Save changes").assertIsDisplayed()
        compose.onNodeWithText("Manage reminder").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Delete reminder").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Wake up").assertDoesNotExist()
        compose.onNodeWithText("Reminder deleted").assertIsDisplayed()
        compose.onNodeWithContentDescription("Dismiss").assertIsDisplayed()
        compose.runOnIdle {
            val today = LocalDate.now()
            val state = FlexiblePlanner(Preferences(compose.activity)) { today }.state
            assertEquals(today, state.deleted[itemId])
            assertTrue(state.reports.getValue(FlexiblePlanner.identity(itemId, today)).entry.outcome in setOf(Outcome.DONE, Outcome.LATE))
        }
        tab("History")
        compose.onNodeWithText("Reminder deleted").assertDoesNotExist()
        compose.onNodeWithText("Wake up").assertIsDisplayed()
    }

    @Test fun movedOccurrenceOffersUndoWithoutScrollingTheActionsAtLargeFont() {
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val version = PlanVersion(today, "Water herbs", time = LocalTime.of(8, 15),
            rule = RepeatRule(RepeatKind.ONCE, oneDate = today))
        lateinit var occurrence: String
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            occurrence = FlexiblePlanner.identity(planner.create(version), today)
        }
        compose.activityRule.scenario.recreate()
        fun click(label: String) = compose.onNode(hasText(label) and hasClickAction()).run {
            if (!isDisplayed()) performScrollTo()
            performClick()
        }
        fun chooseTomorrow() {
            if (today.month != tomorrow.month) compose.onNodeWithContentDescription("Next month").performClick()
            compose.onNodeWithContentDescription(dayLabel(tomorrow)).performScrollTo().performClick()
            click("Choose date")
        }

        click(version.title)
        click("Move or skip")
        click("Move this occurrence")
        click("Date")
        chooseTomorrow()
        click("Move")
        compose.onNodeWithText("Occurrence moved").assertIsDisplayed()
        compose.onNodeWithContentDescription("Choose date · ${dayLabel(today)}").assertIsDisplayed().performClick()
        chooseTomorrow()
        click(version.title)
        click("Move or skip")
        compose.onNodeWithText("Undo move").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Choose date · ${dayLabel(tomorrow)}").assertExists()
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            assertTrue(planner.occurrences(today).any { it.id == occurrence && it.scheduled && it.time == version.time })
            assertFalse(planner.occurrences(tomorrow).any { it.id == occurrence && it.scheduled })
            assertEquals(version, planner.state.items.getValue(FlexiblePlanner.parts(occurrence).first).at(today))
        }
    }

    @Test fun lateCompletionOpensWithDoneSelectedAndAcceptsAnEarlierTime() {
        val day = LocalDate.now()
        val logged = day.atTime(9, 30).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val id = compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { day }
            val item = planner.create(PlanVersion(day, "Morning walk", time = LocalTime.of(9, 0)))
            FlexiblePlanner.identity(item, day).also { planner.report(it, Entry(Outcome.DONE, loggedAt = logged)) }
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Morning walk").performClick()
        compose.onNodeWithText("Log outcome").performScrollTo().performClick()
        compose.onNodeWithText("Done").assertIsSelected()
        compose.onNode(hasText("Done late") and isSelectable()).assertDoesNotExist()
        compose.onNodeWithText("Skipped").assertIsNotSelected()
        shot("completion-outcome")
        compose.onNodeWithText("Completed at").performClick()
        compose.onNodeWithText("Type time").performClick()
        compose.onNodeWithText("Hour").performTextReplacement("9")
        compose.onNodeWithText("Minute").performTextReplacement("00")
        if (compose.onAllNodesWithText("AM").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("AM").performClick()
        compose.onNodeWithText("Set time").performClick()
        compose.onNodeWithText("Save outcome").performClick()
        compose.runOnIdle {
            val saved = FlexiblePlanner(Preferences(compose.activity)) { day }.entry(id)
            assertEquals(Entry(Outcome.DONE, LocalTime.of(9, 0), logged), saved)
        }
    }

    @Test fun notificationExplainsExactTiming() {
        add()
        pickSuggestedTime()
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNode(hasText("Notification") and isSelectable()).performClick()
        compose.onNodeWithText("More settings").performScrollTo().performClick()
        compose.onNodeWithText("Android may delay this notification", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Exact timing").assertIsOff().performClick()
        compose.onNodeWithText("Exact timing").assertIsOn()
        compose.onNodeWithText("Android may delay this notification", substring = true).assertDoesNotExist()
        shot("notification-exact-timing")
    }

    @Test fun alarmSoundHasBuiltInsAndKeepsDoneReachable() {
        RuntimeEnvironment.setQualifiers("w360dp-h800dp-night-mdpi")
        compose.activityRule.scenario.recreate()
        add()
        compose.onNodeWithText("Title").performTextInput("Morning sound")
        pickSuggestedTime()
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Ringing notification").performClick()
        compose.onNodeWithText("Display over other apps").assertDoesNotExist()
        compose.onNodeWithText("Sound & vibration").performScrollTo().performClick()
        compose.onNodeWithText("Suggested for this reminder").assertIsDisplayed()
        compose.onNode(hasText("Skylight") and isSelected()).assertIsDisplayed()
        compose.onNodeWithContentDescription("Preview Daybreak").assertIsDisplayed()
        shot("sound-selection")
        compose.onNodeWithText("Wind chimes").performScrollTo().performClick()
        compose.onNode(hasText("Wind chimes") and isSelected()).assertIsDisplayed()
        val done = compose.onNodeWithText("Done").assertIsDisplayed()
        val root = (done.fetchSemanticsNode().root as ViewRootForTest).view
        val before = done.fetchSemanticsNode().boundsInRoot.bottom
        val gestureHeight = 40
        compose.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.NONE)
                .setInsets(WindowInsetsCompat.Type.mandatorySystemGestures(), Insets.of(0, 0, 0, gestureHeight))
                .build())
        }
        compose.onNodeWithText("Moonlight").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Preview Moonlight").performScrollTo().assertIsDisplayed()
        val after = done.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("Done must clear gesture navigation: before=$before, after=$after", before - after >= gestureHeight)
        assertTrue(after <= root.height - gestureHeight)
        shot("051-alarm-sounds")
        compose.onNodeWithText("My audio").performScrollTo().performClick()
        compose.onNodeWithText("Phone tones").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Import audio file").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Built-in").performScrollTo().performClick()
        compose.onNode(hasText("Moonlight") and isSelected()).assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Create reminder").performClick()
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }
            assertEquals("builtin:moonlight", LiveReminders(compose.activity).config(planner.state.items.keys.single()).sound)
        }
    }

    @Test fun notificationSoundSurvivesEditorRecreationAndReopen() {
        add()
        compose.onNodeWithText("Title").performTextInput("Drink water")
        pickSuggestedTime()
        compose.onNodeWithText("Notification sound").performScrollTo().performClick()
        compose.onNodeWithText("Suggested for this reminder").assertIsDisplayed()
        compose.onNode(hasText("Phone default") and isSelected()).assertIsDisplayed()
        compose.onNodeWithText("Dewdrop").performClick().assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Dewdrop").assertIsSelected()
        shot("sound-water")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Dewdrop").assertExists()
        compose.onNodeWithText("Create reminder").performClick()
        compose.runOnIdle {
            val id = Preferences(compose.activity).planSnapshot()!!.items.keys.single()
            val stored = LiveReminders(compose.activity).config(id)
            assertEquals("dew", stored.notificationTone)
            assertEquals("default", stored.sound)
            AndroidLivePlatform(compose.activity).ensure(id)
        }
        tab("Reminders")
        compose.onNodeWithText("Drink water").performClick()
        compose.onNodeWithText("Notification sound").performScrollTo().performClick()
        compose.onNodeWithText("Current · Dewdrop").assertIsDisplayed()
        compose.onNodeWithText("Android settings").assertIsDisplayed()
        compose.onNodeWithText("Hush").performScrollTo().performClick()
        compose.onNodeWithText("Save to phone").assertIsDisplayed()
        shot("sound-existing-channel")
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Dewdrop").performScrollTo().assertIsDisplayed()
    }

    @Test fun previewCanBeStoppedAfterScrollingAndBackDiscardsTheSelection() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-night-mdpi")
        compose.activityRule.scenario.recreate()
        val audio = compose.activity.getSystemService(AudioManager::class.java)
        Shadows.shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(13_000, 20) }
        try {
            add()
            compose.onNodeWithText("Title").performTextInput("Morning yoga")
            pickSuggestedTime()
            compose.onNodeWithText("Alert").performScrollTo().performClick()
            compose.onNodeWithText("Ringing notification").performClick()
            compose.onNodeWithText("Sound & vibration").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Preview Banyan").assertIsDisplayed().performClick()
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(3_100, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(160)
            compose.onNodeWithContentDescription("Stop preview of Banyan").assertIsDisplayed()
            compose.onNodeWithText("0:03").assertIsDisplayed()
            compose.onNode(hasText("Skylight") and isSelected()).assertIsDisplayed()
            shot("sound-playing-dark")
            compose.onNodeWithText("Moonlight").performScrollTo()
            compose.onNodeWithText("Stop preview").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Preview Banyan").assertExists()
            compose.onNodeWithText("Moonlight").performClick().assertIsSelected()
            compose.runOnIdle {
                val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
                dialog.onBackPressedDispatcher.onBackPressed()
            }
            compose.onNodeWithText("Skylight").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Moonlight").assertDoesNotExist()
        } finally {
            ShadowMediaPlayer.resetStaticState()
        }
    }

    @Test fun defaultsCanBeSetWithoutCreatingAReminder() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Alerts & sounds").performClick()
        compose.onNodeWithText("Alarm music").performScrollTo().performClick()
        compose.onNodeWithText("Snow globe").performScrollTo().performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Notification sound").performScrollTo().performClick()
        compose.onNodeWithText("Hush").performScrollTo().performClick()
        compose.onNodeWithText("Done").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Snow globe").assertExists()
        compose.onNodeWithText("Hush").assertExists()
        compose.runOnIdle {
            val storage = Preferences(compose.activity)
            assertTrue(storage.planSnapshot()!!.items.isEmpty())
            val config = SoundDefaults.forNew(storage, true)
            assertEquals("hush", config.notificationTone)
            assertEquals("builtin:snow_globe", config.sound)
        }
    }

    @Test fun editorDurationAndDateUseThemedControls() {
        add()
        compose.onNodeWithText("Title").performTextInput("Read")
        pickSuggestedTime()
        compose.onNodeWithText("Duration").performScrollTo().performClick()
        compose.onNodeWithText("30").performClick()
        compose.onNodeWithText("Set duration").performClick()
        compose.onNodeWithText("30 min").assertIsDisplayed()
        compose.onNodeWithText("Date and time").performScrollTo().performClick()
        compose.onNodeWithText("Change date").performScrollTo().performClick()
        compose.onNodeWithText("Choose date").assertIsDisplayed()
        shot("051-calendar-picker")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        shot("050-editor")
        compose.onNodeWithText("Create reminder").performClick()
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { LocalDate.now() }
            assertEquals(30, planner.state.items.values.single().versions.last().durationMinutes)
        }
    }
    @Test fun todayUsesTimeOrderAndLibraryKeepsItsOwnOrderAcrossReopen() {
        compose.runOnIdle {
            val day = LocalDate.now()
            val storage = Preferences(compose.activity)
            val planner = FlexiblePlanner(storage) { day }
            val first = planner.create(PlanVersion(day, "Alpha", time = LocalTime.of(8, 0)))
            val second = planner.create(PlanVersion(day, "Bravo", time = LocalTime.of(9, 0)))
            ReminderOrder(storage).save("today/$day", listOf(second, first).map { FlexiblePlanner.identity(it, day) })
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Order").assertDoesNotExist()
        val alpha = compose.onNodeWithText("Alpha")
        val bravo = compose.onNodeWithText("Bravo")
        fun ordered() = bravo.fetchSemanticsNode().positionInRoot.y < alpha.fetchSemanticsNode().positionInRoot.y
        assertFalse(ordered())
        shot("010-today-time-order")
        tab("Reminders")
        assertFalse(ordered())
        compose.onNodeWithText("Reorder").assertDoesNotExist()
        compose.onNodeWithText("Import reminders").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reminder options").performClick()
        shot("020-schedule-options")
        compose.onNodeWithText("Reorder").performClick()
        compose.onNodeWithText("Reorder reminders").assertIsDisplayed()
        compose.onNodeWithContentDescription("Move Bravo up").performClick()
        assertTrue(ordered())
        compose.onNodeWithText("Done").performClick()
        assertTrue(ordered())
        compose.activityRule.scenario.recreate()
        assertTrue(ordered())
        compose.onNodeWithContentDescription("Move Bravo up").assertDoesNotExist()
        val tile = compose.onNodeWithText("Bravo")
        tile.performTouchInput { swipeRight() }
        compose.onNodeWithText("Archive reminder?").assertDoesNotExist()
        compose.onNodeWithText("Archive").assertIsDisplayed()
        tile.assertIsDisplayed()
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("Archive reminder?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        tile.assertIsDisplayed()
        tile.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Delete reminder?").assertDoesNotExist()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete reminder?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        tile.assertIsDisplayed()
        tile.performTouchInput { swipeRight() }
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("Archive").performClick()
        tile.assertDoesNotExist()
        compose.onNodeWithContentDescription("Filter reminders").performClick()
        compose.onNodeWithText("Archived").performClick()
        tile.assertIsDisplayed()
        tile.performClick()
        compose.onNodeWithText("Manage reminder").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Archived reminder").assertIsDisplayed()
        compose.onNodeWithText("Restore reminder").performClick()
        tile.assertDoesNotExist()
        compose.onNodeWithText("No archived reminders").assertIsDisplayed()
        compose.onNodeWithText("Clear filter").performClick()
        tile.assertIsDisplayed()
        compose.onNodeWithContentDescription("Filter reminders").performClick()
        compose.onNodeWithText("Archived").performClick()
        compose.onNodeWithContentDescription("Reminder options").performClick()
        compose.onNodeWithText("Reorder").assertDoesNotExist()
        compose.onNodeWithText("Import reminders").assertIsDisplayed()
    }

    @Test fun schedulesUseTimeOrderWithAnytimeLastAndWeekendIncludesBothDays() {
        compose.runOnIdle {
            val day = LocalDate.now()
            val planner = FlexiblePlanner(Preferences(compose.activity)) { day }
            planner.create(PlanVersion(day, "Anytime note"))
            planner.create(PlanVersion(day, "Breakfast", time = LocalTime.of(9, 0),
                rule = RepeatRule(RepeatKind.WEEKDAYS, setOf(DayOfWeek.SATURDAY))))
            planner.create(PlanVersion(day, "Contest", time = LocalTime.of(7, 59),
                rule = RepeatRule(RepeatKind.WEEKDAYS, setOf(DayOfWeek.SUNDAY))))
            planner.create(PlanVersion(day, "Wake", time = LocalTime.of(7, 0), rule = RepeatRule(RepeatKind.WEEKEND)))
        }
        tab("Reminders")
        fun position(title: String) = compose.onNodeWithText(title).fetchSemanticsNode().positionInRoot.y
        fun filter(label: String) {
            compose.onNodeWithContentDescription("Filter reminders").performClick()
            compose.onNode(hasText(label) and SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.Selected)).performScrollTo().performClick()
        }
        assertTrue(position("Wake") < position("Contest"))
        assertTrue(position("Contest") < position("Breakfast"))
        assertTrue(position("Breakfast") < position("Anytime note"))
        compose.onNodeWithContentDescription("Reminder options").performClick()
        compose.onNodeWithText("Reorder").performClick()
        compose.onNodeWithContentDescription("Move Contest up").performClick()
        assertTrue(position("Contest") < position("Wake"))
        compose.onNodeWithText("Sort by time").performClick()
        compose.onNodeWithText("Done").performClick()
        assertTrue(position("Wake") < position("Contest"))
        filter("Saturday")
        compose.onNodeWithText("Contest").assertDoesNotExist()
        assertTrue(position("Wake") < position("Breakfast"))
        filter("Sunday")
        compose.onNodeWithText("Breakfast").assertDoesNotExist()
        assertTrue(position("Wake") < position("Contest"))
        filter("Weekend")
        assertTrue(position("Contest") < position("Breakfast"))
        shot("020-weekend-time-order")
    }

    @Test fun bothFilterSheetsReachEveryDayTypeAtLargeTextAndHistoryUsesTheSelection() {
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        val saturday = LocalDate.now().with(TemporalAdjusters.previous(DayOfWeek.SATURDAY))
        val day = saturday.minusDays(2)
        compose.runOnIdle {
            val planner = FlexiblePlanner(Preferences(compose.activity)) { day }
            for (kind in listOf(RepeatKind.HOME, RepeatKind.LEAVE, RepeatKind.WEEKEND)) {
                val id = planner.create(PlanVersion(day, "${kind.name} fixture", rule = RepeatRule(kind)))
                val occurrence = if (kind == RepeatKind.WEEKEND) FlexiblePlanner.identity(id, saturday)
                    else planner.addExtra(id, day, LocalTime.of(9, 0))
                planner.report(occurrence, Entry(Outcome.DONE, LocalTime.of(9, 0)))
            }
        }
        compose.activityRule.scenario.recreate()
        fun choice(label: String) = compose.onNode(hasText(label) and
            SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected))
        fun checkChoices() {
            for (filter in ReminderFilter.entries) choice(filter.label).performScrollTo().assertIsDisplayed()
        }
        tab("Reminders")
        shot("020-schedules-320-font200")
        compose.onNodeWithContentDescription("Filter reminders").performClick()
        checkChoices()
        shot("020-schedule-day-types-320-font200")
        choice("Work from home").performScrollTo().performClick()
        compose.onNodeWithText("HOME fixture").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("LEAVE fixture").assertDoesNotExist()

        tab("History")
        compose.onNodeWithText("Filters").performClick()
        compose.onNodeWithText("Filter by type").performClick()
        checkChoices()
        choice("Weekend").performScrollTo().performClick()
        compose.onNodeWithText("WEEKEND fixture").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("HOME fixture").assertDoesNotExist()
        compose.onNodeWithText("Week").performClick().assertIsSelected()
        shot("history-week-320-font200-dark")
        for (label in listOf("Activity", "Week", "Journal")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("$label stays on one line at 200% text", 1, layout.lineCount)
            assertEquals("$label is complete at 200% text", label.length, layout.getLineEnd(0, visibleEnd = true))
        }
        compose.onNodeWithText("Weekend", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("View week details", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Suppress("DEPRECATION")
    @Test fun notificationSettingsIsAnAlertsAndSoundsRow() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Notifications").assertDoesNotExist()
        shot("040-settings-categories")
        compose.onNodeWithText("Alerts & sounds").performClick()
        compose.onNodeWithText("Notifications").performScrollTo().assertIsDisplayed()
        shot("041-settings-alerts")
        compose.runOnIdle {
            val handler = android.content.pm.ResolveInfo().apply {
                activityInfo = android.content.pm.ActivityInfo().apply {
                    name = "fixture.android.NotificationSettings"
                    packageName = "fixture.android"
                    exported = true
                    applicationInfo = android.content.pm.ApplicationInfo().apply {
                        packageName = "fixture.android"
                        flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM
                    }
                }
            }
            Shadows.shadowOf(compose.activity.packageManager).addResolveInfoForIntent(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS), handler)
        }
        compose.onNodeWithText("Notifications").performClick()
        compose.runOnIdle {
            val intent = requireNotNull(Shadows.shadowOf(compose.activity).nextStartedActivity)
            assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent.action)
            assertEquals(compose.activity.packageName, intent.getStringExtra(android.provider.Settings.EXTRA_APP_PACKAGE))
        }
    }

    @Test fun clonesAnEditableReminderFromTheDayTypeFilteredLibrary() {
        val day = LocalDate.now()
        val storage = Preferences(compose.activity)
        compose.runOnIdle {
            val planner = FlexiblePlanner(storage) { day }
            val home = planner.create(PlanVersion(day, "Home routine", rule = RepeatRule(RepeatKind.HOME),
                category = ReminderCategory.WAKING_UP))
            planner.create(PlanVersion(day, "Leave routine", rule = RepeatRule(RepeatKind.LEAVE)))
            planner.saveJournalEntry(planner.addExtra(home, day, null), "Original note", java.time.Instant.now())
        }
        tab("Reminders")
        compose.onNodeWithContentDescription("Filter reminders").performClick()
        compose.onNode(hasText("Work from home") and
            SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).performClick()
        compose.onNodeWithText("Leave routine").assertDoesNotExist()
        compose.onNodeWithContentDescription("Actions for Home routine").performScrollTo().performClick()
        compose.onNodeWithText("Clone reminder").performClick()
        compose.onNodeWithText("New reminder").assertIsDisplayed()
        compose.onNodeWithText("Home routine").assertIsDisplayed()
        compose.onNodeWithText("Title").performTextReplacement("Home routine copy")
        compose.onNodeWithText("Create reminder").performClick()
        compose.onNodeWithText("Home routine copy").assertIsDisplayed()
        compose.runOnIdle {
            val plan = requireNotNull(storage.planSnapshot())
            val copy = plan.items.values.single { it.at(day)?.title == "Home routine copy" }
            assertEquals(RepeatKind.HOME, copy.at(day)?.rule?.kind)
            assertEquals(ReminderCategory.WAKING_UP, copy.at(day)?.category)
            assertEquals("Original note", plan.journalEntries.values.single().text)
            assertFalse(FlexiblePlanner.identity(copy.id, day) in plan.journalEntries)
            assertFalse(plan.changes.keys.any { FlexiblePlanner.parts(it).first == copy.id })
        }
    }

    @Test fun compactLargeTextShowsCalendarGridAndConfirmButton() {
        RuntimeEnvironment.setQualifiers("w320dp-h560dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        add()
        compose.onNodeWithText("Date and time").performScrollTo().performClick()
        compose.onNodeWithText("Change date").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Next month").assertIsDisplayed()
        compose.onNodeWithText("Choose date").assertIsDisplayed()
        val nextMonthDay = LocalDate.now().plusMonths(1).withDayOfMonth(28)
        compose.onNodeWithContentDescription("Next month").performClick()
        compose.onNodeWithContentDescription(dayLabel(nextMonthDay)).performScrollTo().performClick()
        compose.onNodeWithText("Choose date").assertIsDisplayed()
        shot("051-calendar-320-font200")
        compose.onNodeWithText("Choose date").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(dayLabel(nextMonthDay)).performScrollTo().assertIsDisplayed()
    }

    @Test fun scheduleChangeCalendarAcceptsOnlyCurrentOrFutureWeekdays() {
        val today = LocalDate.now()
        val initial = if (today.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) {
            today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        } else today
        val weekendInGrid = initial.withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))

        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Schedule & calendar").performClick()
        compose.onNodeWithText("Day-type overrides").performScrollTo().performClick()
        compose.onNodeWithContentDescription(dayLabel(initial)).assertIsSelected()
        compose.onNodeWithContentDescription(dayLabel(weekendInGrid)).assertIsNotEnabled()
        compose.onNodeWithText("Type date").performClick()

        val input = compose.onNodeWithText("Date (YYYY-MM-DD)")
        val choose = compose.onNodeWithText("Choose date")
        input.performTextReplacement(today.minusDays(1).toString())
        choose.assertIsNotEnabled()
        input.performTextReplacement(today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY)).toString())
        choose.assertIsNotEnabled()
        input.performTextReplacement(initial.toString())
        choose.assertIsEnabled().performClick()
        compose.onNodeWithText("Day-type override").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Schedule & calendar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test fun lockScreenAlarmNameSwitchWritesThePrivacySetting() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Alerts & sounds").performClick()
        val switch = compose.onNodeWithText("Show alarm names on lock screen")
        switch.performScrollTo().assertIsOn().performClick()
        switch.assertIsOff()
        compose.runOnIdle { assertFalse(AlarmTitlePrivacy.showOnLockScreen(Preferences(compose.activity))) }
        switch.performClick().assertIsOn()
        compose.runOnIdle { assertTrue(AlarmTitlePrivacy.showOnLockScreen(Preferences(compose.activity))) }
        compose.onNodeWithText("Android alarm permissions").performScrollTo().performClick()
        compose.onNodeWithText("Display over other apps").performScrollTo().assertIsDisplayed()
        shot("033-optional-overlay")
    }

    // receiveResult delivers the Intent but Robolectric does not install a URI permission.
    @org.robolectric.annotation.Implements(className = "android.app.ContextImpl")
    class PickerGrant : org.robolectric.shadows.ShadowContextImpl() {
        @org.robolectric.annotation.Implementation
        fun checkUriPermission(uri: Uri, pid: Int, uid: Int, flags: Int): Int =
            if (uri.toString() == "content://downloads.fixture/document/downloaded" &&
                pid == android.os.Process.myPid() && uid == android.os.Process.myUid() &&
                flags == Intent.FLAG_GRANT_READ_URI_PERMISSION) android.content.pm.PackageManager.PERMISSION_GRANTED
            else android.content.pm.PackageManager.PERMISSION_DENIED
    }

    @Config(shadows = [PickerGrant::class])
    @Test fun filePickerImportsAndSavesASongWithoutOpeningPhoneTones() {
        add()
        compose.onNodeWithText("Title").performTextInput("Choose tone")
        pickSuggestedTime()
        compose.onNodeWithText("Alert").performScrollTo().performClick()
        compose.onNodeWithText("Ringing notification").performClick()
        compose.onNodeWithText("Sound & vibration").performScrollTo().performClick()
        compose.onNodeWithText("My audio").performClick()
        compose.onNodeWithText("Import audio file").performScrollTo().performClick()
        compose.runOnIdle {
            val activity = Shadows.shadowOf(compose.activity)
            val launch = requireNotNull(activity.nextStartedActivityForResult).intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, launch.action)
            assertEquals("audio/*", launch.type)
            assertTrue(launch.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(launch.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            val context = compose.activity
            val provider = PrivateSoundsTest.FixtureProvider()
            val authority = "downloads.fixture"
            provider.attachInfo(context, ProviderInfo().apply { this.authority = authority })
            ShadowContentResolver.registerProviderInternal(authority, provider)
            val source = File(context.cacheDir, "selected-audio.wav")
            context.resources.openRawResource(R.raw.alarm_fallback).use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            PrivateSoundsTest.FixtureProvider.source = source
            val uri = Uri.parse("content://$authority/document/downloaded")
            activity.receiveResult(launch, Activity.RESULT_OK, Intent().apply {
                clipData = ClipData.newRawUri("Audio", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }
        compose.waitUntil(timeoutMillis = 8_000) {
            compose.onAllNodesWithText("Morning song.wav").fetchSemanticsNodes().isNotEmpty()
        }
        compose.checkLayout("Imported sound")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Create reminder").performClick()
        compose.runOnIdle {
            val context = compose.activity
            val reminder = FlexiblePlanner(Preferences(context)) { LocalDate.now() }.state.items.values.single()
            val config = LiveReminders(context).config(reminder.id)
            assertEquals("Morning song.wav", config.toneTitle)
            assertTrue(config.sound.startsWith("private:"))
            val privateFile = PrivateSounds(context).file(config.sound.removePrefix("private:"))
            assertArrayEquals(File(context.cacheDir, "selected-audio.wav").readBytes(), privateFile.readBytes())
        }
    }

}
