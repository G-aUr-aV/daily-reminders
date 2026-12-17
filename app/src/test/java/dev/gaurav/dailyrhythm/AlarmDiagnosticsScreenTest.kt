package dev.gaurav.dailyrhythm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import java.time.ZoneId
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlarmDiagnosticsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun recentActivityShowsLocalHistoryAndCanHideNames() {
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now(zone).minusDays(1)
        val lateTime = day.atTime(21, 37).atZone(zone).toInstant()
        val timeout = day.atTime(20, 30).atZone(zone).toInstant()
        lateinit var localTime: String
        compose.runOnIdle {
            val storage = Preferences(compose.activity)
            val planner = FlexiblePlanner(storage) { day }
            val walk = FlexiblePlanner.identity(planner.create(PlanVersion(day, "Evening walk", time = LocalTime.of(21, 30), durationMinutes = 5)), day)
            val read = FlexiblePlanner.identity(planner.create(PlanVersion(day, "Quiet reading", time = LocalTime.of(20, 25))), day)
            planner.report(walk, Entry(Outcome.DONE, loggedAt = lateTime.plusSeconds(120)))
            val live = LiveStore(storage)
            live.save(requireNotNull(live.read()).copy(events = listOf(
                AlertEvent(read, "AUDIO_HEALTH", "Selected sound unreadable. Using bundled fallback: content://private/tone", timeout.minusSeconds(240)),
                AlertEvent(read, "UNANSWERED", "Five-minute session deadline; no outcome recorded.", timeout),
                AlertEvent(walk, "DELIVERED_LATE", "Ringing requested; no outcome recorded", lateTime)
            )))
            localTime = android.text.format.DateFormat.getTimeFormat(compose.activity).format(Date.from(lateTime))
        }
        open()
        compose.onNodeWithText(dayLabel(day)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("$localTime · Alarm triggered late").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Reminder marked done late at ", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Alarm timed out", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The session reached its five-minute limit.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Technical details").assertDoesNotExist()
        compose.onNodeWithText("Alarm setup").performScrollTo()
        capture("alarm-diagnostics")

        compose.onNodeWithText("Quiet reading").performScrollTo().performClick()
        compose.onNodeWithText("AUDIO_HEALTH", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("content://private/tone", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Hide reminder names").performScrollTo().performClick()
        compose.onNodeWithText("Evening walk").assertDoesNotExist()
        compose.onNodeWithText("Quiet reading").assertDoesNotExist()
        compose.onNodeWithText("Alarm timed out", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun pausedAlertsAndEmptyActivityAreReadableAtLargeFont() {
        RuntimeEnvironment.setQualifiers("w320dp-h640dp-night-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.runOnIdle { Preferences(compose.activity).put(RhythmStore.REMINDERS_KEY, "false") }
        compose.activityRule.scenario.recreate()
        open()
        compose.onNodeWithText("Alerts are paused").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("No alarm activity recorded yet.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Close").assertIsDisplayed()
        capture("alarm-diagnostics-320dp-200pct")
        compose.onNodeWithText("Review alert settings").performScrollTo().performClick()
        compose.onNodeWithText("Recent alarm activity").assertDoesNotExist()
        compose.onNodeWithText("Alarm diagnostics").assertIsDisplayed()
        compose.onNodeWithText("Alerts & sounds").performScrollTo().assertIsDisplayed()
    }

    private fun open() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Alerts & sounds").performClick()
        compose.onNodeWithText("Alarm diagnostics").performScrollTo().performClick()
        compose.onNodeWithText("Recent alarm activity").assertExists()
    }

    private fun capture(name: String) {
        compose.checkLayout(name)
        compose.runOnIdle {
            val root = WindowInspector.getGlobalWindowViews().last { it.isShown }
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val output = File("build/reports/quiet-native/$name.png")
            output.parentFile?.mkdirs()
            output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
