package dev.gaurav.dailyrhythm

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class DailyRemindersWidget : AppWidgetProvider() {
    companion object {
        internal const val OPEN_CREATOR = "dev.gaurav.dailyrhythm.NEW_REMINDER"
        private const val OPEN_OCCURRENCE = "dev.gaurav.dailyrhythm.OPEN_WIDGET_OCCURRENCE"
        private const val MARK_DONE = "dev.gaurav.dailyrhythm.WIDGET_DONE"
        private const val ITEM = "item"

        internal fun validatedOpen(context: Context, intent: Intent): String? {
            if (intent.action != OPEN_OCCURRENCE) return null
            val uri = intent.data ?: return null
            if (uri.scheme != "dailyrhythm" || uri.authority != "widget" || uri.query != null || uri.fragment != null) return null
            val segments = uri.pathSegments
            if (segments.size != 2 || segments.first() != "occurrence") return null
            val id = segments.last()
            if (id.isBlank() || id.length > 255) return null
            return runCatching {
                val storage = Preferences(context)
                if (storage.planSnapshot() == null) return@runCatching null
                val today = LocalDate.now()
                FlexiblePlanner(storage, persistMigration = false) { today }.occurrences(today).firstOrNull { row ->
                    row.id == id && row.scheduled && row.state == HistoryState.UNLOGGED
                }?.id
            }.getOrNull()
        }

        internal fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, DailyRemindersWidget::class.java))
            if (ids.isNotEmpty()) Handler(Looper.getMainLooper()).post {
                runCatching { DailyRemindersWidget().onUpdate(app, manager, ids) }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == MARK_DONE) {
            val id = intent.getStringExtra(ITEM) ?: return
            if (intent.data?.authority != "widget" || intent.data?.lastPathSegment != id || id.length > 255) return
            runCatching {
                val today = LocalDate.now()
                val planner = FlexiblePlanner(Preferences(context), persistMigration = false) { today }
                val row = planner.occurrences(today).firstOrNull {
                    it.id == id && it.scheduled && it.state == HistoryState.UNLOGGED && it.version.kind == ItemKind.ROUTINE
                } ?: return@runCatching
                planner.report(row.id, Entry(Outcome.DONE, loggedAt = Instant.now()))
                runCatching { LiveReminders(context).sync() }
                CalendarSync.publishSoon(context)
            }
            refresh(context)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val today = LocalDate.now()
        val storage = Preferences(context)
        val appearance = runCatching { Appearance.read(storage) }.getOrDefault(Appearance.SYSTEM)
        val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = appearance.isDark(systemDark)
        val pureBlack = appearance.usesPureBlack(dark, storage)
        val palette = agendaColors(dark, pureBlack)
        val followSystem = appearance == Appearance.SYSTEM && storage.get(Appearance.AMOLED_KEY) != "true"
        val background = when {
            followSystem -> R.drawable.reminder_widget_background
            pureBlack -> R.drawable.reminder_widget_background_black
            dark -> R.drawable.reminder_widget_background_dark
            else -> R.drawable.reminder_widget_background_light
        }
        val rows = runCatching {
            if (storage.planSnapshot() == null) emptyList()
            else {
                val planner = FlexiblePlanner(storage) { today }
                planner.occurrences(today).filter { row ->
                    row.state != HistoryState.SKIPPED && row.visibleOnAgenda(planner.state.deleted[row.itemId])
                }
            }
        }
        val timeFormat = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
        ids.forEach { widget ->
            val options = manager.getAppWidgetOptions(widget)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 150)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240)
            val layout = RemoteViews(context.packageName, R.layout.reminder_widget)
            layout.setInt(R.id.widget_background, "setBackgroundResource", background)
            layout.applyColor(R.id.widget_heading, "setTextColor", R.color.widget_ink, palette.onBackground.toArgb(), followSystem)
            layout.applyColor(R.id.widget_header, "setTextColor", R.color.widget_muted, palette.onSurfaceVariant.toArgb(), followSystem)
            layout.applyColor(R.id.widget_footer, "setTextColor", R.color.widget_ink, palette.onBackground.toArgb(), followSystem)
            layout.applyColor(R.id.widget_add, "setColorFilter", R.color.widget_accent, palette.primary.toArgb(), followSystem)
            layout.applyColor(R.id.widget_rule, "setBackgroundColor", R.color.widget_divider, palette.outlineVariant.toArgb(), followSystem)
            val agenda = rows.getOrDefault(emptyList())
            val done = agenda.count { it.state == HistoryState.DONE || it.state == HistoryState.LATE }
            val pending = agenda.filter { it.state == HistoryState.UNLOGGED }
            // Reserve the 12 dp insets, divider and text lines before allocating touch targets.
            val scale = context.resources.configuration.fontScale.coerceAtLeast(1f)
            val compact = width < 220 * scale
            val headerHeight = if (compact) 48 else 70 // One count line or up to two dated lines
            val rowHeight = maxOf(48, kotlin.math.ceil(42 * scale).toInt())
            val fit = ((height - 24 - 7 - headerHeight * scale) / rowHeight).toInt().coerceIn(0, 8)
            val summaryOnly = fit == 0
            val fullSummary = "${shortDate(today)} · $done of ${agenda.size} completed"
            val summary = when {
                rows.isFailure -> "Open app"
                (compact || summaryOnly) && agenda.isEmpty() -> "No plans"
                compact || summaryOnly -> "$done / ${agenda.size}"
                else -> fullSummary
            }
            val visible = pending.take(if (pending.size > fit) (fit - 1).coerceAtLeast(0) else fit)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE)
            val add = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                .setAction(OPEN_CREATOR).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            layout.setTextViewTextSize(R.id.widget_heading, TypedValue.COMPLEX_UNIT_SP, if (compact) 18f else 25f)
            layout.setTextViewText(R.id.widget_header, summary)
            layout.setContentDescription(R.id.widget_open_today, if (rows.isFailure) "Open Daily Reminders" else fullSummary)
            layout.setViewVisibility(R.id.widget_rule, if (summaryOnly) View.GONE else View.VISIBLE)
            layout.setOnClickPendingIntent(R.id.widget_open_today, open)
            layout.setOnClickPendingIntent(R.id.widget_add, add)
            layout.removeAllViews(R.id.widget_rows)
            visible.forEach { row ->
                val child = RemoteViews(context.packageName, R.layout.reminder_widget_row)
                child.applyColor(R.id.widget_title, "setTextColor", R.color.widget_ink, palette.onBackground.toArgb(), followSystem)
                child.applyColor(R.id.widget_time, "setTextColor", R.color.widget_muted, palette.onSurfaceVariant.toArgb(), followSystem)
                child.applyColor(R.id.widget_done, "setTextColor", R.color.widget_accent, palette.primary.toArgb(), followSystem)
                val time = row.time?.format(timeFormat) ?: "Anytime"
                child.setTextViewText(R.id.widget_title, if (compact) "$time · ${row.title}" else row.title)
                child.setViewVisibility(R.id.widget_time, if (compact) View.GONE else View.VISIBLE)
                child.setTextViewText(R.id.widget_time, time)
                child.setContentDescription(R.id.widget_open_row, "${row.title}, $time")
                val openRow = Intent(context, MainActivity::class.java).setAction(OPEN_OCCURRENCE)
                    .setData(Uri.Builder().scheme("dailyrhythm").authority("widget")
                        .appendPath("occurrence").appendPath(row.id).build())
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                child.setOnClickPendingIntent(R.id.widget_open_row,
                    PendingIntent.getActivity(context, 0, openRow, PendingIntent.FLAG_IMMUTABLE))
                val routine = row.version.kind == ItemKind.ROUTINE
                child.setViewVisibility(R.id.widget_done, if (routine) View.VISIBLE else View.GONE)
                if (routine) {
                    val action = Intent(context, DailyRemindersWidget::class.java).setAction(MARK_DONE)
                        .setData(Uri.Builder().scheme("dailyrhythm").authority("widget").appendPath(row.id).build())
                        .putExtra(ITEM, row.id)
                    child.setContentDescription(R.id.widget_done, "Mark ${row.title} done")
                    child.setTextViewText(R.id.widget_done, if (width >= 240 * scale) "✓  Done" else "✓")
                    child.setOnClickPendingIntent(R.id.widget_done,
                        PendingIntent.getBroadcast(context, 0, action, PendingIntent.FLAG_IMMUTABLE))
                }
                layout.addView(R.id.widget_rows, child)
            }
            val footer = when {
                summaryOnly -> null
                rows.isFailure -> "Open Daily Reminders"
                compact && pending.isEmpty() -> "All done".takeIf { agenda.isNotEmpty() }
                compact && pending.size > visible.size -> if (visible.isEmpty()) "${pending.size} left" else "${pending.size - visible.size} more"
                pending.isEmpty() -> if (agenda.isEmpty()) "Nothing scheduled" else "All caught up"
                visible.isEmpty() -> "${pending.size} pending"
                pending.size > visible.size -> "${pending.size - visible.size} more · Open Today"
                else -> null
            }
            layout.setViewVisibility(R.id.widget_footer, if (footer == null) View.GONE else View.VISIBLE)
            layout.setTextViewText(R.id.widget_footer, footer.orEmpty())
            layout.setOnClickPendingIntent(R.id.widget_footer, open)
            manager.updateAppWidget(widget, layout)
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        onUpdate(context, manager, intArrayOf(id))
}

private fun RemoteViews.applyColor(viewId: Int, method: String, colorResource: Int, color: Int, followSystem: Boolean) {
    if (followSystem && Build.VERSION.SDK_INT >= 31) setColor(viewId, method, colorResource)
    else setInt(viewId, method, color)
}
