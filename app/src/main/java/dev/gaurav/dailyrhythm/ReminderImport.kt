package dev.gaurav.dailyrhythm

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Plan against the receiving device's day types. Source occurrence state is used only for eligibility. */
internal class ReminderImport(
    private val source: FlexState, private val completedLegacy: Set<String>,
    private val configs: Map<String, GentleConfig> = emptyMap()
) {
    data class Row(val item: PlanItem, val firstDay: LocalDate?, val moveToTomorrow: Boolean = false,
                   val alarm: GentleConfig? = null) {
        val version get() = firstDay?.let(item::at) ?: item.versions.first()
    }

    data class Skipped(val title: String, val reason: String)
    data class Preview(val rows: List<Row>, val skipped: List<Skipped>, val today: LocalDate)

    fun preview(local: FlexState, pickedAt: Instant, now: Instant, zone: ZoneId): Preview {
        val today = now.atZone(zone).toLocalDate()
        val earliest = maxOf(today, pickedAt.atZone(zone).toLocalDate())
        val cutoff = maxOf(pickedAt, now)
        val planner = FlexiblePlanner(object : KeyValue, PlanSnapshots {
            override fun get(key: String): String? = null
            override fun put(key: String, value: String?) { error("Read-only import preview") }
            override fun savePlan(plan: FlexState) { error("Read-only import preview") }
            override fun planSnapshot() = local
        }, persistMigration = false) { today }
        // A receiving calendar can have an office pattern change or a Leave day years ahead.
        val workDayBoundaries by lazy {
            (local.office.map { it.from } + local.officeChanges.keys.flatMap { date ->
                if (date == LocalDate.MAX) listOf(date) else listOf(date, date.plusDays(1))
            }).distinct().sorted()
        }
        val leaveDays by lazy {
            local.officeChanges.keys.filter { planner.dayType(it) == DayType.LEAVE }.sorted()
        }

        val skipped = mutableListOf<Skipped>()
        val rows = source.items.values.mapNotNull { item ->
            val id = importId(item.id)
            // Device URIs and private sound files are not portable in a schedule-only merge.
            val alarm = configs[item.id]?.takeIf {
                it.enabled && it.precise && it.ringing && BuiltInAlarm.find(it.sound) != null
            }?.copy(toneTitle = "")
            val start = maxOf(earliest, item.created)
            val initial = item.at(start)
            fun skip(reason: String): Row? {
                skipped += Skipped((initial ?: item.versions.minBy { it.from }).title, reason)
                return null
            }
            when {
                item.id in local.items || id in local.items -> return@mapNotNull skip("Already on this phone")
                item.id in source.deleted -> return@mapNotNull skip("Deleted in the backup")
                initial?.archived == true -> return@mapNotNull skip("Archived in the backup")
            }
            val day = if (initial != null && initial.rule.kind != RepeatKind.ONCE &&
                start == earliest && (initial.time == null || start.atTime(initial.time).atZone(zone).toInstant() <= cutoff)) {
                start.plusDays(1)
            } else start
            val versions = (listOfNotNull(item.at(day)?.copy(from = day)) + item.versions.filter { it.from > day })
                .sortedBy { it.from }.dropWhile { it.archived }.map { it.copy(gentleEnabled = false) }
            fun availableOnce(version: PlanVersion, date: LocalDate): Boolean =
                date >= version.from &&
                    (date > earliest || version.time?.let { date.atTime(it).atZone(zone).toInstant() > cutoff } == true) &&
                    !wasCompleted(item.id, date)

            val firstDate = versions.withIndex().firstNotNullOfOrNull { (index, version) ->
                if (version.archived) return@firstNotNullOfOrNull null
                val end = versions.getOrNull(index + 1)?.from
                when (version.rule.kind) {
                    RepeatKind.ONCE -> version.rule.oneDate?.takeIf { date ->
                        availableOnce(version, date) && (end == null || date < end)
                    }
                    RepeatKind.LEAVE -> leaveDays.firstOrNull { date ->
                        date >= version.from && (end == null || date < end)
                    }
                    RepeatKind.OFFICE, RepeatKind.HOME -> {
                        val starts = sequenceOf(version.from) +
                            workDayBoundaries.asSequence().filter { it > version.from }
                        starts.takeWhile { end == null || it < end }.firstNotNullOfOrNull { start ->
                            firstRecurringDay(version.rule, start, end, 6, planner)
                        }
                    }
                    // The 31st can skip one month. All other monthly patterns repeat at least as often.
                    RepeatKind.MONTHLY -> firstRecurringDay(version.rule, version.from, end, 61, planner)
                    else -> firstRecurringDay(version.rule, version.from, end, 6, planner)
                }
            }
            val onlyOneOff = versions.singleOrNull()?.takeIf { it.rule.kind == RepeatKind.ONCE }
            if (firstDate == null && onlyOneOff != null) {
                val originalDate = requireNotNull(onlyOneOff.rule.oneDate)
                if (wasCompleted(item.id, originalDate)) return@mapNotNull skip("Already completed")
                val tomorrow = earliest.plusDays(1)
                val moved = onlyOneOff.copy(from = tomorrow, rule = RepeatRule(RepeatKind.ONCE, oneDate = tomorrow))
                val needsMove = originalDate < earliest || onlyOneOff.time != null
                return@mapNotNull Row(item.copy(id = id, created = tomorrow, versions = listOf(moved)), tomorrow, needsMove,
                    alarm.takeIf { moved.time != null })
            }
            val importVersions = versions.map { version ->
                val date = version.rule.oneDate.takeIf { version.rule.kind == RepeatKind.ONCE }
                if (date != null && !availableOnce(version, date)) version.copy(archived = true) else version
            }.dropWhile { it.archived }
            val first = importVersions.firstOrNull() ?: return@mapNotNull skip("No active schedule")
            Row(item.copy(id = id, created = first.from, versions = importVersions), firstDate,
                alarm = alarm.takeIf { importVersions.any { version -> !version.archived && version.time != null } })
        }
        return Preview(rows.sortedWith(compareBy<Row> { it.firstDay == null }.thenBy { it.firstDay }
            .thenBy { it.version.time == null }.thenBy { it.version.time }.thenBy { it.version.title }),
            skipped.sortedBy { it.title }, today)
    }

    private fun firstRecurringDay(rule: RepeatRule, start: LocalDate, end: LocalDate?,
                                  searchDays: Long, planner: FlexiblePlanner): LocalDate? {
        val last = end?.minusDays(1) ?: LocalDate.MAX
        val maxOffset = minOf(searchDays, ChronoUnit.DAYS.between(start, last))
        return (0L..maxOffset).asSequence().map(start::plusDays).firstOrNull { date ->
            rule.matches(date, planner.office(date), planner.dayType(date))
        }
    }

    private fun wasCompleted(id: String, date: LocalDate): Boolean {
        val base = FlexiblePlanner.identity(id, date)
        // The base and its extras have independent outcomes. A modern report can mask legacy history.
        return when (source.reports[base]?.entry?.outcome) {
            Outcome.DONE, Outcome.LATE -> true
            null -> base in completedLegacy
            else -> false
        }
    }

    private fun importId(id: String): String = runCatching { UUID.fromString(id).toString() }
        .getOrElse { UUID.nameUUIDFromBytes("daily-reminders:import:$id".toByteArray()).toString() }
}
