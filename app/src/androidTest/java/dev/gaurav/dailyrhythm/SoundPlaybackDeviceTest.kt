package dev.gaurav.dailyrhythm

import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

/** Only run on a disposable emulator. The preview uses the actual alarm stream. */
@RunWith(AndroidJUnit4::class)
class SoundPlaybackDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @OptIn(ExperimentalTestApi::class)
    @Test fun previewAdvancesWithoutChangingSelectionAndDonePersistsBothDefaults() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("soundScenario") == "true")
        val store = Preferences(context)
        val old = listOf(SoundDefaults.ALARM, SoundDefaults.NOTIFICATION).associateWith(store::get)
        try {
            store.putAll(old.mapValues { null })
            runAndroidComposeUiTest<MainActivity> {
                fun press(label: String) {
                    val matcher = hasText(label) and hasClickAction()
                    waitUntil("find $label", 15_000) { onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
                    onNode(matcher).performScrollTo().performClick()
                }
                val settings = hasContentDescription("Settings")
                waitUntil("open settings", 15_000) { onAllNodes(settings).fetchSemanticsNodes().isNotEmpty() }
                onNode(settings).performClick()
                press("Alerts & sounds")
                press("Alarm music")
                onNodeWithContentDescription("Preview Daybreak").performScrollTo().performClick()
                val progress = SemanticsMatcher("playing beyond 0:00") { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                        it.text.matches(Regex("0:[01][0-9]")) && it.text != "0:00"
                    }
                }
                waitUntil("preview advances", 10_000) { onAllNodes(progress).fetchSemanticsNodes().isNotEmpty() }
                onNode(hasText("Skylight") and isSelected()).assertExists()
                onNodeWithText("Stop preview").performClick()
                onNodeWithContentDescription("Preview Daybreak").assertExists()
                press("Banyan")
                onNodeWithText("Done").performClick()
                press("Notification sound")
                press("Wren")
                onNodeWithText("Done").performClick()
                waitForIdle()
                val saved = SoundDefaults.forNew(Preferences(context), true)
                assertEquals(BuiltInAlarm.BANYAN.key, saved.sound)
                assertEquals(NotificationTone.WREN.key, saved.notificationTone)
            }
        } finally {
            store.putAll(old)
        }
    }

    @Test fun androidCanPlayEveryPackagedSoundIncludingTheSafetyCue() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("soundScenario") == "true")
        val clips: List<SoundClip> = BuiltInAlarm.entries + NotificationTone.entries
        for (clip in clips + null) {
            val player = MediaPlayer()
            try {
                if (clip is NotificationTone) {
                    player.setAudioAttributes(notificationAttributes())
                    player.setDataSource(context, clip.uri(context))
                } else {
                    context.resources.openRawResourceFd(clip?.resource ?: R.raw.alarm_fallback).use {
                        player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                    }
                }
                player.setVolume(0f, 0f)
                player.isLooping = clip is BuiltInAlarm
                player.prepare()
                val range = if (clip is BuiltInAlarm) 8000..16000 else 700..2000
                assertTrue("${clip?.title} duration ${player.duration}", player.duration in range)
                player.start()
                val deadline = SystemClock.elapsedRealtime() + 5000L
                while (player.currentPosition < 25 && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25)
                assertTrue("No playback position for ${clip?.title}", player.currentPosition >= 25)
            } finally {
                player.release()
            }
        }
    }

    @Test fun newNotificationChannelKeepsItsSoundAndSavingTwicePublishesOneCopy() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("soundScenario") == "true")
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val selected = NotificationTone.DEW
        val bridge = LiveReminders(context)
        val saved = bridge.savePlanned(PlanVersion(LocalDate.now(), "Drink water", time = LocalTime.of(10, 0)),
            GentleConfig(false, notificationTone = selected.key))
        val id = saved.id
        AndroidLivePlatform(context).ensure(id)
        val service = context.getSystemService(NotificationManager::class.java)
        val channel = service.getNotificationChannel(AndroidLivePlatform.channel(id))
        assertEquals(selected.uri(context), channel.sound)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION, channel.audioAttributes.usage)
        assertEquals("dew", LiveReminders(context).config(id).notificationTone)
        repeat(2) { selected.saveToNotifications(context) }
        val media = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = context.contentResolver.query(media,
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.IS_NOTIFICATION),
            "${MediaStore.Audio.Media.DISPLAY_NAME} = ?", arrayOf(selected.filename), null)!!.use { rows ->
            assertEquals(1, rows.count)
            assertTrue(rows.moveToFirst())
            assertEquals(1, rows.getInt(1))
            android.content.ContentUris.withAppendedId(media, rows.getLong(0))
        }
        val bytes = context.resources.openRawResource(selected.resource).use { it.readBytes() }
        assertArrayEquals(bytes, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertEquals(channel.sound, service.getNotificationChannel(channel.id).sound)
    }
}
