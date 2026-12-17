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
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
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
        val edition = runCatching { Edition.read(storage) }.getOrDefault(Edition.ROOFTOPS)
        val blackAtNight = appearance.usesPureBlack(true, storage)
        // A launcher may change night mode without restarting the app.
        fun RemoteViews.tint(view: Int, method: String, value: (Boolean) -> Color) {
            if (appearance == Appearance.SYSTEM && Build.VERSION.SDK_INT >= 31) {
                setColorInt(view, method, value(false).toArgb(), value(true).toArgb())
            } else setInt(view, method, value(dark).toArgb())
        }
        fun RemoteViews.paint(view: Int, method: String, role: (ColorScheme) -> Color) {
            tint(view, method) { night -> role(edition.colors(night, blackAtNight)) }
        }
        val rows = runCatching {
            if (storage.planSnapshot() == null) emptyList()
            else {
                FlexiblePlanner(storage) { today }.agenda(today)
            }
        }
        val timeFormat = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
        val agenda = rows.getOrDefault(emptyList())
        val progress = agenda.progress(past = false)
        val pending = agenda.filter { it.state == HistoryState.UNLOGGED }
        val fullSummary = "${shortDate(today)} · ${progress.summary}"
        val scale = context.resources.configuration.fontScale.coerceAtLeast(1f)
        ids.forEach { widget ->
            val options = manager.getAppWidgetOptions(widget)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 150)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240)
            val layout = RemoteViews(context.packageName, R.layout.reminder_widget)
            layout.paint(R.id.widget_background, "setBackgroundColor") { it.background }
            layout.paint(R.id.widget_heading, "setTextColor") { it.onBackground }
            layout.paint(R.id.widget_header, "setTextColor") { it.onSurfaceVariant }
            layout.paint(R.id.widget_footer, "setTextColor") { it.onBackground }
            layout.paint(R.id.widget_add, "setColorFilter") { it.primary }
            val space = WidgetSpace(width, height, scale)
            val visible = pending.take(space.rowsFor(pending.size))
            val summary = when {
                rows.isFailure -> "Open app"
                (space.compact || space.summaryOnly) && agenda.isEmpty() -> "No plans"
                space.compact || space.summaryOnly -> "${progress.done} / ${progress.total}"
                progress.skipped > 0 -> progress.summary
                else -> fullSummary
            }
            layout.removeAllViews(R.id.widget_rule)
            val segments = progress.total.coerceAtMost(DayProgress.MAX_SEGMENTS)
            val filled = if (segments == 0) 0 else (progress.done.toLong() * segments / progress.total).toInt()
            layout.setViewVisibility(R.id.widget_rule, if (space.summaryOnly || segments == 0) View.GONE else View.VISIBLE)
            if (!space.summaryOnly) repeat(segments) { index ->
                val segment = RemoteViews(context.packageName, R.layout.widget_segment)
                segment.paint(R.id.widget_segment, "setColorFilter") {
                    if (index < filled) it.primary else it.outlineVariant
                }
                layout.addView(R.id.widget_rule, segment)
            }
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE)
            val add = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                .setAction(OPEN_CREATOR).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            layout.setTextViewTextSize(R.id.widget_heading, TypedValue.COMPLEX_UNIT_SP, if (space.compact) 18f else 25f)
            layout.setTextViewText(R.id.widget_header, summary)
            layout.setContentDescription(R.id.widget_open_today, if (rows.isFailure) "Open Daily Reminders" else fullSummary)
            layout.setOnClickPendingIntent(R.id.widget_open_today, open)
            layout.setOnClickPendingIntent(R.id.widget_add, add)
            layout.removeAllViews(R.id.widget_rows)
            visible.forEach { row ->
                val child = RemoteViews(context.packageName, R.layout.reminder_widget_row)
                child.paint(R.id.widget_title, "setTextColor") { it.onBackground }
                child.paint(R.id.widget_time, "setTextColor") { it.onSurfaceVariant }
                child.paint(R.id.widget_done, "setTextColor") { it.primary }
                child.setViewVisibility(R.id.widget_symbol, if (space.showSymbols) View.VISIBLE else View.GONE)
                if (space.showSymbols) {
                    val symbol = ReminderSymbol.forReminder(row.title, row.version.category,
                        row.version.kind == ItemKind.RITUAL, row.version.checklist.isNotEmpty())
                    child.setImageViewResource(R.id.widget_symbol, symbol.icon)
                    child.tint(R.id.widget_symbol, "setColorFilter") { night -> symbol.tint(edition.inks(night)) }
                }
                val time = row.time?.format(timeFormat) ?: "Anytime"
                child.setTextViewText(R.id.widget_title, row.title)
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
                    child.setTextViewText(R.id.widget_done, if (space.showSymbols) "✓  Done" else "✓")
                    child.setOnClickPendingIntent(R.id.widget_done,
                        PendingIntent.getBroadcast(context, 0, action, PendingIntent.FLAG_IMMUTABLE))
                }
                layout.addView(R.id.widget_rows, child)
            }
            val footer = when {
                visible.size == space.capacity -> null
                rows.isFailure -> "Open Daily Reminders"
                pending.isEmpty() && progress.skipped > 0 -> "${progress.skipped} skipped"
                space.compact && pending.isEmpty() -> "All done".takeIf { agenda.isNotEmpty() }
                space.compact && pending.size > visible.size -> "${pending.size - visible.size} more"
                pending.isEmpty() -> if (agenda.isEmpty()) "Nothing scheduled" else "All caught up"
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

/** Reserve insets, two header lines and the meter before assigning 48 dp touch targets.
 * Only show an overflow footer when at least one actionable reminder fits above it. */
private class WidgetSpace(width: Int, height: Int, scale: Float) {
    val compact = width < 220 * scale
    val showSymbols = width >= 266 * scale
    private val headerHeight = if (compact) 48 else 70
    private val rowHeight = maxOf(48, kotlin.math.ceil(42 * scale).toInt())
    val capacity = ((height - 24 - 8 - headerHeight * scale) / rowHeight).toInt().coerceIn(0, 8)
    val summaryOnly get() = capacity == 0

    fun rowsFor(pending: Int) = if (pending > capacity && capacity > 1) capacity - 1 else capacity
}
