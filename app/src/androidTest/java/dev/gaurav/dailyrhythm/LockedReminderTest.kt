package dev.gaurav.dailyrhythm

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZonedDateTime

/** Run on a dedicated PIN-locked emulator with notification, exact-alarm and full-screen access. */
@RunWith(AndroidJUnit4::class)
class LockedReminderTest {
    @Test fun scheduledAlarmCanCompleteItsRoutineWithoutUnlocking() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        assertTrue("Configure a test PIN first", keyguard.isDeviceSecure)

        val storage = Preferences(context)
        val originalShowTitle = AlarmTitlePrivacy.showOnLockScreen(storage)
        try {
            exerciseLockedAlarm(context, device, keyguard, showTitle = false)
            exerciseLockedAlarm(context, device, keyguard, showTitle = true)
        } finally {
            AlarmTitlePrivacy.setShowOnLockScreen(storage, originalShowTitle)
        }
    }

    private fun exerciseLockedAlarm(
        context: Context,
        device: UiDevice,
        keyguard: KeyguardManager,
        showTitle: Boolean
    ) {
        val storage = Preferences(context)
        AlarmTitlePrivacy.setShowOnLockScreen(storage, showTitle)
        val bridge = LiveReminders(context)
        bridge.initialize()
        val due = ZonedDateTime.now().plusSeconds(45).withNano(0)
        val date = due.toLocalDate()
        val title = if (showTitle) "Named alarm fixture" else "Redacted alarm fixture"
        val checklistStep = "Sample checklist item"
        val category = ReminderCategory.FOCUS
        val publicTitle = "Daily Reminders alarm"
        val saved = bridge.savePlanned(PlanVersion(date, title, time = due.toLocalTime(),
            rule = RepeatRule(RepeatKind.ONCE, oneDate = date), category = category, checklist = listOf(checklistStep)),
            GentleConfig(enabled = true, precise = true, ringing = true, fullScreen = true), enableFirstAlert = true)
        assertNull(saved.warning)
        val id = FlexiblePlanner.identity(saved.id, date)
        assertTrue(bridge.state().pending.containsKey(id))

        device.sleep()
        assertTrue("The keyguard should be active before delivery", waitUntil(15_000) { keyguard.isDeviceLocked })
        val expectedTitle = if (showTitle) title else publicTitle
        val reminder = device.wait(Until.findObject(By.pkg(context.packageName).text(expectedTitle)), 150_000)
        if (reminder == null) {
            val mode = if (showTitle) "named" else "private"
            val window = recordAlarmWindow(context, device, "locked-$mode-title-timeout")
            val packagesWithTitle = runCatching {
                device.findObjects(By.text(expectedTitle)).map { it.applicationPackage }.distinct()
            }.getOrDefault(emptyList())
            fail("Expected the app's full-screen alarm in $mode mode. $window " +
                "Packages exposing expected text: $packagesWithTitle. " +
                "Recent events: ${bridge.state().events.takeLast(5)}")
        }
        assertFalse(device.hasObject(By.pkg(context.packageName).text(if (showTitle) publicTitle else title)))
        assertFalse(device.hasObject(By.pkg(context.packageName).text(category.label)))
        assertFalse(device.hasObject(By.pkg(context.packageName).text(checklistStep)))
        assertTrue("Showing the alarm must leave the device locked", keyguard.isDeviceLocked)

        val notification = context.getSystemService(NotificationManager::class.java).activeNotifications
            .firstOrNull { it.id == RingingService.NOTIFICATION }?.notification
        assertNotNull("The active alarm must have notification controls", notification)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification?.visibility)
        assertEquals(publicTitle, notification?.publicVersion?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString())

        val done = device.wait(Until.findObject(By.pkg(context.packageName).text("Done")), 10_000)
        assertNotNull(done)
        requireNotNull(done).click()
        assertTrue("The locked action should write the outcome and end the session", waitUntil(20_000) {
            FlexiblePlanner(storage) { LocalDate.now() }.entry(id).outcome in setOf(Outcome.DONE, Outcome.LATE) &&
                id !in bridge.state().active && RingingService.snapshot() == null
        })
        assertTrue("Completing the reminder must leave the device locked", keyguard.isDeviceLocked)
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

/** Preserve the synthetic fixture's accessibility view before instrumentation closes its windows. */
internal fun recordAlarmWindow(context: Context, device: UiDevice, label: String): String {
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    val power = context.getSystemService(PowerManager::class.java)
    val state = "Interactive=${power.isInteractive}, locked=${keyguard.isDeviceLocked}"
    val currentPackage = runCatching { device.currentPackageName }.getOrNull()
    val focus = runCatching {
        device.executeShellCommand("dumpsys window windows").lineSequence()
            .filter { "mCurrentFocus=" in it || "mFocusedApp=" in it }.joinToString { it.trim() }
    }.getOrDefault("unavailable")
    context.getExternalFilesDir(null)?.let { directory ->
        runCatching { device.dumpWindowHierarchy(File(directory, "$label.xml")) }
    }
    return "$state, currentPackage=$currentPackage, focus=$focus."
}
