package dev.gaurav.dailyrhythm

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderJournalVisualTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun compactDarkJournalKeepsSaveReachableAndFindsMultilineEntry() {
        RuntimeEnvironment.setFontScale(1.5f)
        compose.activityRule.scenario.recreate()
        val title = "Water the balcony plants and check the soil"
        val text = "Moved the basil closer to the window.\nMint perked up too."
        val day = LocalDate.now()
        compose.runOnIdle {
            assertEquals(1.5f, compose.activity.resources.configuration.fontScale)
            FlexiblePlanner(Preferences(compose.activity)) { day }.create(PlanVersion(day, title))
        }
        click(title)
        click("Add entry")
        await(hasText("Add journal entry"))
        compose.checkLayout("Journal editor")
        val editor = await(hasTestTag("journal-entry-editor"))
        editor.performScrollTo().performTextReplacement(text)
        await(hasText("Save entry") and hasClickAction()).assertIsDisplayed().assertIsEnabled().performClick()
        await(hasTestTag("journal-entry-body") and hasText(text))
        click("Close")
        click("History")
        click("Journal")
        await(hasSetTextAction()).performTextReplacement("mint perked")
        await(hasText("1 entry"))
        compose.checkLayout("Journal search")
        click(title)
        await(hasTestTag("journal-entry-body") and hasText(text))
    }

    private fun click(text: String) {
        val node = await(hasText(text) and hasClickAction())
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1
        }
        return compose.onNode(matcher)
    }
}
