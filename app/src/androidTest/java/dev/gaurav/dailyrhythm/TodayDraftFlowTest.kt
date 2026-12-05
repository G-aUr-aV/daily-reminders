package dev.gaurav.dailyrhythm

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.text.format.DateFormat
import android.widget.EditText
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run with `-e agendaScenario true` on a disposable, unlocked emulator. */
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
        val suffix = UUID.randomUUID().toString().take(6)
        val editorTitle = "Return library books $suffix"
        val inlineTitle = "Pick up the parcel $suffix"
        val previous = "Pack a bag $suffix"
        var step = "open Today"
        fun planner() = FlexiblePlanner(Preferences(context)) { today }
        fun text(value: String) = By.pkg(context.packageName).text(value)
        fun contains(value: String) = By.pkg(context.packageName).textContains(value)
        fun description(value: String) = By.pkg(context.packageName).desc(value)
        fun await(selector: BySelector): UiObject2 = requireNotNull(device.wait(Until.findObject(selector), 10_000)) {
            "Expected a visible app control matching $selector"
        }
        fun capture(label: String) {
            assertTrue("Could not capture $label", device.takeScreenshot(File(directory, "$label.png")))
        }
        val input = By.pkg(context.packageName).clazz(EditText::class.java)
        val create = text("Create reminder")
        val more = text("More options")
        val add = description("Add reminder")
        fun backTo(destination: BySelector) {
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            await(destination)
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

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun hideKeyboard() {
                val ime = WindowInsetsCompat.Type.ime()
                scenario.onActivity { activity ->
                    WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        .hide(ime)
                }
                repeat(30) {
                    var visible = false
                    scenario.onActivity { activity ->
                        visible = ViewCompat.getRootWindowInsets(activity.window.decorView)?.isVisible(ime) == true
                    }
                    if (!visible) return
                    SystemClock.sleep(100)
                }
                error("Keyboard remained visible")
            }

            fun enterTitle(title: String) {
                await(input).text = title
                assertEquals(title, await(input).text)
                hideKeyboard()
            }

            fun clickOnAgenda(selector: BySelector) {
                val shown = device.wait(Until.findObject(selector), 2_000)
                if (shown != null) {
                    shown.click()
                    return
                }
                val scrollable = await(By.pkg(context.packageName).scrollable(true))
                scrollable.scroll(Direction.DOWN, 0.75f)
                await(selector).click()
            }

            fun enterTime(time: LocalTime) {
                val chooseTime = contains("Choose time")
                val setTime = text("Set time")
                clickOnAgenda(chooseTime)
                // A pending IME resize can move the draft control during the first tap.
                if (!device.wait(Until.hasObject(setTime), 3_000) && device.hasObject(chooseTime)) {
                    clickOnAgenda(chooseTime)
                }
                await(setTime)
                val timeInputs = device.findObjects(input).sortedBy { it.visibleBounds.left }
                assertEquals("Expected hour and minute inputs", 2, timeInputs.size)
                val hour = if (is24Hour) time.hour else (time.hour + 11) % 12 + 1
                timeInputs[0].text = hour.toString()
                timeInputs[1].text = time.minute.toString().padStart(2, '0')
                hideKeyboard()
                if (!is24Hour) await(text("PM")).click()
                await(setTime).click()
                val dateLabel = "Tomorrow, " + tomorrow.format(DateTimeFormatter.ofPattern("d MMM"))
                val scheduledTime = time.format(clock)
                await(By.pkg(context.packageName).text(java.util.regex.Pattern.compile(
                    "${java.util.regex.Pattern.quote(dateLabel)}\\s+·\\s+${java.util.regex.Pattern.quote(scheduledTime)}.*"
                )))
            }

            try {
                await(add)
                val datePicker = description("Choose date · ${dayLabel(today)}")
                await(datePicker)
                capture("today-01-agenda")

                step = "select tomorrow"
                await(datePicker).click()
                if (YearMonth.from(today) != YearMonth.from(tomorrow)) await(description("Next month")).click()
                await(description(dayLabel(tomorrow))).click()
                await(text("Choose date")).click()
                await(contains(previous))

                step = "cancel draft without writing"
                await(add).click()
                enterTitle("Cancel draft $suffix")
                clickOnAgenda(text("Cancel"))
                await(add)
                assertEquals(before, planner().state.items)

                step = "enter time for the editor draft"
                await(add).click()
                enterTitle(editorTitle)
                enterTime(editorTime)
                capture("today-02-inline-draft")

                step = "open editor with the same draft"
                clickOnAgenda(more)
                val dateAndTime = contains("Date and time")
                await(dateAndTime)
                await(contains(dayLabel(tomorrow)))
                await(contains(editorTime.format(clock)))
                assertEquals(editorTitle, await(input).text)
                capture("today-03-full-editor")

                step = "Android Back returns to the unchanged draft"
                backTo(more)
                assertEquals(editorTitle, await(input).text)
                await(contains(editorTime.format(clock)))
                assertEquals(before, planner().state.items)

                step = "exercise Keep editing and Discard after changing the title"
                clickOnAgenda(more)
                await(dateAndTime)
                enterTitle("Uncommitted change $suffix")
                val discardDialog = text("Discard changes?")
                backTo(discardDialog)
                await(text("Keep editing")).click()
                assertEquals("Uncommitted change $suffix", await(input).text)
                backTo(discardDialog)
                await(text("Discard")).click()
                await(more)
                assertEquals(editorTitle, await(input).text)
                assertEquals(before, planner().state.items)

                step = "save from the full editor"
                clickOnAgenda(more)
                await(dateAndTime)
                await(create).click()
                await(add)
                await(contains(editorTitle))
                assertFalse(device.hasObject(text("New reminder")))
                capture("today-04-reminder-added")
                verifySave(editorTitle, editorTime, before)
                val afterEditorSave = planner().state.items

                step = "save directly from the inline draft"
                await(add).click()
                enterTitle(inlineTitle)
                enterTime(inlineTime)
                clickOnAgenda(create)
                await(add)
                await(contains(inlineTitle))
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
