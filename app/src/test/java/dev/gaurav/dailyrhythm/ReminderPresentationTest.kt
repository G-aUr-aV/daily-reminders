package dev.gaurav.dailyrhythm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class ReminderPresentationTest {
    @Test fun aFormatDescribesExistingContentWithoutChangingIt() {
        val simple = PlanVersion(LocalDate.of(2026, 12, 16), "An evening routine")
        assertEquals(ReminderFormat.SIMPLE, ReminderFormat.from(null))
        assertEquals(ReminderFormat.SIMPLE, ReminderFormat.from(simple))
        assertEquals(ReminderFormat.CHECKLIST, ReminderFormat.from(simple.copy(checklist = listOf("Keys"))))
        assertEquals(ReminderFormat.READING,
            ReminderFormat.from(simple.copy(kind = ItemKind.RITUAL, content = listOf("One passage."))))
    }

    @Test fun aBlankExtraStepDoesNotRenameStepsWithSavedProgress() {
        val steps = listOf("  Picking up keys ", "Switch off the lights")
        assertEquals(steps, checklistValues(steps + " "))
        assertThrows(IllegalArgumentException::class.java) { checklistValues(steps + "Picking up keys") }
        assertThrows(IllegalArgumentException::class.java) { checklistValues(listOf(" ", "")) }
        assertThrows(IllegalArgumentException::class.java) { checklistValues(listOf("x".repeat(121))) }
        val limit = List(20) { "$it".padEnd(120, 'x') }
        assertEquals(limit, checklistValues(limit))
        assertThrows(IllegalArgumentException::class.java) { checklistValues(limit + "Extra") }
    }

    @Test fun explicitChoicesTakePriorityOverWholeWordTitleHints() {
        fun hint(title: String, category: ReminderCategory? = null, reading: Boolean = false, checklist: Boolean = false) =
            ReminderSymbol.forReminder(title, category, reading, checklist)
        assertEquals(ReminderSymbol.BOOK, hint("Book club", ReminderCategory.WORK, reading = true))
        assertEquals(ReminderSymbol.HEALTH, hint("Call", ReminderCategory.HEALTH))
        assertEquals(ReminderSymbol.CHECKLIST, hint("Water the plants", checklist = true))
        assertEquals(ReminderSymbol.PLANT, hint("WATER the plants!"))
        assertEquals(ReminderSymbol.REMINDER, hint("Recall information"))
        assertEquals(ReminderSymbol.REMINDER, hint("日記"))
    }
}
