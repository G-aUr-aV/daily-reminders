package dev.gaurav.dailyrhythm

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Check laid-out nodes, including content below the fold. Scroll viewports may clip along their own axis. */
internal fun ComposeTestRule.checkLayout(screen: String) {
    // Image decoding runs off the Compose test clock. Capture a settled illustration.
    waitUntil(timeoutMillis = 10_000) {
        onAllNodesWithTag(SCENE_LOADING, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
    }
    val nodes = onAllNodes(SemanticsMatcher("text or control") {
        SemanticsActions.GetTextLayoutResult in it.config || SemanticsActions.OnClick in it.config
    }, useUnmergedTree = true).fetchSemanticsNodes()
    runOnIdle {
        val labels = mutableListOf<Triple<SemanticsNode, Rect, String>>()
        val issues = mutableListOf<String>()
        for (node in nodes) {
            val parents = generateSequence(node.parent) { it.parent }.toList()
            val root = parents.lastOrNull() ?: continue
            if (parents.any { SemanticsProperties.EditableText in it.config } ||
                SemanticsProperties.EditableText in node.config) continue
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val text = layouts.firstOrNull()?.layoutInput?.text?.text
            val name = text ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "button"
            val pos = node.positionInRoot
            val size = node.size
            val box = Rect(pos.x, pos.y, pos.x + size.width, pos.y + size.height)
            if (size.width == 0 || size.height == 0) issues.add("empty $name $box")
            if ((box.left < -1 || box.right > root.size.width + 1) &&
                parents.none { SemanticsProperties.HorizontalScrollAxisRange in it.config }) issues.add("horizontal $name $box")
            if ((box.top < -1 || box.bottom > root.size.height + 1) &&
                parents.none { SemanticsProperties.VerticalScrollAxisRange in it.config }) issues.add("vertical $name $box")
            if (text.isNullOrBlank()) continue
            // TextLayoutResult.hasVisualOverflow can report subpixel rounding as overflow.
            for (layout in layouts) {
                val clipped = (0 until layout.lineCount).any { line ->
                    layout.getLineRight(line) - layout.getLineLeft(line) > layout.size.width + 1f ||
                        layout.getLineBottom(line) > layout.size.height + 1f || layout.isLineEllipsized(line)
                }
                if (clipped || layout.multiParagraph.didExceedMaxLines) issues.add("overflow $name $box")
            }
            for ((other, bounds, label) in labels) {
                if (root.root != other.root) continue
                val overlap = node.boundsInRoot.intersect(bounds)
                if (overlap.width > 1 && overlap.height > 1) issues.add("overlap $name / $label $overlap")
            }
            labels.add(Triple(node, node.boundsInRoot, name))
        }
        println("LAYOUT $screen ${nodes.size} nodes")
        org.junit.Assert.assertTrue("$screen\n${issues.joinToString("\n")}", issues.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h560dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class LayoutBoundsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun open(label: String) {
        compose.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
        compose.checkLayout(label)
    }

    private fun back() = compose.onNodeWithContentDescription("Back").performClick()

    @Test fun compactSettingsAndDialogs() {
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        compose.checkLayout("Today")
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.checkLayout("Settings")
        open("Appearance")
        back()
        open("Alerts & sounds")
        open("Default snooze")
        compose.onNodeWithText("Done").performClick()
        open("Android alarm permissions")
        compose.onNodeWithText("Done").performClick()
        back()
        open("Schedule & calendar")
        open("Usual office days")
        compose.onNodeWithText("Cancel").performClick()
        open("Calendar sync")
        compose.onNodeWithText("Close").performClick()
        back()
        open("Data & backup")
        open("Export encrypted file")
        compose.onNodeWithText("Cancel").performClick()
        open("Automatic encrypted backup")
    }

    @Test fun historySearchCanScrollAboveTheKeyboard() {
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        compose.runOnIdle {
            val today = java.time.LocalDate.now()
            val planner = FlexiblePlanner(Preferences(compose.activity)) { today }
            val id = planner.create(PlanVersion(today, "Morning walk"))
            planner.report(FlexiblePlanner.identity(id, today), Entry(Outcome.DONE))
        }
        compose.activityRule.scenario.recreate()
        compose.onNode(hasText("History") and hasClickAction()).performClick()
        compose.onNodeWithText("Search").performScrollTo().performClick()
        val field = compose.onNodeWithText("Search history")
        field.performScrollTo().performTextReplacement("missing")
        val root = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        compose.runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
                .setInsets(ime, Insets.of(0, 0, 0, 300)).setVisible(ime, true).build())
        }
        compose.checkLayout("History keyboard")
        field.performScrollTo().assertIsDisplayed()
        val bounds = field.fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("Search field must fit above keyboard $bounds",
            bounds.height >= 48f && bounds.bottom <= 260f)
    }

    @Test fun shortWindowKeepsDialogsAndEditorScrollable() {
        RuntimeEnvironment.setQualifiers("en-rUS-w560dp-h260dp-land-mdpi")
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        compose.onNode(hasText("Reminders") and hasClickAction()).performClick()
        compose.onNodeWithContentDescription("Add reminder").performClick()
        compose.checkLayout("Short editor")
        compose.onNodeWithText("Create reminder").performScrollTo().assertIsDisplayed()
        open("Type date and time")
        compose.onNodeWithText("Use schedule").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        open("Date and time")
        compose.onNodeWithText("Minute").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Set time").performScrollTo().assertIsDisplayed()
    }

    @Test fun longLoadErrorCanBeReadToTheEnd() {
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        val message = "Unable to load reminders. ".repeat(25) + "Check device storage."
        compose.runOnIdle {
            val activity = compose.activity
            activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent { AgendaTheme(dark = true) { LoadError(message) } }
            })
        }
        compose.checkLayout("Startup error")
        val text = compose.onNodeWithText(message)
        val height = text.fetchSemanticsNode().size.height
        org.junit.Assert.assertTrue(height > 560)
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, height.toFloat()) }
        val last = text.fetchSemanticsNode()
        org.junit.Assert.assertTrue(last.positionInRoot.y + last.size.height <= 560f)
    }

    @Test fun notificationPickerKeepsPlaySelectAndDoneAtDoubleTextSize() {
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        var choice = ""
        compose.runOnIdle {
            val activity = compose.activity
            activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent {
                    AgendaTheme(dark = true) {
                        PickBundledSound(false, NotificationTone.SYSTEM, NotificationTone.RENDEZVOUS,
                            dismiss = {}, save = { choice = it })
                    }
                }
            })
        }
        compose.onNodeWithContentDescription("Preview Rendezvous").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Rendezvous").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Hush").performScrollTo().assertIsDisplayed()
        compose.checkLayout("Sound picker at 320dp and 200% text")
        compose.onNodeWithText("Done").assertIsDisplayed().performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(NotificationTone.RENDEZVOUS.key, choice) }
    }

    @Test fun selectedAndSavedSoundNamesWrapBesideTheirControls() {
        RuntimeEnvironment.setFontScale(2f)
        compose.activityRule.scenario.recreate()
        val title = "Morning song with a long name for the weekday alarm.wav"
        compose.runOnIdle {
            val activity = compose.activity
            val id = java.util.UUID.randomUUID().toString()
            val file = java.io.File(PrivateSounds(activity).directory(), "$id.wav")
            activity.resources.openRawResource(R.raw.alarm_fallback).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            SoundLibrary(activity).register(id, title)
            val config = GentleConfig(true, ringing = true, sound = "private:$id", toneTitle = title)
            val bridge = LiveReminders(activity)
            activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent {
                    AgendaTheme(dark = true) {
                        AlarmSoundDialog(config, bridge, null, onImporting = {}, dismiss = {}, save = {})
                    }
                }
            })
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Saved sounds").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("My audio").performScrollTo().assertIsSelected()
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        compose.checkLayout("Selected sound")
        compose.onNodeWithText("Delete").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
    }
}
