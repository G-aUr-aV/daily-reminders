package dev.gaurav.dailyrhythm

import androidx.annotation.RawRes

/** Stable keys travel in schedules and backups. Titles and recordings may change. */
internal interface SoundClip {
    val key: String
    val title: String
    val description: String
    @get:RawRes val resource: Int
}

internal enum class BuiltInAlarm(
    override val key: String, override val title: String, override val description: String,
    @RawRes override val resource: Int
) : SoundClip {
    SKYLIGHT("default", "Skylight", "Everyday · Warm piano", R.raw.alarm_skylight),
    DAYBREAK("builtin:daybreak", "Daybreak", "Wake up · Harp and piano", R.raw.alarm_daybreak),
    ORCHARD("builtin:orchard", "Orchard", "Fresh air · Birds and guitar", R.raw.alarm_orchard),
    CAFE("builtin:morning", "Café", "Breakfast · Nylon guitar", R.raw.alarm_cafe),
    FIRST_STEPS("builtin:steps", "First steps", "Walking · Marimba", R.raw.alarm_first_steps),
    BUTTERCUP("builtin:toast", "Buttercup", "Chores · Plucked strings", R.raw.alarm_buttercup),
    COAST_ROAD("builtin:departure", "Coast road", "Heading out · Steel guitar", R.raw.alarm_coast_road),
    LIFT_OFF("builtin:starting_line", "Lift off", "Workout · Dance beat", R.raw.alarm_lift_off),
    SIGNAL("builtin:digital", "Signal", "Deadlines · Synth pulse", R.raw.alarm_signal),
    LAST_CALL("builtin:platform", "Last call", "Appointments · Twin bells", R.raw.alarm_last_call),
    WIND_CHIMES("builtin:chime", "Wind chimes", "Focus · Bells and harp", R.raw.alarm_wind_chimes),
    BANYAN("builtin:banyan", "Banyan", "Meditation · Flute and handpan", R.raw.alarm_banyan),
    TIDE_POOL("builtin:tide_pool", "Tide pool", "Breathe · Surf and guitar", R.raw.alarm_tide_pool),
    GOLDEN_HOUR("builtin:clock_out", "Golden hour", "After work · Electric piano", R.raw.alarm_golden_hour),
    SNOW_GLOBE("builtin:snow_globe", "Snow globe", "Winter · Sleigh bell waltz", R.raw.alarm_snow_globe),
    MOONLIGHT("builtin:moonlight", "Moonlight", "Bedtime · Soft piano", R.raw.alarm_moonlight);

    companion object {
        fun find(key: String?) = entries.firstOrNull { it.key == key }
    }
}

internal enum class NotificationTone(
    override val key: String, override val title: String, override val description: String,
    @RawRes override val resource: Int
) : SoundClip {
    BLOOM("bloom", "Bloom", "Everyday · Harp flourish", R.raw.notice_bloom),
    DEW("dew", "Dewdrop", "Hydration · Water drops", R.raw.notice_dew),
    WREN("wren", "Wren", "Take a break · Birdsong", R.raw.notice_wren),
    BOOKMARK("bookmark", "Bookmark", "Reading · Page and piano", R.raw.notice_bookmark),
    BENTO("bento", "Bento", "Meals · Wooden taps", R.raw.notice_bento),
    ORBIT("orbit", "Orbit", "Movement · Synth lift", R.raw.notice_orbit),
    RENDEZVOUS("rendezvous", "Rendezvous", "Meetings · Two bells", R.raw.notice_rendezvous),
    KNOCK("knock", "Knock", "Time sensitive · Double tap", R.raw.notice_knock),
    PEBBLE("pebble", "Pebble", "A quiet pause · Handpan", R.raw.notice_pebble),
    HUSH("hush", "Hush", "Wind down · Soft harp", R.raw.notice_hush);

    companion object {
        const val SYSTEM = "system"
        fun find(key: String?) = entries.firstOrNull { it.key == key }
    }
}

