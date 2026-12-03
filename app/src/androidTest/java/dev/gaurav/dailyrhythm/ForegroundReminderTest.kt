package dev.gaurav.dailyrhythm

import android.app.KeyguardManager
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a disposable unlocked emulator with notification and exact alarm access. */
@RunWith(AndroidJUnit4::class)
class ForegroundReminderTest {
    @Test fun fullScreenModeOpensInAppAndNotificationModeOpensOnTap() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val manager = context.getSystemService(NotificationManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        assertFalse("Unlock the disposable test device first", keyguard.isDeviceLocked)
        val bridge = LiveReminders(context)
        val storage = Preferences(context)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            if (Build.VERSION.SDK_INT == 37) {
                // The API 37 AOSP emulator crashes reading real Recents thumbnails in system_server.
                // Use a themed thumbnail when this fixture yields the screen to the ringing activity.
                scenario.onActivity { it.setRecentsScreenshotEnabled(false) }
            }
            for (fullScreen in listOf(true, false)) {
                val due = ZonedDateTime.now().plusSeconds(30).withNano(0)
                val date = due.toLocalDate()
                val title = if (fullScreen) "Foreground alarm fixture" else "Notification alarm fixture"
                val checklistStep = "Check the test materials"
                val saved = bridge.savePlanned(
                    PlanVersion(date, title, time = due.toLocalTime(),
                        rule = RepeatRule(RepeatKind.ONCE, oneDate = date), checklist = listOf(checklistStep)),
                    GentleConfig(enabled = true, precise = true, ringing = true, fullScreen = fullScreen),
                    enableFirstAlert = true
                )
                assertNull(saved.warning)
                val id = FlexiblePlanner.identity(saved.id, date)
                assertTrue("Expected an exact pending alarm", bridge.state().pending.containsKey(id))
                val posted = waitUntil(120_000) {
                    manager.activeNotifications.any { it.id == RingingService.NOTIFICATION }
                }
                assertTrue("Expected Android to post the ringing notification in $title. " +
                    "Recent events: ${bridge.state().events.takeLast(5)}", posted)
                val notification = manager.activeNotifications.single { it.id == RingingService.NOTIFICATION }.notification
                assertNull("Neither foreground delivery should launch a system full-screen intent", notification.fullScreenIntent)

                val checklist = By.pkg(context.packageName).text(checklistStep)
                if (!fullScreen) {
                    assertFalse("Notification mode must not open the app's alarm view automatically",
                        device.wait(Until.hasObject(checklist), 2_000))
                    assertTrue("Could not open the Android notification shade", device.openNotification())
                    val postedTitle = By.pkg("com.android.systemui").text(title)
                    assertTrue("Expected the ringing notification to open its alarm", waitUntil(20_000) {
                        // The row moves and may be replaced while SystemUI expands the shade.
                        device.waitForIdle(2_000)
                        try {
                            device.findObject(postedTitle)?.click()
                        } catch (_: StaleObjectException) {
                            // Reacquire the row if the shade replaced it before the tap.
                        }
                        device.wait(Until.hasObject(checklist), 3_000)
                    })
                }

                if (device.wait(Until.findObject(checklist), 60_000) == null) {
                    val mode = if (fullScreen) "full-screen" else "notification"
                    val window = recordAlarmWindow(context, device, "foreground-$mode-timeout")
                    fail("Expected unlocked details in $title. $window " +
                        "Recent events: ${bridge.state().events.takeLast(5)}")
                }
                assertTrue(device.hasObject(By.pkg(context.packageName).text(title)))
                val done = device.wait(Until.findObject(By.pkg(context.packageName).text("Done")), 10_000)
                assertNotNull("Expected the app's alarm completion control", done)
                requireNotNull(done).click()
                assertTrue("Expected completion and foreground notification removal", waitUntil(20_000) {
                    FlexiblePlanner(storage) { LocalDate.now() }.entry(id).outcome == Outcome.DONE &&
                        manager.activeNotifications.none { it.id == RingingService.NOTIFICATION }
                })
                assertFalse("Handling an unlocked alarm must not lock the device", keyguard.isDeviceLocked)
            }
        }
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        do {
            if (condition()) return true
            SystemClock.sleep(250)
        } while (SystemClock.elapsedRealtime() < end)
        return false
    }
}
