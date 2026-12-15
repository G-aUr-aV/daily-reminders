package dev.gaurav.dailyrhythm

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DailyRemindersWidgetTest {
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
            Triple(Appearance.DARK, "#11121C", "#F4F2FF"),
            Triple(Appearance.PURE_BLACK, "#000000", "#F4F2FF"),
            Triple(Appearance.LIGHT, "#F7F7FC", "#202138")
        ).forEach { (appearance, background, text) ->
            appearance.save(storage)
            DailyRemindersWidget().onUpdate(app, manager, intArrayOf(id))
            val view = host.getViewFor(id)
            val surface = view.findViewById<View>(R.id.widget_background).background as GradientDrawable
            assertEquals(Color.parseColor(background), surface.color?.defaultColor)
            assertEquals(Color.parseColor(text), view.findViewById<TextView>(R.id.widget_heading).currentTextColor)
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