internal object SoundDefaults {
    const val ALARM = "sound.new.alarm"
    const val NOTIFICATION = "sound.new.notification"

    fun forNew(storage: KeyValue, enabled: Boolean) = GentleConfig(
        enabled = enabled,
        sound = (BuiltInAlarm.find(storage.get(ALARM)) ?: BuiltInAlarm.SKYLIGHT).key,
        notificationTone = NotificationTone.find(storage.get(NOTIFICATION))?.key ?: NotificationTone.SYSTEM
    )
}

/** A local hint for the picker. It never changes an alert or its selected track. */
internal fun soundSuggestion(
    title: String, category: ReminderCategory?, format: ReminderFormat, ringing: Boolean
): SoundClip? {
    val symbol = ReminderSymbol.forReminder(title, category, format == ReminderFormat.READING,
        format == ReminderFormat.CHECKLIST)
    val pair = when {
        symbol == ReminderSymbol.URGENT -> BuiltInAlarm.SIGNAL to NotificationTone.KNOCK
        meditation.containsMatchIn(title) -> BuiltInAlarm.BANYAN to NotificationTone.PEBBLE
        breathing.containsMatchIn(title) -> BuiltInAlarm.TIDE_POOL to NotificationTone.PEBBLE
        evening.containsMatchIn(title) -> BuiltInAlarm.GOLDEN_HOUR to NotificationTone.HUSH
        else -> symbol.sounds() ?: return null
    }
    return if (ringing) pair.first else pair.second
}

private val meditation = Regex("""\b(meditate|meditation|mindfulness|yoga|pranayama)\b""", RegexOption.IGNORE_CASE)
private val breathing = Regex("""\b(breathe|breathing|breathwork)\b""", RegexOption.IGNORE_CASE)
private val evening = Regex("""\b(clock out|finish work|leave work|after work)\b""", RegexOption.IGNORE_CASE)

private fun ReminderSymbol.sounds() = when (this) {
    ReminderSymbol.BOOK, ReminderSymbol.FOCUS -> BuiltInAlarm.WIND_CHIMES to NotificationTone.BOOKMARK
    ReminderSymbol.WALK -> BuiltInAlarm.FIRST_STEPS to NotificationTone.ORBIT
    ReminderSymbol.SPORT, ReminderSymbol.BIKE -> BuiltInAlarm.LIFT_OFF to NotificationTone.ORBIT
    ReminderSymbol.MEAL -> BuiltInAlarm.CAFE to NotificationTone.BENTO
    ReminderSymbol.PLANT, ReminderSymbol.BREAK -> BuiltInAlarm.ORCHARD to NotificationTone.WREN
    ReminderSymbol.WATER -> BuiltInAlarm.TIDE_POOL to NotificationTone.DEW
    ReminderSymbol.HEALTH -> BuiltInAlarm.BANYAN to NotificationTone.PEBBLE
    ReminderSymbol.SLEEP -> BuiltInAlarm.MOONLIGHT to NotificationTone.HUSH
    ReminderSymbol.WAKE -> BuiltInAlarm.DAYBREAK to NotificationTone.BLOOM
    ReminderSymbol.WORK, ReminderSymbol.CALL, ReminderSymbol.MAIL -> BuiltInAlarm.LAST_CALL to NotificationTone.RENDEZVOUS
    ReminderSymbol.MEDICINE, ReminderSymbol.SEND -> BuiltInAlarm.SIGNAL to NotificationTone.KNOCK
    ReminderSymbol.TRAVEL -> BuiltInAlarm.COAST_ROAD to NotificationTone.RENDEZVOUS
    ReminderSymbol.HOLIDAY -> BuiltInAlarm.SNOW_GLOBE to NotificationTone.BLOOM
    ReminderSymbol.CHECKLIST, ReminderSymbol.SHOP -> BuiltInAlarm.BUTTERCUP to NotificationTone.BENTO
    else -> null
}
