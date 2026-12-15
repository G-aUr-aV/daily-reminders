package dev.gaurav.dailyrhythm

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderImportVisualTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun compactDarkReviewWrapsLongTitlesAndKeepsConfirmationReachable() {
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        val longTitle = "Pack the library books, headphones and reusable water bottle before leaving for the evening"
        val today = LocalDate.now()
        compose.runOnIdle { assertEquals(2f, compose.activity.resources.configuration.fontScale) }
        val backup = backupOf(PlanVersion(today.plusDays(1), longTitle, time = LocalTime.of(8, 0)),
            PlanVersion(today.plusDays(2), "Read ten pages"))
        enterLibrary()
        review(backup)
        val confirm = compose.onNodeWithText("Add 2 reminders")
        awaitText("Add 2 reminders")
        compose.onNodeWithText(longTitle).performScrollTo().assertIsDisplayed().assertIsOn()
        confirm.assertIsDisplayed().assertIsEnabled()
        capture("compact-dark-review")

        compose.onNodeWithText(longTitle).performClick().assertIsOff()
        compose.onNodeWithText("Read ten pages").performScrollTo().performClick().assertIsOff()
        compose.onNodeWithText("Add reminders").assertIsDisplayed().assertIsNotEnabled()

        compose.onNodeWithText("Read ten pages").performClick()
        compose.onNodeWithText("Add 1 reminder").performClick()
        compose.onNodeWithText("1 reminder added").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsDisplayed()
        capture("compact-dark-result")
    }

    @Test fun sameDayReminderAppearsInTodayAndReimportKeepsOneCopy() {
        val oldZone = TimeZone.getDefault()
        val utcHour = ZonedDateTime.now(ZoneOffset.UTC).hour
        val localNoon = ZoneOffset.ofHours(Math.floorMod(-utcHour, 24) - 12)
        TimeZone.setDefault(TimeZone.getTimeZone(localNoon))
        try {
            compose.activityRule.scenario.recreate()
            val today = LocalDate.now()
            val title = "Water the balcony plants"
            val backup = backupOf(PlanVersion(today, title, time = LocalTime.of(18, 0)),
                PlanVersion(today, "Stretch before work", time = LocalTime.of(8, 0)))
            enterLibrary()
            review(backup)
            awaitText("Today · ${shortDate(today)}").assertIsDisplayed()
            awaitText("Tomorrow · ${shortDate(today.plusDays(1))}").assertIsDisplayed()
            awaitText("Add 2 reminders").performClick()
            awaitText("View Today").performClick()
            awaitText(title).assertIsDisplayed()
            compose.onNodeWithText("Stretch before work").assertDoesNotExist()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText("Today") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals("Today heading fits on one line at 320 dp", 1, layouts.single().lineCount)
            capture("today-after-import")

            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            review(backup)
            awaitText("No reminders to add").assertIsDisplayed()
            awaitText("Skipped reminders (2)").performClick()
            awaitText("Already on this phone", count = 2)
            awaitText("Done").assertIsDisplayed()
            capture("reimport-duplicates")
            compose.runOnIdle {
                val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
                assertEquals(2, planner.state.items.size)
                assertEquals(1, planner.occurrences(today).count { it.scheduled && it.title == title })
            }
        } finally {
            TimeZone.setDefault(oldZone)
        }
    }

    @Test fun reviewShowsFullScreenAndSoundOnlyAfterOptIn() {
        val alarm = GentleConfig(true, precise = true, ringing = true, sound = BuiltInAlarm.DAYBREAK.key)
        val backup = backupOf(PlanVersion(LocalDate.now(), "Rise early", time = LocalTime.of(6, 0)), alarm = alarm)
        enterLibrary()
        review(backup)
        val toggle = awaitText("Include alarms with built-in sounds")
        toggle.assertIsOff()
        compose.onNodeWithText("Full-screen alarm · Daybreak").assertDoesNotExist()
        toggle.performClick().assertIsOn()
        awaitText("Full-screen alarm · Daybreak").performScrollTo().assertIsDisplayed()
        capture("full-screen-alarm-review")
        awaitText("Add 1 reminder").performClick()
        awaitText("1 reminder added").assertIsDisplayed()
        compose.runOnIdle {
            val prefs = Preferences(compose.activity)
            val id = requireNotNull(prefs.planSnapshot()).items.keys.single()
            assertEquals(alarm, prefs.liveSnapshot()?.configs?.get(id))
        }
    }

    private fun backupOf(vararg versions: PlanVersion, alarm: GentleConfig? = null): File = compose.runOnIdle {
        val context = compose.activity
        val prefs = Preferences(context)
        val live = LiveReminders(context).initialize()
        val before = requireNotNull(prefs.planSnapshot())
        val planner = FlexiblePlanner(prefs) { LocalDate.now() }
        val file = File(context.cacheDir, "Evening routines.drbackup")
        try {
            val ids = versions.map(planner::create)
            if (alarm != null) prefs.saveLive(live.copy(configs = ids.associateWith { alarm }))
            file.outputStream().use { LocalBackup.export(context, it, PASSWORD.toCharArray()) }
            file
        } finally {
            prefs.saveLive(live, plan = before)
        }
    }

    private fun enterLibrary() = compose.onNode(hasText("Reminders") and hasClickAction()).performClick()

    private fun review(backup: File) {
        compose.onNodeWithContentDescription("Schedule options").performScrollTo().performClick()
        awaitText("Import reminders").performClick()
        compose.runOnIdle {
            val activity = Shadows.shadowOf(compose.activity)
            val intent = requireNotNull(activity.nextStartedActivityForResult).intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE))
            activity.receiveResult(intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(backup)))
        }
        awaitText("Backup password").performScrollTo().performTextReplacement(PASSWORD)
        awaitText("Review reminders").assertIsDisplayed().performClick()
    }

    private fun awaitText(text: String, count: Int = 1): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().size == count
        }
        return compose.onNodeWithText(text)
    }

    private fun capture(name: String) {
        compose.checkLayout(name)
        compose.runOnIdle {
            val root = WindowInspector.getGlobalWindowViews().last { it.isShown }
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val target = File("build/reports/import-review/$name.png")
            target.parentFile?.mkdirs()
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private companion object {
        const val PASSWORD = "fixture backup password"
    }
}
