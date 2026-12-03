package dev.gaurav.dailyrhythm

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.LocalDate
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs each phase against the real target app and Keystore on a fresh emulator. */
@RunWith(AndroidJUnit4::class)
class AndroidCloudBackupDeviceTest {
    private val day = LocalDate.of(2026, 11, 21)
    private val savedTitle = "LocalTransport backup fixture"
    private val currentTitle = "Reminder entered after backup"
    private val checklist = listOf("Check the fixture")
    private val completed = Entry(Outcome.DONE, loggedAt = Instant.parse("2026-11-21T09:30:00Z"))

    @Test fun platformBackupRequiresPasswordAndReviewBeforeReplacingReminders() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val storage = Preferences(context)
        fun planner() = FlexiblePlanner(storage, includeLegacyRoutines = false) { day }
        val password = "fixture backup password".toCharArray()
        try {
            when (InstrumentationRegistry.getArguments().getString("backupStage")) {
                "source" -> {
                    assertFalse(AndroidCloudBackup.isEnabled(context))
                    val plan = planner()
                    assertTrue(plan.state.items.isEmpty())
                    val id = plan.create(PlanVersion(day, savedTitle, checklist = checklist))
                    plan.report(FlexiblePlanner.identity(id, day), completed)
                    LiveStore(storage).save(LiveState())
                    AndroidCloudBackup.enable(context, password)
                    assertTrue(AndroidCloudBackup.isEnabled(context))
                    val wrappedPassword = requireNotNull(AndroidCloudBackup.password(context))
                    try {
                        assertArrayEquals(password, wrappedPassword)
                    } finally {
                        wrappedPassword.fill('\u0000')
                    }
                }
                "target" -> {
                    assertFalse(AndroidCloudBackup.isEnabled(context))
                    assertFalse(AndroidCloudBackup.hasRecovery(context))
                    val plan = planner()
                    assertTrue(plan.state.items.isEmpty())
                    plan.create(PlanVersion(day, currentTitle))
                    LiveStore(storage).save(LiveState())
                }
                "verify" -> {
                    assertTrue("Backup Manager must stage an archive", AndroidCloudBackup.hasRecovery(context))
                    assertFalse("Platform restore must leave automatic backup off", AndroidCloudBackup.isEnabled(context))
                    assertNull(AndroidCloudBackup.password(context))
                    val before = storage.portableValues()
                    assertEquals(currentTitle, planner().state.items.values.single().at(day)?.title)

                    assertThrows(AEADBadTagException::class.java) {
                        AndroidCloudBackup.openRecovery(context, "incorrect fixture password".toCharArray())
                    }
                    assertEquals(before, storage.portableValues())
                    AndroidCloudBackup.openRecovery(context, password).use { opened ->
                        assertEquals(LocalBackup.Summary(reminders = 1, reports = 1, sounds = 0), opened.summary)
                        assertEquals(before, storage.portableValues())
                    }
                    assertEquals("Closing the review must keep local data", before, storage.portableValues())
                    assertTrue(AndroidCloudBackup.hasRecovery(context))

                    AndroidCloudBackup.openRecovery(context, password).use { it.restore(context) }
                    AndroidCloudBackup.discardRecovery(context)
                    val restored = planner()
                    val item = restored.state.items.values.single()
                    assertEquals(savedTitle, item.at(day)?.title)
                    assertEquals(checklist, item.at(day)?.checklist)
                    assertEquals(completed, restored.entry(FlexiblePlanner.identity(item.id, day)))
                    assertFalse(AndroidCloudBackup.hasRecovery(context))

                    AndroidCloudBackup.enable(context, password)
                    assertTrue(AndroidCloudBackup.isEnabled(context))
                    AndroidCloudBackup.disable(context)
                    assertFalse(AndroidCloudBackup.isEnabled(context))
                    assertNull(AndroidCloudBackup.password(context))
                }
                else -> error("Expected backupStage source, target, or verify")
            }
        } finally {
            password.fill('\u0000')
        }
    }
}
