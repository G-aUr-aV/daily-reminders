package dev.gaurav.dailyrhythm

import android.app.backup.BackupAgent
import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidCloudBackupTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.of(2026, 11, 21)
    private val password = "synthetic backup password".toCharArray()
    private val expected get() = File(app.filesDir, AndroidCloudBackup.archiveName)
    private val stagedArchive get() = File(app.noBackupFilesDir, AndroidCloudBackup.archiveName)

    @Test fun restoreCallbackStagesOnlyTheExpectedFileAndRequiresReviewBeforeReplacement() {
        val storage = Preferences(app)
        val original = FlexiblePlanner(storage, includeLegacyRoutines = false) { day }
        original.create(PlanVersion(day, "Reminder in backup", checklist = listOf("Review the fixture")))
        LiveStore(storage).save(LiveState())
        val archive = exportArchive()
        storage.putAll(mapOf(FlexiblePlanner.KEY to null, LiveStore.KEY to null))
        FlexiblePlanner(storage, includeLegacyRoutines = false) { day }
            .create(PlanVersion(day, "Reminder already on this device"))
        val before = storage.planSnapshot()
        val agent = backupAgent()

        val wrong = File(File(app.filesDir, "unrelated"), AndroidCloudBackup.archiveName)
        deliver(agent, archive, wrong)
        assertFalse("A different destination must not create a recovery", AndroidCloudBackup.hasRecovery(app))
        assertFalse("Unrecognized platform files must never be written into app storage", wrong.exists())
        assertEquals(before, storage.planSnapshot())

        deliver(agent, archive, expected)
        assertTrue(AndroidCloudBackup.hasRecovery(app))
        assertFalse("Platform restore must keep the archive outside the backed-up files path", expected.exists())
        assertArrayEquals(archive, stagedArchive.readBytes())
        assertEquals(before, storage.planSnapshot())
        assertThrows(AEADBadTagException::class.java) {
            AndroidCloudBackup.openRecovery(app, "incorrect backup password".toCharArray())
        }
        assertEquals(before, storage.planSnapshot())

        AndroidCloudBackup.openRecovery(app, password).use { staged ->
            assertEquals(1, staged.summary.reminders)
            assertEquals("Opening a review must not replace the local plan", before, storage.planSnapshot())
            staged.restore(app)
        }
        val restored = FlexiblePlanner(storage, includeLegacyRoutines = false) { day }.state.items.values.single().at(day)
        assertEquals("Reminder in backup", restored?.title)
        assertEquals(listOf("Review the fixture"), restored?.checklist)
    }

    @Test fun shortRestoreDoesNotReplaceAnExistingStagedArchive() {
        val storage = Preferences(app)
        FlexiblePlanner(storage, includeLegacyRoutines = false) { day }.create(PlanVersion(day, "Only on this device"))
        LiveStore(storage).save(LiveState())
        val before = storage.planSnapshot()
        val archive = exportArchive()
        val agent = backupAgent()
        deliver(agent, archive, expected)

        assertThrows(IOException::class.java) {
            deliver(agent, archive.copyOf(archive.size - 8), expected, declaredSize = archive.size.toLong())
        }
        assertArrayEquals(archive, stagedArchive.readBytes())
        assertEquals(before, storage.planSnapshot())
    }

    private fun exportArchive(): ByteArray = ByteArrayOutputStream().use { output ->
        LocalBackup.export(app, output, password, includeSounds = false)
        output.toByteArray()
    }

    private fun backupAgent() = ReminderBackupAgent().also { agent ->
        ReflectionHelpers.callInstanceMethod<Unit>(agent, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context::class.java, app))
    }

    private fun deliver(agent: ReminderBackupAgent, bytes: ByteArray, destination: File,
                        declaredSize: Long = bytes.size.toLong()) {
        val payload = File.createTempFile("platform-restore", ".payload", app.cacheDir)
        try {
            payload.writeBytes(bytes)
            ParcelFileDescriptor.open(payload, ParcelFileDescriptor.MODE_READ_ONLY).use { data ->
                agent.onRestoreFile(data, declaredSize, destination, BackupAgent.TYPE_FILE, 0L, 0L)
            }
        } finally {
            payload.delete()
        }
    }
}
