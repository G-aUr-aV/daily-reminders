package dev.gaurav.dailyrhythm

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.navigation.compose.NavHost
import java.io.Serializable
import java.time.*

internal enum class HistoryDialog { FILTERS, REMINDER, DATES, TYPE, EXPORT }
internal data class HistoryRecord(val id: String, val day: LocalDate) : Serializable

/** Remembered above NavHost so returning from a different tab keeps the reader's place. */
internal class HistoryBrowser {
    var query by mutableStateOf<String>("")
    var searchOpen by mutableStateOf<Boolean>(false)
    var pane by mutableStateOf<HistoryPane>(HistoryPane.ACTIVITY)
    var filter by mutableStateOf<ReminderFilter>(ReminderFilter.ALL)
    var reminder by mutableStateOf<String?>(null)
    var dialog by mutableStateOf<HistoryDialog?>(null)
    var dates by mutableStateOf<DateWindow?>(null)
    var browseAllDates by mutableStateOf<Boolean>(false)
    var openWeek by mutableStateOf<DateWindow?>(null)
    var weekSelection by mutableStateOf<LocalDate?>(null)
    var showWeekRecords by mutableStateOf<Boolean>(false)
    var record by mutableStateOf<HistoryRecord?>(null)

    val journalMode get() = pane == HistoryPane.JOURNAL

    fun openHistoryRecord(id: String, day: LocalDate) {
        record = HistoryRecord(id, day)
    }

    fun closeHistoryRecord() { record = null }

    fun closeWeek() {
        openWeek = null
        weekSelection = null
        showWeekRecords = false
    }

    fun backFromHistoryWeek() {
        if (showWeekRecords) showWeekRecords = false else closeWeek()
    }

    companion object {
        val Saver = mapSaver(
            save = { state -> mapOf(
                "query" to state.query,
                "searchOpen" to state.searchOpen,
                "pane" to state.pane,
                "filter" to state.filter,
                "reminder" to state.reminder,
                "dialog" to state.dialog,
                "dates" to state.dates,
                "browseAllDates" to state.browseAllDates,
                "openWeek" to state.openWeek,
                "weekSelection" to state.weekSelection,
                "showWeekRecords" to state.showWeekRecords,
                "record" to state.record,
            ) },
            restore = { values -> HistoryBrowser().apply {
                query = values["query"] as? String ?: ""
                searchOpen = values["searchOpen"] as? Boolean ?: false
                pane = values["pane"] as? HistoryPane ?: HistoryPane.ACTIVITY
                filter = values["filter"] as? ReminderFilter ?: ReminderFilter.ALL
                reminder = values["reminder"] as? String
                dialog = values["dialog"] as? HistoryDialog
                dates = values["dates"] as? DateWindow
                browseAllDates = values["browseAllDates"] as? Boolean ?: false
                openWeek = values["openWeek"] as? DateWindow
                weekSelection = values["weekSelection"] as? LocalDate
                showWeekRecords = values["showWeekRecords"] as? Boolean ?: false
                record = values["record"] as? HistoryRecord
            } }
        )
    }
}
