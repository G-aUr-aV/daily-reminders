package dev.gaurav.dailyrhythm

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Each stage runs inside the installed target APK and uses that version's Room-backed planner. */
@RunWith(AndroidJUnit4::class)
class AgendaUpgradeTest {
    @Test fun savedAgendaSurvivesAnInPlaceUpdate() {
        val stage = InstrumentationRegistry.getArguments().getString("upgradeStage")
        assumeTrue(stage == "seed" || stage == "verify")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridge = LiveReminders(context)
        bridge.initialize()
        val planner = FlexiblePlanner(Preferences(context)) { LocalDate.now() }
        val title = "Morning reset"
        val steps = listOf("Open the curtains", "Water the plants")
        val loggedAt = Instant.parse("2026-01-01T09:30:00Z")
        val completion = Entry(Outcome.DONE, loggedAt = loggedAt)
        if (stage == "seed") {
            val day = LocalDate.now()
            // This test APK also runs inside 0.7.0. Use its persisted config shape instead
            // of linking against a newer Kotlin default-argument constructor.
            val config = LiveStore.decode("""{
                "schema":1,"cutover":true,"configs":{"seed":{"enabled":false,"precise":false,"sound":"builtin:chime"}},
                "pending":[],"active":[],"closed":{},"events":[]
            }""").configs.getValue("seed")
            val saved = bridge.createPlanned(PlanVersion(day, title, checklist = steps), config)
            planner.report(FlexiblePlanner.identity(saved.id, day), completion)
        }
        planner.refresh()
        val item = planner.state.items.values.single { it.versions.first().title == title }
        val version = item.versions.single()
        assertEquals(steps, version.checklist)
        assertEquals("builtin:chime", bridge.config(item.id).sound)
        val id = FlexiblePlanner.identity(item.id, version.from)
        assertEquals(completion, planner.entry(id))
        if (stage == "verify") {
            planner.report(id, Entry())
            assertEquals(Entry(), FlexiblePlanner(Preferences(context)) { LocalDate.now() }.entry(id))
        }
    }
}
