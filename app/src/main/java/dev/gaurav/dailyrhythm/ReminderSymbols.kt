package dev.gaurav.dailyrhythm

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A visual cue only. A title never changes scheduling, classification or stored data. */
internal enum class ReminderSymbol(@DrawableRes val icon: Int, val tint: (Inks) -> Color, words: String = "") {
    BOOK(R.drawable.ic_reminder_book_open, Inks::secondary, "read reading book study"),
    WALK(R.drawable.ic_reminder_footprints, Inks::primary, "walk walking jog run running"),
    PLANT(R.drawable.ic_reminder_sprout, Inks::success, "plants plant garden"),
    CALL(R.drawable.ic_reminder_phone, Inks::secondary, "call phone dial"),
    SEND(R.drawable.ic_reminder_send, Inks::contrast, "send submit"),
    SHOP(R.drawable.ic_reminder_shopping_basket, Inks::rose, "shop shopping groceries grocery buy"),
    HEALTH(R.drawable.ic_reminder_heart_pulse, Inks::success, "doctor checkup health"),
    MEDICINE(R.drawable.ic_reminder_pill, Inks::rose, "pill pills medicine medication vitamins"),
    WAKE(R.drawable.ic_reminder_sun, Inks::primary, "wake morning"),
    SLEEP(R.drawable.ic_reminder_moon, Inks::secondary, "sleep bedtime bed"),
    WORK(R.drawable.ic_reminder_briefcase_business, Inks::contrast, "work office meeting"),
    FOCUS(R.drawable.ic_reminder_focus, Inks::secondary, "focus meditate meditation"),
    WATER(R.drawable.ic_reminder_glass_water, Inks::contrast, "drink hydrate water"),
    BREAK(R.drawable.ic_reminder_coffee, Inks::primary, "break coffee tea"),
    MEAL(R.drawable.ic_reminder_utensils, Inks::rose, "breakfast lunch dinner meal eat cook"),
    MUSIC(R.drawable.ic_reminder_music, Inks::secondary, "music piano guitar"),
    SPORT(R.drawable.ic_reminder_dumbbell, Inks::success, "gym exercise workout fitness"),
    BIKE(R.drawable.ic_reminder_bike, Inks::contrast, "cycle bike"),
    MAIL(R.drawable.ic_reminder_mail, Inks::contrast, "email mail inbox"),
    CAKE(R.drawable.ic_reminder_cake, Inks::rose, "birthday anniversary"),
    HOLIDAY(R.drawable.ic_reminder_snowflake, Inks::contrast, "christmas snow winter"),
    BLOOM(R.drawable.ic_reminder_flower, Inks::rose, "flowers bloom"),
    TRAVEL(R.drawable.ic_reminder_sailboat, Inks::contrast, "travel holiday trip vacation"),
    BACKUP(R.drawable.ic_reminder_shield_check, Inks::success, "backup"),
    ALARM(R.drawable.ic_reminder_alarm_clock_check, Inks::primary, "alarm"),
    PERSONAL(R.drawable.ic_reminder_star, Inks::primary),
    URGENT(R.drawable.ic_reminder_circle_alert, Inks::rose),
    CHECKLIST(R.drawable.ic_reminder_list_todo, Inks::success),
    REMINDER(R.drawable.ic_reminder_bell, Inks::primary);

    private val terms = words.split(' ').filter(String::isNotEmpty)

    companion object {
        private val separators = Regex("[^a-z]+")
        fun forReminder(title: String, category: ReminderCategory?, reading: Boolean, checklist: Boolean): ReminderSymbol {
            if (reading) return BOOK
            if (category != null) return when (category) {
                ReminderCategory.WORK -> WORK
                ReminderCategory.HEALTH -> HEALTH
                ReminderCategory.PERSONAL -> PERSONAL
                ReminderCategory.FOCUS -> FOCUS
                ReminderCategory.URGENT -> URGENT
                ReminderCategory.WAKING_UP -> WAKE
                ReminderCategory.SLEEP -> SLEEP
            }
            if (checklist) return CHECKLIST
            val words = title.lowercase().split(separators).toSet()
            return entries.firstOrNull { symbol -> symbol.terms.any(words::contains) } ?: REMINDER
        }
    }
}

@Composable
internal fun ReminderEmblem(
    title: String, category: ReminderCategory?, reading: Boolean = false, checklist: Boolean = false,
    size: Dp = 42.dp
) {
    val symbol = remember(title, category, reading, checklist) {
        ReminderSymbol.forReminder(title, category, reading, checklist)
    }
    SymbolDisc(symbol.icon, symbol.tint(LocalEdition.current.inks(LocalNight.current)), size)
}

@Composable
internal fun SymbolDisc(@DrawableRes icon: Int, tint: Color, diameter: Dp = 42.dp) {
    Box(Modifier.size(diameter).background(tint.copy(alpha = if (LocalNight.current) .16f else .12f), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(diameter * .54f), tint = tint)
    }
}
