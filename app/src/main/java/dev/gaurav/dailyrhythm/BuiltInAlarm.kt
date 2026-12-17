package dev.gaurav.dailyrhythm

import androidx.annotation.RawRes

internal enum class BuiltInAlarm(val key: String, val title: String, @RawRes val resource: Int) {
    SOFT_PULSE("default", "Soft pulse", R.raw.alarm_fallback),
    CHIME("builtin:chime", "Chime", R.raw.alarm_chime),
    MORNING("builtin:morning", "Morning bells", R.raw.alarm_morning),
    DIGITAL("builtin:digital", "Digital alarm", R.raw.alarm_digital),
    DAYBREAK("builtin:daybreak", "Daybreak", R.raw.alarm_daybreak),
    STEPS("builtin:steps", "First steps", R.raw.alarm_steps),
    TOAST("builtin:toast", "Toast", R.raw.alarm_toast),
    DEPARTURE("builtin:departure", "Departure", R.raw.alarm_departure),
    PLATFORM("builtin:platform", "Platform bell", R.raw.alarm_platform),
    CLOCK_OUT("builtin:clock_out", "Clock out", R.raw.alarm_clock_out),
    STARTING_LINE("builtin:starting_line", "Starting line", R.raw.alarm_starting_line),
    MOONLIGHT("builtin:moonlight", "Moonlight", R.raw.alarm_moonlight);

    companion object {
        fun find(key: String) = entries.firstOrNull { it.key == key }
    }
}
