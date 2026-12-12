package dev.gaurav.dailyrhythm

import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TimeZone
import java.util.UUID
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run with `-e reminderImportScenario true` on a disposable, unlocked Android emulator. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ReminderImportFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val evidence get() = requireNotNull(context.getExternalFilesDir(null))

    @Test fun futureTimeAppearsInTodayAndTheSameBackupAddsNoDuplicates() = journey("reimport") { fixture ->
        step = "choose the encrypted backup and open the date-grouped review"
        enterLibrary(fixture.token)
        chooseBackup(fixture)
        unlock()
        show(await(hasText("Today · ${shortDate(fixture.today)}")))
        show(await(hasText("Tomorrow · ${shortDate(fixture.today.plusDays(1))}")))
        show(await(hasText(fixture.todayTitle))).assertIsOn()
        show(await(hasText(fixture.tomorrowTitle))).assertIsOn()
        fixture.assertStored()
        capture("01-review")

        step = "confirm and open the current agenda"
        click("Add 2 reminders")
        show(await(hasText("2 reminders added")))
        show(await(hasText("1 starts today.")))
        fixture.assertStored(fixture.todayId, fixture.tomorrowId)
        capture("02-added")
        click("View Today")
        show(await(hasText(fixture.todayTitle)))
        assertEquals(1, ui.onAllNodes(hasText(fixture.todayTitle)).fetchSemanticsNodes().size)
        ui.onNode(hasText(fixture.tomorrowTitle)).assertDoesNotExist()
        capture("03-today")

        step = "return to the filtered library and import the identical file again"
        device.pressBack()
        assertLibrary(fixture.token)
        chooseBackup(fixture)
        unlock()
        show(await(hasText("No reminders to add")))
        click(await(hasText("Skipped reminders (", substring = true) and hasClickAction()))
        show(await(hasText(fixture.todayTitle)))
        show(await(hasText(fixture.tomorrowTitle)))
        assertTrue(ui.onAllNodes(hasText("Already on this phone")).fetchSemanticsNodes().size >= 2)
        capture("04-duplicates")
        click("Done")
        assertLibrary(fixture.token)
        fixture.assertStored(fixture.todayId, fixture.tomorrowId)
    }

    @Test fun backOrCancelFromPickerUnlockAndReviewKeepsTheLibraryAndWritesNothing() = journey("cancel") { fixture ->
        enterLibrary(fixture.token)
        step = "cancel the Android file picker"
        openPicker()
        device.pressBack()
        assertLibrary(fixture.token)
        fixture.assertStored()

        step = "cancel the password dialog"
        chooseBackup(fixture)
        show(await(hasText("Unlock backup")))
        click("Cancel")
        assertLibrary(fixture.token)
        fixture.assertStored()

        step = "discard a date-grouped review with a changed selection after recreation"
        chooseBackup(fixture)
        unlock()
        click(fixture.tomorrowTitle)
        show(await(hasText("Add 1 reminder") and hasClickAction()))
        recreate()
        show(await(hasText(fixture.tomorrowTitle))).assertIsOff()
        show(await(hasText("Add 1 reminder") and hasClickAction()))
        device.pressBack()
        assertLibrary(fixture.token)
        fixture.assertStored()
    }

    @Test fun passwordRetryAndScheduleSelectionOnlyAddTheChosenReminders() = journey("retry", expired = true) { fixture ->
        step = "try a wrong password and keep the chosen file available"
        enterLibrary(fixture.token)
        chooseBackup(fixture)
        unlock("incorrect fixture password")
        show(await(hasText("Check the password", substring = true)))
        await(hasSetTextAction() and hasText("Backup password"))
        fixture.assertStored()
        capture("01-password-error")

        step = "cancel the alternate file picker and retry the original backup"
        click("Choose another file")
        awaitPicker()
        device.pressBack()
        show(await(hasText("Unlock backup")))
        fixture.assertStored()

        step = "change the preselected schedules"
        unlock()
        show(await(hasText(fixture.todayTitle))).assertIsOn()
        show(await(hasText(fixture.tomorrowTitle))).assertIsOn()
        show(await(hasText(fixture.expiredTitle))).assertIsOff()
        click(fixture.todayTitle)
        click(fixture.tomorrowTitle)
        show(await(hasText("Add reminders"))).assertIsNotEnabled()

        step = "add today's reminder and explicitly move the expired one-off to tomorrow"
        click(fixture.todayTitle)
        click(fixture.expiredTitle)
        click("Add 2 reminders")
        show(await(hasText("2 reminders added")))
        fixture.assertStored(fixture.todayId, requireNotNull(fixture.expiredId))
        click("View Today")
        show(await(hasText(fixture.todayTitle)))
        ui.onNode(hasText(fixture.expiredTitle)).assertDoesNotExist()
    }

    private fun journey(name: String, expired: Boolean = false, run: ImportJourney.(Fixture) -> Unit) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminderImportScenario") == "true")
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val originalZone = TimeZone.getDefault()
        val utcHour = ZonedDateTime.now(ZoneOffset.UTC).hour
        val offset = ZoneOffset.ofHours(Math.floorMod(24 - utcHour, 24) - 12)
        // Keep the app process at local midday so a near-midnight host run still tests the same-day branch.
        TimeZone.setDefault(TimeZone.getTimeZone(offset))
        try {
            val today = LocalDate.now()
            val yesterday = today.minusDays(1)
            val prefs = Preferences(context)
            LiveReminders(context).initialize()
            val planner = FlexiblePlanner(prefs) { yesterday }
            val original = planner.state
            val token = UUID.randomUUID().toString().take(8)
            val fileName = "ReminderImport-$token.drbackup"
            val resolver = context.contentResolver
            val file = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            }))
            try {
                val kept = planner.create(PlanVersion(yesterday, "Already in my plans $token"))
                planner.report(FlexiblePlanner.identity(kept, yesterday), Entry(Outcome.DONE, LocalTime.of(9, 0)))
                val before = planner.state
                val todayTitle = "Water the balcony plants before dinner $token"
                val tomorrowTitle = "Stretch before work $token"
                val expiredTitle = "Return the borrowed book $token"
                val todayId = planner.create(PlanVersion(today, todayTitle, time = LocalTime.of(18, 0)))
                val tomorrowId = planner.create(PlanVersion(today, tomorrowTitle, time = LocalTime.of(8, 0)))
                val expiredId = if (expired) planner.create(PlanVersion(today, expiredTitle, time = LocalTime.of(9, 0),
                    rule = RepeatRule(RepeatKind.ONCE, oneDate = today))) else null
                requireNotNull(resolver.openOutputStream(file)).use {
                    LocalBackup.export(context, it, PASSWORD.toCharArray(), includeSounds = false)
                }
                prefs.savePlan(before)

                val fixture = Fixture(prefs, before, token, fileName, today,
                    todayTitle, todayId, tomorrowTitle, tomorrowId, expiredTitle, expiredId)
                runEmptyComposeUiTest {
                    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                        val journey = ImportJourney(this, name, scenario)
                        try {
                            journey.run(fixture)
                        } catch (failure: Throwable) {
                            runCatching { device.takeScreenshot(File(evidence, "import-$name-failure.png")) }
                            runCatching { device.dumpWindowHierarchy(File(evidence, "import-$name-failure.xml")) }
                            throw AssertionError("Import $name failed at '${journey.step}': ${failure.message}", failure)
                        }
                    }
                }
            } finally {
                prefs.savePlan(original)
                resolver.delete(file, null, null)
            }
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }

    private class Fixture(
        val prefs: Preferences, val before: FlexState, val token: String, val fileName: String, val today: LocalDate,
        val todayTitle: String, val todayId: String, val tomorrowTitle: String, val tomorrowId: String,
        val expiredTitle: String, val expiredId: String?
    ) {
        fun assertStored(vararg imported: String) {
            val planner = FlexiblePlanner(prefs) { today }
            val state = planner.state
            assertEquals(imported.toSet(), state.items.keys - before.items.keys)
            assertEquals("Existing reminders, history, and planning settings", before,
                state.copy(items = state.items - imported.toSet()))
            val todayIds = planner.occurrences(today).filter { it.scheduled }.map { it.itemId }
            val tomorrowIds = planner.occurrences(today.plusDays(1)).filter { it.scheduled }.map { it.itemId }
            assertEquals(if (todayId in imported) 1 else 0, todayIds.count { it == todayId })
            assertFalse(tomorrowId in todayIds)
            assertFalse(expiredId in todayIds)
            if (tomorrowId in imported) assertEquals(1, tomorrowIds.count { it == tomorrowId })
            if (expiredId in imported) assertEquals(1, tomorrowIds.count { it == expiredId })
        }
    }

    private inner class ImportJourney(
        val ui: ComposeUiTest,
        private val name: String,
        private val scenario: ActivityScenario<MainActivity>
    ) {
        var step = "open the reminders library"

        fun recreate() { scenario.recreate() }

        fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
            ui.waitUntil("one node matching $matcher", 20_000) {
                ui.onAllNodes(matcher).fetchSemanticsNodes().size == 1
            }
            return ui.onNode(matcher)
        }

        fun show(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
            if (!node.isDisplayed()) node.performScrollTo()
            return node.assertIsDisplayed()
        }

        fun click(node: SemanticsNodeInteraction) { show(node).performClick() }

        fun click(label: String) = click(await(hasText(label) and hasClickAction()))

        fun enterLibrary(query: String) {
            click("Reminders")
            show(await(hasSetTextAction() and hasText("Search reminders"))).performTextReplacement(query)
            hideKeyboard()
            assertLibrary(query)
        }

        private fun hideKeyboard() {
            val ime = WindowInsetsCompat.Type.ime()
            scenario.onActivity { activity ->
                val window = activity.window
                WindowCompat.getInsetsController(window, window.decorView).hide(ime)
            }
            ui.waitUntil("keyboard hidden", 5_000) {
                var hidden = false
                scenario.onActivity { activity ->
                    hidden = ViewCompat.getRootWindowInsets(activity.window.decorView)?.isVisible(ime) != true
                }
                hidden
            }
            ui.waitForIdle()
        }

        fun assertLibrary(query: String) {
            await(hasContentDescription("Schedule options") and hasClickAction())
            await(hasSetTextAction() and editableText(query))
        }

        fun openPicker() {
            click(await(hasContentDescription("Schedule options") and hasClickAction()))
            show(await(hasText("Import reminders") and hasClickAction()))
                .performSemanticsAction(SemanticsActions.OnClick)
            awaitPicker()
        }

        fun awaitPicker() {
            // The import destination launches the picker from a Compose effect.
            // Finish the Compose transition before switching to UI Automator.
            ui.waitForIdle()
            // App package visibility can hide the resolver even while ACTION_OPEN_DOCUMENT launches it.
            val documentsUi = By.pkg(Pattern.compile(".*\\.documentsui")).depth(0)
            assertTrue("Android document picker should be in the foreground",
                device.wait(Until.hasObject(documentsUi), 25_000))
        }

        fun chooseBackup(fixture: Fixture) {
            openPicker()
            val file = By.text(fixture.fileName)
            if (!device.hasObject(file)) {
                val roots = device.findObject(By.desc("Show roots")) ?: device.findObject(By.desc("Open from"))
                roots?.click()
                device.wait(Until.findObject(By.text("Downloads")), 10_000)?.click()
            }
            requireNotNull(device.wait(Until.findObject(file), 25_000)) {
                "Backup should be visible in the picker Downloads folder"
            }.click()
            show(await(hasText("Unlock backup")))
        }

        fun unlock(password: String = PASSWORD) {
            val field = show(await(hasSetTextAction() and hasText("Backup password")))
            field.performTextReplacement(password)
            field.performImeAction()
        }

        fun capture(label: String) {
            ui.waitForIdle()
            device.captureSettledScreenshot(evidence, "import-$name-$label")
        }
    }

    private companion object {
        const val PASSWORD = "fixture reminder import"
    }
}
