package dev.gaurav.dailyrhythm

import android.app.NotificationManager
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Run unlocked on a disposable device with SYSTEM_ALERT_WINDOW first denied, then allowed. */
@RunWith(AndroidJUnit4::class)
class AlarmOverlayTest {
    @Test fun onlyFullScreenAlarmsWithAccessOpenOverTheLauncher() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val manager = context.getSystemService(NotificationManager::class.java)
        val overlay = Settings.canDrawOverlays(context)
        val expected = InstrumentationRegistry.getArguments().getString("overlayAllowed")
        if (expected != null) assertEquals(expected.toBoolean(), overlay)
        val bridge = LiveReminders(context)
        bridge.initialize()
        device.pressHome()
        for (fullScreen in if (overlay) listOf(true, false) else listOf(true)) {
            val due = ZonedDateTime.now().plusSeconds(15).withNano(0)
            val date = due.toLocalDate()
            val title = "Alarm fixture ${due.toEpochSecond()}"
            val step = "Only visible inside the alarm"
            val saved = bridge.savePlanned(
                PlanVersion(date, title, time = due.toLocalTime(),
                    rule = RepeatRule(RepeatKind.ONCE, oneDate = date), checklist = listOf(step)),
                GentleConfig(enabled = true, precise = true, ringing = true, fullScreen = fullScreen),
                enableFirstAlert = true
            )
            assertNull(saved.warning)
            val id = FlexiblePlanner.identity(saved.id, date)
            fun notification() = manager.activeNotifications.firstOrNull { it.id == RingingService.NOTIFICATION }?.notification
            val deadline = SystemClock.elapsedRealtime() + 90_000
            while (notification() == null && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(250)
            val controls = requireNotNull(notification()) { "Missing ringing notification: ${bridge.state().events.takeLast(5)}" }
            val detail = By.pkg(context.packageName).text(step)
            if (overlay && fullScreen) {
                assertNull(controls.fullScreenIntent)
                assertTrue("Alarm should appear without a tap", device.wait(Until.hasObject(detail), 15_000))
                requireNotNull(device.findObject(By.pkg(context.packageName).text("Done"))).click()
                assertTrue("Window should close after Done", device.wait(Until.gone(detail), 10_000))
            } else {
                assertEquals(fullScreen, controls.fullScreenIntent != null)
                assertFalse("No automatic window expected", device.wait(Until.hasObject(detail), 2_000))
                controls.actions.single { it.title == "Stop" }.actionIntent.send()
            }
            val end = SystemClock.elapsedRealtime() + 10_000
            while (notification() != null && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
            assertNull(notification())
            assertFalse(bridge.state().active.containsKey(id))
            assertEquals(overlay && fullScreen, FlexiblePlanner(Preferences(context)) { date }.entry(id).outcome in setOf(Outcome.DONE, Outcome.LATE))
        }
    }
}
