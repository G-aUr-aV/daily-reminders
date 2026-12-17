package dev.gaurav.dailyrhythm

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run with `-e agendaScenario true` on a disposable, unlocked emulator. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class TodayDraftFlowTest {
    @Test fun timedDraftSurvivesEditorBackAndSavesOneOccurrence() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("agendaScenario") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val directory = requireNotNull(context.getExternalFilesDir(null))
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val editorTime = LocalTime.of(19, 0)
        val inlineTime = LocalTime.of(17, 30)
        val is24Hour = DateFormat.is24HourFormat(context)
        val clock = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a")
        var step = "open Today"
        fun planner() = FlexiblePlanner(Preferences(context)) { today }
        val existingTitles = planner().occurrences(tomorrow).filter { it.scheduled }.map { it.title }.toSet()
        fun fixtureTitle(title: String) =
            generateSequence(1) { it + 1 }.map { if (it == 1) title else "$title ($it)" }
                .first { it !in existingTitles }
        val editorTitle = fixtureTitle("Return the library books")
        val inlineTitle = fixtureTitle("Pick up the parcel")
        val previous = fixtureTitle("Pack a bag")
        fun capture(label: String) {
            device.captureSettledScreenshot(directory, label)
        }
        val existing = LiveReminders(context).createPlanned(
            PlanVersion(tomorrow, previous, rule = RepeatRule(RepeatKind.ONCE, oneDate = tomorrow)),
            GentleConfig(false)
        )
        val before = planner().state.items

        fun verifySave(title: String, time: LocalTime, prior: Map<String, PlanItem>) {
            val persisted = planner()
            val items = persisted.state.items
            assertEquals(prior, items.filterKeys { it in prior })
            val newIds = items.keys - prior.keys
            assertEquals(1, newIds.size)
            val saved = items.getValue(newIds.single())
            val version = saved.versions.single()
            assertEquals(title, version.title)
            assertEquals(tomorrow, version.from)
            assertEquals(RepeatRule(RepeatKind.ONCE, oneDate = tomorrow), version.rule)
            assertEquals(time, version.time)
            assertEquals(listOf(tomorrow), persisted.nextDates(saved.id, today))
            val occurrence = persisted.occurrences(tomorrow).single { it.itemId == saved.id && it.scheduled }
            assertEquals(title, occurrence.title)
            assertEquals(tomorrow, occurrence.date)
            assertEquals(time, occurrence.time)
            assertTrue(persisted.occurrences(tomorrow).any { it.itemId == existing.id && it.scheduled })
        }

        runAndroidComposeUiTest<MainActivity> {
            val add = hasContentDescription("Add reminder")
            val more = hasText("More options")
            val create = hasText("Create reminder")
            val dateAndTime = hasText("Date and time")
            val discardDialog = hasText("Discard changes?")
            fun await(matcher: SemanticsMatcher) {
                waitUntil("one node matching ${matcher.description}", 10_000) {
                    onAllNodes(matcher).fetchSemanticsNodes().size == 1
                }
            }
            fun click(matcher: SemanticsMatcher, scroll: Boolean = false) {
                val clickable = matcher and hasClickAction()
                await(clickable)
                val control = onNode(clickable)
                if (scroll) control.performScrollTo()
                control.assertIsDisplayed().performClick()
            }
            fun awaitKeyboardHidden() {
                val window = requireNotNull(activity).window
                val ime = WindowInsetsCompat.Type.ime()
                waitUntil("keyboard hidden", 5_000) {
                    runOnUiThread { ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(ime) != true }
                }
            }
            fun backTo(destination: SemanticsMatcher) {
                val window = requireNotNull(activity).window
                runOnIdle { WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime()) }
                awaitKeyboardHidden()
                instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                await(destination)
            }
            fun replaceText(label: String, value: String) {
                val field = hasSetTextAction() and hasText(label)
                await(field)
                onNode(field).performScrollTo().performTextReplacement(value)
                // The floating label can be exposed on a separate node after editing.
                await(hasSetTextAction() and editableText(value))
            }
            fun enterTime(time: LocalTime) {
                // The title IME can move the time row between scroll and tap on small screens.
                onNode(hasSetTextAction() and hasText("Reminder title")).performImeAction()
                awaitKeyboardHidden()
                click(hasText("Choose time", substring = true), scroll = true)
                val hour = if (is24Hour) time.hour else (time.hour + 11) % 12 + 1
                replaceText("Hour", hour.toString())
                replaceText("Minute", time.minute.toString().padStart(2, '0'))
                if (!is24Hour) click(hasText("PM"), scroll = true)
                click(hasText("Set time"))
                await(hasText("Tomorrow,", substring = true) and hasText(time.format(clock), substring = true))
            }

            try {
                await(add)
                val datePicker = hasContentDescription("Choose date · ${dayLabel(today)}")
                await(datePicker)
                capture("today-01-agenda")

                step = "select tomorrow"
                click(datePicker)
                if (YearMonth.from(today) != YearMonth.from(tomorrow)) click(hasContentDescription("Next month"))
                click(hasContentDescription(dayLabel(tomorrow)), scroll = true)
                click(hasText("Choose date"))
                await(hasText(previous))

                step = "cancel draft without writing"
                click(add)
                replaceText("Reminder title", "Cancel draft")
                click(hasText("Cancel"), scroll = true)
                await(add)
                assertEquals(before, planner().state.items)

                step = "enter time for the editor draft"
                click(add)
                replaceText("Reminder title", editorTitle)
                enterTime(editorTime)
                onNode(more).performScrollTo().assertIsDisplayed()
                capture("today-02-inline-draft")

                step = "open editor with the same draft"
                click(more, scroll = true)
                await(dateAndTime)
                await(hasText(dayLabel(tomorrow)))
                await(hasText(editorTime.format(clock)))
                await(editableText(editorTitle))
                capture("today-03-full-editor")

                step = "Android Back returns to the unchanged draft"
                backTo(more)
                await(editableText(editorTitle))
                await(hasText("Tomorrow,", substring = true) and hasText(editorTime.format(clock), substring = true))
                assertEquals(before, planner().state.items)

                step = "keep editing after changing the title"
                click(more, scroll = true)
                await(dateAndTime)
                val unsavedTitle = "Uncommitted change"
                replaceText("Title", unsavedTitle)
                val editorBack = hasContentDescription("Back")
                // The system Back action can go to the focused editor's IME. Use the
                // visible editor control for discard; system Back is exercised above.
                click(editorBack)
                await(discardDialog)
                click(hasText("Keep editing"))
                waitUntil("discard dialog dismissed", 10_000) {
                    onAllNodes(discardDialog).fetchSemanticsNodes().isEmpty()
                }
                await(editableText(unsavedTitle))

                step = "discard editor changes"
                click(editorBack)
                await(discardDialog)
                click(hasText("Discard"))
                await(more)
                await(editableText(editorTitle))
                assertEquals(before, planner().state.items)

                step = "save from the full editor"
                click(more, scroll = true)
                await(dateAndTime)
                click(create)
                await(add)
                await(hasText(editorTitle))
                onNode(hasText("New reminder")).assertDoesNotExist()
                capture("today-04-reminder-added")
                verifySave(editorTitle, editorTime, before)
                val afterEditorSave = planner().state.items

                step = "save directly from the inline draft"
                click(add)
                replaceText("Reminder title", inlineTitle)
                enterTime(inlineTime)
                click(create, scroll = true)
                await(add)
                await(hasText(inlineTitle))
                verifySave(inlineTitle, inlineTime, afterEditorSave)
                capture("today-05-inline-reminder-added")
            } catch (failure: Throwable) {
                runCatching { capture("today-failure") }
                runCatching { device.dumpWindowHierarchy(File(directory, "today-failure.xml")) }
                throw AssertionError("Today draft failed at '$step': ${failure.message}", failure)
            }
        }
    }
}

internal fun editableText(value: String) = SemanticsMatcher("Editable text is '$value'") { node ->
    // IMEs can annotate a composing word without changing the entered characters.
    node.config.getOrNull(SemanticsProperties.EditableText)?.text == value
}

internal fun UiDevice.captureSettledScreenshot(directory: File, name: String) {
    // A Compose assertion can see the next destination before its transition reaches the display.
    SystemClock.sleep(400)
    waitForIdle(1_000)
    assertTrue("Could not capture $name", takeScreenshot(File(directory, "$name.png")))
}
