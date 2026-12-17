package dev.gaurav.dailyrhythm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Looper
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SoundCollectionTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    @After fun cleanup() {
        ShadowMediaPlayer.resetStaticState()
    }

    @Test fun allPreviousSelectionsResolveToDistinctPackagedMusic() {
        val oldKeys = listOf("default", "builtin:morning", "builtin:digital", "builtin:chime",
            "builtin:daybreak", "builtin:steps", "builtin:toast", "builtin:departure", "builtin:platform",
            "builtin:clock_out", "builtin:starting_line", "builtin:moonlight")
        assertEquals(12, oldKeys.map { requireNotNull(BuiltInAlarm.find(it)).resource }.distinct().size)
        val sounds: List<SoundClip> = BuiltInAlarm.entries + NotificationTone.entries
        assertEquals(26, sounds.distinctBy { it.key }.size)
        assertEquals(26, sounds.distinctBy { it.resource }.size)
        val levels = app.resources.openRawResource(R.raw.sound_levels).bufferedReader().use { it.readLines() }
        assertEquals(sounds.size, levels.size)
        sounds.forEach { sound ->
            val id = app.resources.getResourceEntryName(sound.resource)
            assertTrue(sound.title, levels.single { it.startsWith("$id ") }.substringAfter(' ').matches(Regex("[0-9]{36}")))
            app.resources.openRawResource(sound.resource).use { stream ->
                val bytes = ByteArray(4)
                assertEquals(4, stream.read(bytes))
                assertEquals(if (sound is NotificationTone) "RIFF" else "OggS", bytes.decodeToString())
            }
        }
    }

    @Test fun soundSuggestionsFollowTheActivityAndAlertType() {
        fun expect(title: String, alarm: BuiltInAlarm, tone: NotificationTone, category: ReminderCategory? = null) {
            assertEquals(alarm, soundSuggestion(title, category, ReminderFormat.SIMPLE, true))
            assertEquals(tone, soundSuggestion(title, category, ReminderFormat.SIMPLE, false))
        }
        expect("Morning yoga", BuiltInAlarm.BANYAN, NotificationTone.PEBBLE)
        expect("Drink water", BuiltInAlarm.TIDE_POOL, NotificationTone.DEW)
        expect("Water the plants", BuiltInAlarm.ORCHARD, NotificationTone.WREN)
        expect("Leave work", BuiltInAlarm.GOLDEN_HOUR, NotificationTone.HUSH)
        expect("Gym", BuiltInAlarm.LIFT_OFF, NotificationTone.ORBIT)
        expect("Yoga", BuiltInAlarm.SIGNAL, NotificationTone.KNOCK, ReminderCategory.URGENT)
        assertNull(soundSuggestion("Pack the parcel", null, ReminderFormat.SIMPLE, true))
    }

    @Test fun notificationPreferencesSurviveRestartAndOldOrInvalidKeysUseAndroid() {
        val prefs = Preferences(app)
        val old = SoundDefaults.forNew(prefs, true)
        assertEquals(GentleConfig(true), old)
        prefs.putAll(mapOf(SoundDefaults.ALARM to "builtin:moonlight", SoundDefaults.NOTIFICATION to "dew"))
        val fresh = SoundDefaults.forNew(Preferences(app), true)
        assertEquals(GentleConfig(true, sound = "builtin:moonlight", notificationTone = "dew"), fresh)
        val encoded = LiveStore.encode(LiveState(configs = mapOf("one" to fresh)))
        assertEquals(fresh, LiveStore.decode(encoded).configs.getValue("one"))
        val unknown = encoded.replace("dew", "content://untrusted/notification")
        assertEquals(NotificationTone.SYSTEM, LiveStore.decode(unknown).configs.getValue("one").notificationTone)
        val v2 = encoded.replace(",\"notificationTone\":\"dew\"", "")
        assertFalse(v2.contains("notificationTone"))
        assertEquals(NotificationTone.SYSTEM, LiveStore.decode(v2).configs.getValue("one").notificationTone)
    }

    @Test fun onlyChannelCreationUsesTheNotificationChoiceAndNeverItsAlarmTrack() {
        val p = AndroidLivePlatform(app)
        val config = GentleConfig(true, sound = BuiltInAlarm.LIFT_OFF.key, notificationTone = "bloom")
        val live = LiveStore(Preferences(app))
        live.save(LiveState(configs = mapOf("wake" to config)))
        p.ensure("wake")
        val first = manager.getNotificationChannel(AndroidLivePlatform.channel("wake"))
        assertEquals("android.resource://dev.gaurav.dailyrhythm/raw/notice_bloom", first.sound.toString())
        assertEquals(AudioAttributes.USAGE_NOTIFICATION, first.audioAttributes.usage)
        assertEquals("Bloom", first.soundLabel(app))
        live.save(LiveState(configs = mapOf("wake" to config.copy(notificationTone = "knock"))))
        p.ensure("wake")
        assertEquals(first.sound, manager.getNotificationChannel(first.id).sound)
        assertEquals(1, manager.notificationChannels.size)
    }

    @Test fun aSelectedToneCannotOverrideASilentOrBlockedChannel() {
        val p = AndroidLivePlatform(app)
        val store = LiveStore(Preferences(app))
        val c = GentleConfig(true, notificationTone = "orbit")
        store.save(LiveState(configs = mapOf("old" to c, "new" to c)))
        manager.createNotificationChannel(NotificationChannel(AndroidLivePlatform.channel("old"), "Old",
            NotificationManager.IMPORTANCE_NONE).apply { setSound(null, null) })
        manager.createNotificationChannel(NotificationChannel(ReminderScheduler.CHANNEL, "Previous",
            NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) })
        p.ensure("old")
        p.ensure("new")
        val original = manager.getNotificationChannel(AndroidLivePlatform.channel("old"))
        assertEquals(NotificationManager.IMPORTANCE_NONE, original.importance)
        assertNull(original.sound)
        assertNull(manager.getNotificationChannel(AndroidLivePlatform.channel("new")).sound)
    }

    @Test fun previewSwitchesPlayersAndStreamsWithoutSelectingOrOverlappingSounds() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val players = mutableListOf<MediaPlayer>()
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(1300, 20) }
        ShadowMediaPlayer.setCreateListener { p, _ -> players += p }
        val issues = mutableListOf<String>()
        val preview = SoundPreview(app, issues::add)
        preview.use {
            preview.toggle(BuiltInAlarm.CAFE.key, false)
            shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS)
            assertTrue(players.single().isPlaying)
            assertEquals(AudioAttributes.USAGE_ALARM, audio.lastAudioFocusRequest.audioFocusRequest.audioAttributes.usage)
            preview.toggle("dew", true)
            assertEquals(ShadowMediaPlayer.State.END, shadowOf(players[0]).state)
            shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS)
            assertEquals(AudioAttributes.USAGE_NOTIFICATION, audio.lastAudioFocusRequest.audioFocusRequest.audioAttributes.usage)
            assertTrue(players[1].isPlaying)
            assertFalse(players[1].isLooping)
            assertEquals("dew", preview.playing)
            preview.toggle("dew", true)
            assertNull(preview.playing)
            assertEquals(ShadowMediaPlayer.State.END, shadowOf(players[1]).state)
            assertTrue(issues.toString(), issues.isEmpty())
            assertNull(Preferences(app).liveSnapshot())
        }
    }
}
