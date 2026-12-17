package dev.gaurav.dailyrhythm

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DailyRemindersWidgetTest {
    @Test
    @Config(sdk = [26, 33], qualifiers = "en-rUS-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pendingNamesTakePriorityAndProgressMatchesTodayIncludingSkips() {
        val app: Application = RuntimeEnvironment.getApplication()
        val storage = Preferences(app)
        LiveReminders(app).initialize()
        val today = LocalDate.now()
        val planner = FlexiblePlanner(storage) { today }
        fun add(title: String, hour: Int): String {
            val item = planner.create(PlanVersion(today, title, time = LocalTime.of(hour, 0)))
            return FlexiblePlanner.identity(item, today)
        }
        planner.report(add("Morning walk", 7), Entry(Outcome.DONE, LocalTime.of(7, 0)))
        planner.report(add("Buy groceries", 8), Entry(Outcome.SKIPPED))
        add("Water the plants", 9)
        add("Call the studio", 10)
        add("Read the next chapter before bed", 21)
        val manager = AppWidgetManager.getInstance(app)
        val host = shadowOf(manager)
        val id = host.createWidget(DailyRemindersWidget::class.java, R.layout.reminder_widget)

        fun render(width: Int, height: Int, name: String): View {
            manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
            })
            DailyRemindersWidget().onUpdate(app, manager, intArrayOf(id))
            val view = host.getViewFor(id)
            fun exact(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
            view.measure(exact(width), exact(height))
            view.layout(0, 0, width, height)
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val file = File("build/reports/quiet-native/widget-${android.os.Build.VERSION.SDK_INT}-$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            image.recycle()
            val rows = view.findViewById<ViewGroup>(R.id.widget_rows)
            val panel = view.findViewById<ViewGroup>(R.id.widget_background)
            assertTrue("All rows fit in $name", rows.bottom <= panel.height - panel.paddingBottom)
            val rule = view.findViewById<ViewGroup>(R.id.widget_rule)
            assertEquals(if (rule.visibility == View.VISIBLE) 5 else 0, rule.childCount)
            assertTrue(view.findViewById<View>(R.id.widget_open_today).contentDescription.toString()
                .endsWith("1 of 5 completed · 1 skipped"))
            for (i in 0 until rows.childCount) {
                val row = rows.getChildAt(i)
                assertTrue("The action must fit in $name", row.findViewById<View>(R.id.widget_done).height >= 48)
            }
            return view
        }

        Appearance.DARK.save(storage)
        val short = render(240, 150, "one-row")
        assertEquals(1, short.findViewById<ViewGroup>(R.id.widget_rows).childCount)
        val title = short.findViewById<TextView>(R.id.widget_title)
        assertEquals("Water the plants", title.text)
        assertEquals("Short reminder names must fit", 0, title.layout.getEllipsisCount(0))
        assertEquals(View.VISIBLE, short.findViewById<View>(R.id.widget_rule).visibility)
        assertEquals(View.GONE, short.findViewById<View>(R.id.widget_footer).visibility)
        val normal = render(330, 250, "rooftops")
        assertEquals(3, normal.findViewById<ViewGroup>(R.id.widget_rows).childCount)
        assertEquals(View.VISIBLE, normal.findViewById<View>(R.id.widget_symbol).visibility)
        Edition.CHRISTMAS.save(storage)
        val winter = render(328, 200, "christmas")
        assertEquals("2 more · Open Today", winter.findViewById<TextView>(R.id.widget_footer).text)
        val compact = render(172, 118, "compact")
        assertEquals("1 / 5", compact.findViewById<TextView>(R.id.widget_header).text)
        assertEquals(View.GONE, compact.findViewById<View>(R.id.widget_rule).visibility)
        RuntimeEnvironment.setFontScale(2f)
        render(172, 118, "double-text")
    }

    @Test fun minimumWidgetUsesTheSummaryInsteadOfClippingTheLastAction() {
        val app: Application = RuntimeEnvironment.getApplication()
        val manager = AppWidgetManager.getInstance(app)
        val host = shadowOf(manager)
        val id = host.createWidget(DailyRemindersWidget::class.java, R.layout.reminder_widget)
        manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 172)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 118)
        })
        DailyRemindersWidget().onUpdate(app, manager, intArrayOf(id))
        val view = host.getViewFor(id)
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_footer).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_rule).visibility)
        assertEquals("No plans", view.findViewById<TextView>(R.id.widget_header).text)
        assertTrue(view.findViewById<View>(R.id.widget_add).performClick())
    }

    @Test fun refreshAppliesTheSelectedAppearance() {
        val app: Application = RuntimeEnvironment.getApplication()
        val manager = AppWidgetManager.getInstance(app)
        val host = shadowOf(manager)
        val id = host.createWidget(DailyRemindersWidget::class.java, R.layout.reminder_widget)
        val storage = Preferences(app)

        listOf(
            Triple(Appearance.DARK, "#111329", "#FAF8FF"),
            Triple(Appearance.PURE_BLACK, "#000000", "#FAF8FF"),
            Triple(Appearance.LIGHT, "#FFF8F3", "#30243D")
        ).forEach { (appearance, background, text) ->
            appearance.save(storage)
            DailyRemindersWidget().onUpdate(app, manager, intArrayOf(id))
            val view = host.getViewFor(id)
            val surface = view.findViewById<View>(R.id.widget_background).background as ColorDrawable
            assertEquals(Color.parseColor(background), surface.color)
            assertEquals(Color.parseColor(text), view.findViewById<TextView>(R.id.widget_heading).currentTextColor)
        }
    }

    @Test fun allThemesReachTheRemoteViewsAndNotificationAccent() {
        val app: Application = RuntimeEnvironment.getApplication()
        val manager = AppWidgetManager.getInstance(app)
        val host = shadowOf(manager)
        val id = host.createWidget(DailyRemindersWidget::class.java, R.layout.reminder_widget)
        val storage = Preferences(app)
        for (edition in Edition.entries) {
            edition.save(storage)
            for (mode in listOf(Appearance.LIGHT, Appearance.DARK, Appearance.PURE_BLACK)) {
                mode.save(storage)
                val colors = edition.colors(mode != Appearance.LIGHT, mode == Appearance.PURE_BLACK)
                DailyRemindersWidget().onUpdate(app, manager, intArrayOf(id))
                val root = host.getViewFor(id)
                val background = root.findViewById<View>(R.id.widget_background).background as ColorDrawable
                assertEquals(colors.background.toArgb(), background.color)
                assertEquals(colors.onBackground.toArgb(), root.findViewById<TextView>(R.id.widget_heading).currentTextColor)
                assertEquals(colors.onSurfaceVariant.toArgb(), root.findViewById<TextView>(R.id.widget_header).currentTextColor)
                assertEquals(colors.primary.toArgb(), app.notificationAccent())
            }
        }
    }

    @Test fun refreshKeepsOneRowAndItsButtonsOpenCreateAndCompleteTheReminder() {
        val app: Application = RuntimeEnvironment.getApplication()
        val today = LocalDate.now()
        val storage = Preferences(app)
        LiveReminders(app).initialize()
        FlexiblePlanner(storage) { today }.create(PlanVersion(today, "Water the plants"))
        val manager = AppWidgetManager.getInstance(app)
        val host = shadowOf(manager)
        val id = host.createWidget(DailyRemindersWidget::class.java, R.layout.reminder_widget)
        val widget = DailyRemindersWidget()
        fun refresh(): View {
            widget.onUpdate(app, manager, intArrayOf(id))
            return host.getViewFor(id)
        }

        refresh()
        val view = refresh()
        assertEquals(1, view.findViewById<ViewGroup>(R.id.widget_rows).childCount)
        view.findViewById<View>(R.id.widget_add).performClick()
        assertEquals(DailyRemindersWidget.OPEN_CREATOR, shadowOf(app).nextStartedActivity.action)
        view.findViewById<View>(R.id.widget_done).performClick()
        val action = shadowOf(app).broadcastIntents.last { it.component?.className == DailyRemindersWidget::class.java.name }
        widget.onReceive(app, action)
        widget.onReceive(app, action)
        val completed = refresh()
        assertEquals(0, completed.findViewById<ViewGroup>(R.id.widget_rows).childCount)
        assertEquals("All caught up", completed.findViewById<TextView>(R.id.widget_footer).text)
        assertTrue(completed.findViewById<TextView>(R.id.widget_header).text.endsWith("1 of 1 completed"))
    }

    @Test fun tappingTheWidgetRowOpensItsPendingOccurrenceAndShowsItsTime() {
        val app: Application = RuntimeEnvironment.getApplication()
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
        val today = LocalDate.now()
        LiveReminders(app).initialize()
        val planner = FlexiblePlanner(Preferences(app)) { today }
        val item = planner.create(PlanVersion(today, "Water the plants", time = LocalTime.of(14, 30)))
        val occurrence = FlexiblePlanner.identity(item, today)
        val manager = AppWidgetManager.getInstance(app)
        val host = shadowOf(manager)
        val id = host.createWidget(DailyRemindersWidget::class.java, R.layout.reminder_widget)
        DailyRemindersWidget().onUpdate(app, manager, intArrayOf(id))

        val view = host.getViewFor(id)
        assertEquals("14:30", view.findViewById<TextView>(R.id.widget_time).text)
        val openRow = view.findViewById<View>(R.id.widget_open_row)
        assertEquals("Water the plants, 14:30", openRow.contentDescription)
        assertTrue(openRow.performClick())
        val clicked = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, clicked.component?.className)
        assertEquals(occurrence, DailyRemindersWidget.validatedOpen(app, clicked))
        assertNull(DailyRemindersWidget.validatedOpen(app, Intent(clicked).setData(Uri.parse("dailyrhythm://open/invalid"))))

        planner.move(occurrence, today.plusDays(1), LocalTime.of(14, 30))
        assertNull(DailyRemindersWidget.validatedOpen(app, clicked))
    }
}
