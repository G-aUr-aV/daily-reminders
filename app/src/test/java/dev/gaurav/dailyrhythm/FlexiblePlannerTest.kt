package dev.gaurav.dailyrhythm

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class FlexiblePlannerTest {
    private class Memory : KeyValue {
        val data = mutableMapOf<String,String>()
        var fail = false
        override fun get(key: String) = data[key]
        override fun put(key: String, value: String?) { check(!fail); if (value == null) data.remove(key) else data[key] = value }
    }
    private val monday = LocalDate.of(2026,11,9)
    private var day = monday
    private val kv = Memory()
    private fun planner() = FlexiblePlanner(kv) { day }
    private fun id(item: String, date: LocalDate = day) = FlexiblePlanner.identity(item,date)
    private fun item(p: FlexiblePlanner, item: String, date: LocalDate = day) = p.occurrences(date).single { it.id == id(item,date) }
    private fun custom(p: FlexiblePlanner, rule: RepeatRule, title: String = "Custom", time: LocalTime? = null) = p.create(PlanVersion(day,title,time=time,rule=rule))

    @Test fun migrationKeepsEveryExistingPreferenceUntouchedAndAddsOneValue() {
        val old = RhythmStore(kv)
        old.remindersEnabled=true
        old.setSchedule("wake",Schedule(LocalTime.of(6,13),false))
        old.setEntry(monday.minusDays(2),"wake",Entry(Outcome.LATE,LocalTime.of(6,30)))
        old.setEntry(monday,"depart",Entry(Outcome.DONE,LocalTime.of(7,28)))
        old.setRounds(monday,2)
        kv.put("alarm_v2.pack","existing-token-and-trigger")
        val before=kv.data.toMap(); val p=planner()
        assertEquals(before,kv.data.filterKeys { it!=FlexiblePlanner.KEY })
        assertEquals(LocalTime.of(6,13),item(p,"wake").time)
        assertFalse(item(p,"wake").version.gentleEnabled)
        assertEquals(Entry(Outcome.LATE,LocalTime.of(6,30)),p.entry(id("wake",monday.minusDays(2))))
        assertEquals(HistoryState.DONE,item(p,"depart").state)
        assertEquals(2,p.ritual(id(FlexiblePlanner.AFFIRMATIONS)).rounds)
        assertTrue(old.remindersEnabled)
        assertEquals("existing-token-and-trigger",kv.get("alarm_v2.pack"))
    }
    @Test fun migrationIsIdempotentAcrossRestartAndDateRollover() {
        val p=planner(); val before=kv.data.toMap(); day=day.plusDays(1)
        val reloaded=planner()
        assertEquals(monday,reloaded.state.migratedOn)
        assertEquals(before,kv.data)
        assertEquals(p.state,reloaded.state)
    }
    @Test fun officeStartsMondayWednesdayFridayAndPersonalItemsStayIndependent() {
        val p=planner()
        assertTrue(p.office(monday)); assertFalse(p.office(monday.plusDays(1))); assertTrue(p.office(monday.plusDays(2)))
        for (name in listOf("pack","depart","shuttle")) assertFalse(item(p,name,monday.plusDays(1)).scheduled)
        for (name in listOf("wake","exercise","bed",FlexiblePlanner.AFFIRMATIONS)) assertTrue(item(p,name,monday.plusDays(1)).scheduled)
    }
    @Test fun leaveWednesdayOnlyRemovesLinkedRoutinesAndFollowingWednesdayUnchanged() {
        val p=planner(); val wed=monday.plusDays(2)
        val preview=p.previewOffice(wed,OfficeChoice.OFF,"Leave")
        assertEquals(3,preview.removed.size); assertTrue(preview.added.isEmpty())
        p.changeOffice(wed,wed,OfficeChoice.OFF,"Leave")
        assertFalse(item(p,"pack",wed).scheduled); assertTrue(item(p,"exercise",wed).scheduled)
        assertTrue(item(p,FlexiblePlanner.AFFIRMATIONS,wed).scheduled)
        assertTrue(item(p,"pack",wed.plusWeeks(1)).scheduled)
    }
    @Test fun extraOfficeTuesdayAddsEachLinkedItemOnceEvenIfAppliedTwice() {
        val p=planner(); val tue=monday.plusDays(1)
        repeat(2) { p.changeOffice(tue,tue,OfficeChoice.ON) }
        assertEquals(3,p.occurrences(tue).count { it.scheduled && it.itemId in setOf("pack","depart","shuttle") })
        assertFalse(p.office(tue.plusWeeks(1)))
    }
    @Test fun skipPackingDoesNotSkipDepartureAndUndoRestoresOnlyPacking() {
        val p=planner(); p.skip(id("pack"),"No bag")
        assertEquals(HistoryState.SKIPPED,item(p,"pack").state); assertTrue(item(p,"depart").scheduled)
        p.undoItem(id("pack")); assertEquals(HistoryState.UNLOGGED,item(p,"pack").state)
    }
    @Test fun groupChangePreservesIndividualDoneAndExplicitSkipWithPreview() {
        val p=planner(); p.report(id("depart"),Entry(Outcome.DONE,LocalTime.of(7,25))); p.skip(id("pack"),"Already packed")
        val preview=p.previewOffice(day,OfficeChoice.OFF)
        assertTrue(preview.existingExceptions.any { it.contains("Start packing") })
        assertEquals(2,preview.preservedReports.size)
        p.changeOffice(day,day,OfficeChoice.OFF)
        assertEquals(HistoryState.DONE,item(p,"depart").state); assertEquals(HistoryState.SKIPPED,item(p,"pack").state)
        assertFalse(item(p,"shuttle").scheduled)
    }
    @Test fun officeRangeUndoRestoresThePredecessorForThatDateOnly() {
        val p=planner(); p.changeOffice(day,day.plusDays(2),OfficeChoice.OFF,"Holiday")
        p.changeOffice(day,day,OfficeChoice.ON); p.undoOffice(day)
        assertFalse(p.office(day)); assertFalse(p.office(day.plusDays(2)))
        p.undoOffice(day); assertTrue(p.office(day)); assertFalse(p.office(day.plusDays(2)))
    }
    @Test fun itemExtraWinsOnHolidayAndDoesNotAlterTheNormalOfficeRule() {
        val p=planner(); p.changeOffice(day,day,OfficeChoice.OFF)
        val extra=p.addExtra("pack",day,LocalTime.of(9,0))
        val rows=p.occurrences(day)
        assertFalse(item(p,"pack").scheduled); assertTrue(rows.single { it.id==extra }.scheduled)
        assertEquals(1,rows.count { it.itemId=="pack" && it.scheduled })
    }
    @Test fun oneOffIsAllowedOnHolidayAndDoesNotRepeat() {
        val p=planner(); p.changeOffice(day,day,OfficeChoice.OFF)
        val custom=custom(p,RepeatRule(RepeatKind.ONCE,oneDate=day))
        assertTrue(item(p,custom).scheduled); assertFalse(item(p,custom,day.plusDays(1)).scheduled)
    }
    @Test fun monthlyPolicyIsRequiredFor29Through31() {
        for (n in 29..31) assertThrows(IllegalArgumentException::class.java) { RepeatRule(RepeatKind.MONTHLY,monthDays=setOf(n)) }
    }
    @Test fun februarySkipAndMonthEndPoliciesAreExplicit() {
        val skip=RepeatRule(RepeatKind.MONTHLY,monthDays=setOf(31),missing=MissingDate.SKIP)
        val end=skip.copy(missing=MissingDate.MONTH_END)
        assertTrue(skip.monthDates(YearMonth.of(2027,2)).isEmpty())
        assertEquals(setOf(LocalDate.of(2027,2,28)),end.monthDates(YearMonth.of(2027,2)))
    }
    @Test fun monthlyMultipleDatesAndLastDayDeduplicateInLeapFebruary() {
        val r=RepeatRule(RepeatKind.MONTHLY,monthDays=setOf(1,29,30,31),lastDay=true,missing=MissingDate.MONTH_END)
        assertEquals(setOf(LocalDate.of(2028,2,1),LocalDate.of(2028,2,29)),r.monthDates(YearMonth.of(2028,2)))
    }
    @Test fun monthLengthsAndCenturyLeapRulesDoNotInventDates() {
        val r=RepeatRule(RepeatKind.MONTHLY,monthDays=setOf(29),missing=MissingDate.SKIP)
        assertEquals(emptySet<LocalDate>(),r.monthDates(YearMonth.of(2100,2)))
        assertEquals(setOf(LocalDate.of(2000,2,29)),r.monthDates(YearMonth.of(2000,2)))
        assertEquals(setOf(LocalDate.of(2026,4,30)),r.copy(monthDays=setOf(31),missing=MissingDate.MONTH_END).monthDates(YearMonth.of(2026,4)))
    }
    @Test fun selectedWeekdaysAndNextThreeUseCalendarNotCompletionDate() {
        val p=planner(); val custom=custom(p,RepeatRule(RepeatKind.WEEKDAYS,weekdays=setOf(DayOfWeek.TUESDAY,DayOfWeek.THURSDAY)))
        assertEquals(listOf(monday.plusDays(1),monday.plusDays(3),monday.plusDays(8)),p.nextDates(custom))
        p.report(id(custom,monday.plusDays(1)),Entry(Outcome.DONE))
        assertEquals(listOf(monday.plusDays(1),monday.plusDays(3),monday.plusDays(8)),p.nextDates(custom))
    }
    @Test fun futurePatternChangeDoesNotRewritePriorRuleTitleOrReport() {
        val p=planner(); val custom=custom(p,RepeatRule(RepeatKind.DAILY),"Original")
        p.report(id(custom),Entry(Outcome.DONE,LocalTime.NOON)); day=day.plusDays(1)
        val version=p.state.items.getValue(custom).at(day)!!
        p.edit(custom,version.copy(from=day,title="New",rule=RepeatRule(RepeatKind.WEEKDAYS,weekdays=setOf(DayOfWeek.FRIDAY))))
        assertEquals("Original",item(p,custom,monday).title); assertEquals(HistoryState.DONE,item(p,custom,monday).state)
        assertTrue(item(p,custom,monday).scheduled); assertFalse(item(p,custom,day).scheduled)
    }
    @Test fun officeNormalPatternEditIsEffectiveForwardOnly() {
        val p=planner(); day=day.plusDays(2); p.editOffice(setOf(DayOfWeek.TUESDAY))
        assertTrue(p.office(monday)); assertFalse(p.office(day)); assertTrue(p.office(monday.plusWeeks(1).plusDays(1)))
    }
    @Test fun doneUsesTheEndOfTheDurationUnlessAnActualTimeIsProvided() {
        val p = planner()
        val zone = ZoneId.of("Asia/Kolkata")
        val wake = id("wake")
        val due = day.atTime(6, 15).atZone(zone).toInstant()
        fun mark(at: Instant, actual: LocalTime? = null) = p.report(wake, Entry(Outcome.DONE, actual, at), zone)
        assertEquals(Outcome.DONE, mark(due.minusSeconds(60)).outcome)
        assertEquals(Outcome.DONE, mark(due).outcome)
        val late = mark(due.plusSeconds(1))
        assertEquals(Entry(Outcome.LATE, loggedAt = due.plusSeconds(1)), late)
        assertEquals(late, planner().entry(wake))
        assertEquals(Outcome.DONE, mark(due.plusSeconds(1), LocalTime.of(6, 0)).outcome)
        assertEquals(Outcome.LATE, mark(due, LocalTime.of(6, 16)).outcome)
        p.report(wake, Entry())
        assertEquals(Entry(), planner().entry(wake))
    }

    @Test fun customDurationWorksWithoutCalendarSharingAndDoesNotReclassifySavedReports() {
        val p = planner()
        val version = PlanVersion(day, "Read", kind = ItemKind.RITUAL, time = LocalTime.NOON,
            durationMinutes = 30, content = listOf("One line\nAnother line", "Second passage"))
        val item = p.create(version)
        val reading = id(item)
        val end = day.atTime(12, 30).toInstant(ZoneOffset.UTC)
        p.setCalendarSharing(item, false, end.minusSeconds(3600))
        p.setRounds(reading, 1)
        assertEquals(version.content, planner().ritual(reading).lines)
        assertEquals(Outcome.DONE, p.report(reading, Entry(Outcome.DONE, loggedAt = end), ZoneOffset.UTC).outcome)
        p.edit(item, version.copy(durationMinutes = 5))
        assertEquals(Outcome.DONE, planner().entry(reading).outcome)
        assertEquals(Outcome.LATE, p.report(reading, Entry(Outcome.DONE, loggedAt = end), ZoneOffset.UTC).outcome)
    }

    @Test fun doneRespectsMovesAnytimeExtrasAndMidnight() {
        val p = planner()
        val wake = id("wake")
        val tomorrow = day.plusDays(1)
        fun mark(id: String, date: LocalDate, time: LocalTime) = p.report(id,
            Entry(Outcome.DONE, loggedAt = date.atTime(time).toInstant(ZoneOffset.UTC)), ZoneOffset.UTC).outcome
        p.move(wake, tomorrow, LocalTime.NOON)
        assertEquals(Outcome.DONE, mark(wake, tomorrow, LocalTime.of(11, 0)))
        assertEquals(Outcome.DONE, mark(wake, tomorrow, LocalTime.of(12, 15)))
        assertEquals(Outcome.LATE, mark(wake, tomorrow, LocalTime.of(12, 16)))
        p.move(wake, tomorrow, null)
        assertEquals(Outcome.DONE, mark(wake, tomorrow, LocalTime.of(23, 0)))
        assertEquals(Outcome.DONE, mark(id("exercise"), tomorrow, LocalTime.MIDNIGHT))
        val extra = p.addExtra("wake", day, LocalTime.of(23, 59))
        assertEquals(Outcome.DONE, mark(extra, tomorrow, LocalTime.of(0, 14)))
        assertEquals(Outcome.LATE, mark(extra, tomorrow, LocalTime.of(0, 15)))
    }

    @Test fun moveRetainsIdentityAndReportButSuppressesOriginalAndDoesNotDoubleCount() {
        val p=planner(); val old=id("pack"); p.report(old,Entry(Outcome.DONE,LocalTime.of(8,0)))
        p.move(old,day.plusDays(1),LocalTime.of(8,0))
        assertEquals(HistoryState.NOT_SCHEDULED,item(p,"pack").state)
        val moved=p.occurrences(day.plusDays(1)).single { it.id==old }
        assertTrue(moved.scheduled); assertEquals(HistoryState.LATE,moved.state); assertEquals(LocalTime.of(8,0),moved.actual)
        assertEquals(1,(p.occurrences(day)+p.occurrences(day.plusDays(1))).count { it.id==old && it.state==HistoryState.LATE })
    }
    @Test fun moveToAnytimeDoesNotFallBackToOldTime() {
        val p=planner(); p.move(id("pack"),day.plusDays(1),null)
        assertNull(p.occurrences(day.plusDays(1)).single { it.id==id("pack") }.time)
    }
    @Test fun undoRestoresSkipPredecessorNotTheNormalRule() {
        val p=planner(); p.skip(id("pack"),"Reason"); p.move(id("pack"),day.plusDays(1),LocalTime.NOON)
        p.undoItem(id("pack")); assertEquals(HistoryState.SKIPPED,item(p,"pack").state)
        p.undoItem(id("pack")); assertEquals(HistoryState.UNLOGGED,item(p,"pack").state)
    }
    @Test fun skipMovedOccurrenceStaysAtMovedDateAndUndoKeepsTheMove() {
        val p=planner(); val original=id("pack"); p.move(original,day.plusDays(1),LocalTime.NOON); p.skip(original)
        assertEquals(HistoryState.NOT_SCHEDULED,item(p,"pack").state)
        assertEquals(HistoryState.SKIPPED,p.occurrences(day.plusDays(1)).single { it.id==original }.state)
        p.undoItem(original); assertTrue(p.occurrences(day.plusDays(1)).single { it.id==original }.scheduled)
    }
    @Test fun archiveNeverDeletesPastHistory() {
        val p=planner(); p.report(id("pack"),Entry(Outcome.LATE,LocalTime.of(7,16))); day=day.plusDays(1); p.archive("pack")
        assertEquals(HistoryState.LATE,item(p,"pack",monday).state); assertFalse(item(p,"pack",monday.plusDays(2)).scheduled)
        assertEquals(Entry(Outcome.LATE,LocalTime.of(7,16)),planner().entry(id("pack",monday)))
    }
    @Test fun movedOneOffArchivesOnCompletionAndKeepsItsJournalWhenReopened() {
        val planner = planner()
        val reminder = planner.create(PlanVersion(day, "Pack order", rule = RepeatRule(RepeatKind.ONCE, oneDate = day),
            checklist = listOf("Print label", "Seal box"), category = ReminderCategory.WAKING_UP))
        val occurrence = id(reminder)
        val saved = day.atTime(9, 0).toInstant(ZoneOffset.UTC)
        planner.saveJournalEntry(occurrence, "Reused the old carton", saved)
        planner.move(occurrence, day.plusDays(1), LocalTime.NOON)
        day = day.plusDays(1)
        planner.setStep(occurrence, "Print label", true, saved)
        assertFalse(planner.isArchived(reminder, day))
        assertTrue(planner.setStep(occurrence, "Seal box", true, saved))

        val reopened = planner()
        assertTrue(reopened.isArchived(reminder, day))
        val row = reopened.occurrences(day).single { it.id == occurrence }
        assertFalse(row.scheduled)
        assertTrue(row.visibleOnAgenda(null))
        assertEquals(day, journalRecords(reopened).single().date)
        assertEquals(ReminderCategory.WAKING_UP, row.version.category)
        reopened.report(occurrence, Entry())
        assertFalse(reopened.isArchived(reminder, day))
        assertTrue(reopened.occurrences(day).single { it.id == occurrence }.scheduled)
        assertEquals("Reused the old carton", reopened.state.journalEntries.getValue(occurrence).text)
    }

    @Test fun cloneOfArchivedOneOffKeepsItsSettingsWithFreshOccurrenceHistory() {
        val planner = planner()
        val original = PlanVersion(day, "Take out recycling", note = "Blue bin", time = LocalTime.of(8, 0),
            rule = RepeatRule(RepeatKind.ONCE, oneDate = day), category = ReminderCategory.SLEEP)
        val reminder = planner.create(original)
        val time = day.atTime(9, 0).atZone(ZoneOffset.UTC)
        planner.saveJournalEntry(id(reminder), "Original entry", time.toInstant())
        planner.report(id(reminder), Entry(Outcome.DONE))
        planner.archive(reminder)
        val clone = ReminderDraft.clone(planner.state.items.getValue(reminder).at(day)!!, time)
        assertEquals(original.copy(rule = original.rule.copy(oneDate = day.plusDays(1))), clone)
        val copyId = planner.create(clone)
        val copyOccurrence = id(copyId, day.plusDays(1))
        assertEquals(Outcome.UNLOGGED, planner.entry(copyOccurrence).outcome)
        assertFalse(copyOccurrence in planner.state.journalEntries)
        assertTrue(planner.isArchived(reminder, day))
    }

    @Test fun dayTypeFiltersMatchOnlyActiveSchedulesOfTheirType() {
        for ((filter, kind) in listOf(ReminderFilter.HOME to RepeatKind.HOME, ReminderFilter.LEAVE to RepeatKind.LEAVE,
            ReminderFilter.OFFICE to RepeatKind.OFFICE)) {
            val matching = PlanVersion(day, "Schedule", rule = RepeatRule(kind))
            assertTrue(filter.matches(matching, null))
            assertFalse(filter.matches(matching.copy(archived = true), null))
            assertFalse(filter.matches(matching.copy(rule = RepeatRule(RepeatKind.DAILY)), null))
        }
    }

    @Test fun weekendFiltersIncludeSharedSchedulesAndUseActualDatesInHistory() {
        val sat = monday.plusDays(5)
        val sun = sat.plusDays(1)
        val saturday = RepeatRule(RepeatKind.WEEKDAYS, setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY))
        val sunday = RepeatRule(RepeatKind.WEEKDAYS, setOf(DayOfWeek.SUNDAY))
        val shared = listOf(RepeatRule(RepeatKind.WEEKEND), RepeatRule(RepeatKind.DAILY),
            RepeatRule(RepeatKind.MONTHLY, monthDays = setOf(15)))
        val once = RepeatRule(RepeatKind.ONCE, oneDate = sun)
        val all = shared + listOf(saturday, sunday, once, RepeatRule(RepeatKind.HOME),
            RepeatRule(RepeatKind.WEEKDAYS, setOf(DayOfWeek.MONDAY)), once.copy(oneDate = monday))
        fun results(filter: ReminderFilter) = all.filter { rule ->
            val version = PlanVersion(day, "Schedule", rule = rule)
            assertFalse(filter.matches(version.copy(archived = true), null))
            filter.matches(version, null)
        }
        assertEquals(shared + saturday, results(ReminderFilter.SATURDAY))
        assertEquals(shared + listOf(sunday, once), results(ReminderFilter.SUNDAY))
        assertEquals(shared + listOf(saturday, sunday, once), results(ReminderFilter.WEEKEND))
        val daily = PlanVersion(day, "Every day")
        assertTrue(ReminderFilter.SATURDAY.matches(daily, null, occurrenceDate = sat))
        assertFalse(ReminderFilter.SATURDAY.matches(daily, null, occurrenceDate = sun))
        assertFalse(ReminderFilter.WEEKEND.matches(daily, null, occurrenceDate = monday))
    }

    @Test fun legacyHistoryDoesNotInventPastReminderTimes() {
        val p=planner(); val past=item(p,"wake",day.minusDays(1))
        assertNull(past.time); assertTrue(past.version.legacyUnknownSchedule); assertTrue(past.explanation.contains("unavailable"))
    }
    @Test fun legacyCompletedTitleSurvivesNewTitleEdit() {
        RhythmStore(kv).setEntry(day,"wake",Entry(Outcome.DONE)); val p=planner()
        p.edit("wake",item(p,"wake").version.copy(title="Changed wake"))
        assertEquals("Wake up",item(p,"wake").title)
    }
    @Test fun unloggedTombstoneMasksLegacyWithoutDeletingIt() {
        RhythmStore(kv).setEntry(day,"wake",Entry(Outcome.DONE)); val p=planner(); p.report(id("wake"),Entry())
        assertEquals(HistoryState.UNLOGGED,item(p,"wake").state)
        assertEquals(Outcome.DONE,RhythmStore(kv).entry(day,"wake").outcome)
        assertEquals(Entry(),planner().entry(id("wake")))
    }
    @Test fun routineStatesDistinguishMissingSkippedAndNotScheduled() {
        val p=planner(); assertEquals(HistoryState.UNLOGGED,item(p,"pack").state)
        p.skip(id("pack")); assertEquals(HistoryState.SKIPPED,item(p,"pack").state)
        assertEquals(HistoryState.NOT_SCHEDULED,item(p,"depart",day.plusDays(1)).state)
    }
    @Test fun migrationRetainsLegacyRoundsWithGenericFallbackContent() {
        RhythmStore(kv).setRounds(day,2); val p=planner(); val r=p.ritual(id(FlexiblePlanner.AFFIRMATIONS))
        assertEquals(ReminderSample.MORNING.steps,r.lines); assertEquals(3,r.target); assertEquals(2,r.rounds)
        assertEquals(2,planner().ritual(id(FlexiblePlanner.AFFIRMATIONS)).rounds)
    }
    @Test fun ritualContentAndRoundTargetSnapshotPerDateSurvivesEditsAndExit() {
        val p=planner(); val custom=p.create(PlanVersion(day,"Read",kind=ItemKind.RITUAL,content=listOf("One","Two"),target=2))
        p.setRounds(id(custom),1)
        p.edit(custom,p.state.items.getValue(custom).at(day)!!.copy(content=listOf("Changed"),target=3))
        assertEquals(listOf("One","Two"),planner().ritual(id(custom)).lines)
        assertEquals(1,planner().ritual(id(custom)).rounds)
        assertEquals(listOf("Changed"),planner().ritual(id(custom,day.plusDays(1))).lines)
    }
    @Test fun ritualRoundReportDoesNotAutoLogOutcomeAndNewDateStartsZero() {
        val p=planner(); val ritual=id(FlexiblePlanner.AFFIRMATIONS); p.setRounds(ritual,3)
        assertEquals(Entry(),p.entry(ritual)); assertEquals(0,p.ritual(id(FlexiblePlanner.AFFIRMATIONS,day.plusDays(1))).rounds)
        p.setRounds(ritual,2); assertEquals(2,p.ritual(ritual).rounds)
        assertThrows(IllegalArgumentException::class.java) { p.setRounds(ritual,4) }
    }
    @Test fun plannerRestartRoundTripKeepsOverridesExceptionsLogsAndVersions() {
        val p=planner(); p.changeOffice(day,day.plusDays(2),OfficeChoice.OFF,"Leave"); val extra=p.addExtra("pack",day,LocalTime.NOON)
        p.report(extra,Entry(Outcome.DONE,LocalTime.NOON)); p.setRounds(id(FlexiblePlanner.AFFIRMATIONS),1)
        assertEquals(p.state,planner().state)
    }
    @Test fun corruptPlanningStateIsNotSilentlyReset() {
        kv.put(FlexiblePlanner.KEY,"not-base64"); val before=kv.data.toMap()
        assertThrows(IllegalStateException::class.java) { planner() }; assertEquals(before,kv.data)
    }
    @Test fun failedCommitDoesNotMutateTheInMemoryPlan() {
        val p=planner(); val before=p.state; kv.fail=true
        assertThrows(IllegalStateException::class.java) { p.changeOffice(day,day,OfficeChoice.OFF) }
        assertEquals(before,p.state)
    }
    @Test fun historicalPlanEditsAreRejectedButHistoricalReportsRemainEditable() {
        val p=planner(); assertThrows(IllegalArgumentException::class.java) { p.changeOffice(day.minusDays(1),day,OfficeChoice.OFF) }
        p.report(id("wake",day.minusDays(1)),Entry(Outcome.LATE,LocalTime.of(6,20)))
        assertEquals(Outcome.LATE,p.entry(id("wake",day.minusDays(1))).outcome)
    }
    @Test fun midDayGroupChangesOnlyProjectRemainingAlertsAndNeverReplayPastMorning() {
        val p=planner(); val zone=ZoneId.of("Asia/Kolkata"); val now=day.atTime(12,0).atZone(zone).toInstant()
        p.changeOffice(day,day,OfficeChoice.OFF); p.changeOffice(day,day,OfficeChoice.ON)
        val delta=p.gentleDelta(day,now,zone,emptyMap())
        assertFalse(delta.added.containsKey(id("pack"))); assertTrue(delta.suppressedPast.contains(id("pack")))
        assertTrue(delta.added.containsKey(id("bed")))
    }
    @Test fun unchangedDueAlertIsRetainedButSkipAndMoveInvalidateItInProjection() {
        val p=planner(); val zone=ZoneId.of("Asia/Kolkata"); val due=day.atTime(7,0).atZone(zone).toInstant(); val pending=mapOf(id("pack") to due)
        assertEquals(pending,p.gentleDelta(day,due.plusSeconds(5),zone,pending).retained)
        p.skip(id("pack")); assertEquals(pending.keys,p.gentleDelta(day,due.plusSeconds(5),zone,pending).cancelled)
        p.undoItem(id("pack")); p.move(id("pack"),day,LocalTime.of(8,0))
        val moved=p.gentleDelta(day,due.plusSeconds(5),zone,pending)
        assertTrue(moved.cancelled.contains(id("pack"))); assertEquals(day.atTime(8,0).atZone(zone).toInstant(),moved.added[id("pack")])
    }
    @Test fun malformedOccurrenceReferencesAreRejectedWithoutResettingStorage() {
        val p=planner(); val invalid=p.state.copy(reports=mapOf("missing@$monday#base" to Report(Entry(Outcome.DONE),"Missing")))
        kv.put(FlexiblePlanner.KEY,FlexCodec.encode(invalid)); val before=kv.data.toMap()
        assertThrows(IllegalStateException::class.java) { planner() }; assertEquals(before,kv.data)
    }
    @Test fun oversizeSnapshotIsRefusedBeforeAnUnreadableValueCanBeSaved() {
        val p=planner(); val version=PlanVersion(day,"Large",kind=ItemKind.RITUAL,content=List(64) { "x".repeat(4096) })
        val many=(1..25).associate { "large$it" to PlanItem("large$it",day,listOf(version)) }
        assertThrows(IllegalArgumentException::class.java) { FlexCodec.encode(p.state.copy(items=many)) }
    }
    @Test fun reviewPreviewUsesItemExceptionsWithoutMutatingPersistedState() {
        val p=planner(); p.skip(id("pack")); val before=kv.data.toMap()
        val dates=p.previewDates("pack",item(p,"pack").version.copy(from=day,title="Updated"))
        assertEquals(monday.plusDays(2),dates.first()); assertEquals(before,kv.data)
    }
    @Test fun newOneOffPreviewRespectsFutureEffectiveDateAndDoesNotCreateItem() {
        val p=planner(); val before=p.state
        assertEquals(listOf(day.plusDays(2)),p.previewDates(null,PlanVersion(day.plusDays(1),"One off",rule=RepeatRule(RepeatKind.ONCE,oneDate=day.plusDays(2)))))
        assertEquals(before,p.state)
    }
    @Test fun movedFutureOccurrenceCanBeSkippedAfterItsOriginalDayPasses() {
        val p=planner(); val original=id("pack"); p.move(original,day.plusDays(1),LocalTime.NOON)
        day=day.plusDays(1); p.skip(original,"Skip moved occurrence")
        assertEquals(HistoryState.SKIPPED,p.occurrences(day).single { it.id==original }.state)
        p.undoItem(original); assertTrue(p.occurrences(day).single { it.id==original }.scheduled)
        assertThrows(IllegalArgumentException::class.java) { p.undoItem(original) }
    }
    @Test fun newLateRequiresActualTimeButExistingLegacyLateWithoutTimeIsRetained() {
        RhythmStore(kv).setEntry(day,"wake",Entry(Outcome.LATE)); val p=planner()
        assertEquals(HistoryState.LATE,item(p,"wake").state)
        assertThrows(IllegalArgumentException::class.java) { p.report(id("depart"),Entry(Outcome.LATE)) }
    }
    @Test fun cannotAddAnExtraToAnArchivedItem() {
        val p=planner(); p.archive("pack")
        assertThrows(IllegalArgumentException::class.java) { p.addExtra("pack",day,LocalTime.NOON) }
    }
    @Test fun planProjectionResolvesDstGapsAndDeviceTimezoneWithoutFixed24Hours() {
        day=LocalDate.of(2027,3,14); val p=planner(); val custom=p.create(PlanVersion(day,"DST",time=LocalTime.of(2,30),gentleEnabled=true))
        val zone=ZoneId.of("America/New_York"); val before=day.atStartOfDay(zone).toInstant()
        assertEquals(Instant.parse("2027-03-14T07:30:00Z"),p.gentleDelta(day,before,zone,emptyMap()).added[id(custom)])
        assertNotEquals(p.gentleDelta(day,before,zone,emptyMap()).added[id(custom)],p.gentleDelta(day,before,ZoneId.of("Asia/Kolkata"),emptyMap()).added[id(custom)])
    }
}
