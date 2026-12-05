package dev.gaurav.dailyrhythm

import android.text.format.DateFormat
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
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
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val targetTime = LocalTime.of(19, 0)
        val is24Hour = DateFormat.is24HourFormat(context)
        val timeText = targetTime.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a"))
        val suffix = UUID.randomUUID().toString().take(6)
        val title = "Return library books $suffix"
        val previous = "Pack a bag $suffix"
        fun planner() = FlexiblePlanner(Preferences(context)) { today }
        fun text(value: String) = By.pkg(context.packageName).text(value)
        fun contains(value: String) = By.pkg(context.packageName).textContains(value)
        fun description(value: String) = By.pkg(context.packageName).desc(value)
        fun await(selector: BySelector): UiObject2 = requireNotNull(device.wait(Until.findObject(selector), 7_000)) {
            "Expected a visible app control matching $selector"
        }
        fun capture(label: String) {
            val directory = requireNotNull(context.getExternalFilesDir(null))
            assertTrue("Could not capture $label", device.takeScreenshot(File(directory, "$label.png")))
        }
        val input = By.pkg(context.packageName).clazz(EditText::class.java)

        val existing = LiveReminders(context).createPlanned(
            PlanVersion(tomorrow, previous, rule = RepeatRule(RepeatKind.ONCE, oneDate = tomorrow)),
            GentleConfig(false)
        )
        val before = planner().state.items

        ActivityScenario.launch(MainActivity::class.java).use {
            await(description("Add reminder"))
            await(description("Choose date · ${dayLabel(today)}"))
            capture("today-01-agenda")
            await(description("Choose date · ${dayLabel(today)}")).click()
            if (YearMonth.from(today) != YearMonth.from(tomorrow)) await(description("Next month")).click()
            await(description(dayLabel(tomorrow))).click()
            await(text("Choose date")).click()
            await(contains(previous))

            await(description("Add reminder")).click()
            await(input).text = "Cancel draft $suffix"
            await(text("Cancel")).click()
            await(description("Add reminder"))
            assertEquals(before, planner().state.items)

            await(description("Add reminder")).click()
            await(input).text = title
            await(contains("Choose time")).click()
            await(text("Set a time"))
            await(input)
            val timeInputs = device.findObjects(input)
            assertEquals("Expected hour and minute inputs", 2, timeInputs.size)
            timeInputs[0].text = if (is24Hour) "19" else "7"
            timeInputs[1].text = "00"
            if (!is24Hour) await(text("PM")).click()
            await(text("Set time")).click()
            await(contains(timeText))
            await(text("More options"))
            capture("today-02-inline-draft")
            await(text("More options")).click()
            await(contains("Date and time"))
            await(contains(dayLabel(tomorrow)))
            await(contains(timeText))
            assertEquals(title, await(input).text)
            capture("today-03-full-editor")

            assertTrue(device.pressBack())
            await(text("More options"))
            assertEquals(title, await(input).text)
            await(contains(timeText))
            assertEquals(before, planner().state.items)

            await(text("More options")).click()
            await(contains("Date and time"))
            await(input).text = "Uncommitted change $suffix"
            assertTrue(device.pressBack())
            await(text("Discard changes?"))
            await(text("Keep editing")).click()
            assertEquals("Uncommitted change $suffix", await(input).text)
            assertTrue(device.pressBack())
            await(text("Discard")).click()
            await(text("More options"))
            assertEquals(title, await(input).text)
            assertEquals(before, planner().state.items)

            await(text("More options")).click()
            await(contains("Date and time"))
            await(text("Create reminder")).click()
            await(description("Add reminder"))
            await(contains(title))
            assertFalse(device.hasObject(text("New reminder")))
            capture("today-04-reminder-added")

            val persisted = planner()
            val items = persisted.state.items
            assertEquals(before, items.filterKeys { it in before })
            assertEquals(1, (items.keys - before.keys).size)
            val saved = items.getValue((items.keys - before.keys).single())
            val version = saved.versions.single()
            assertEquals(title, version.title)
            assertEquals(tomorrow, version.from)
            assertEquals(RepeatRule(RepeatKind.ONCE, oneDate = tomorrow), version.rule)
            assertEquals(targetTime, version.time)
            assertEquals(listOf(tomorrow), persisted.nextDates(saved.id, today))
            val occurrence = persisted.occurrences(tomorrow).single { it.itemId == saved.id && it.scheduled }
            assertEquals(title, occurrence.title)
            assertEquals(tomorrow, occurrence.date)
            assertEquals(targetTime, occurrence.time)
            assertTrue(persisted.occurrences(tomorrow).any { it.itemId == existing.id && it.scheduled })
        }
    }
}
