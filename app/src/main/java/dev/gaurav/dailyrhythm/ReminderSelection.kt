package dev.gaurav.dailyrhythm

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import java.io.Serializable
import java.time.*

internal data class NewOccurrence(val item: String, val day: LocalDate) : Serializable
internal data class PendingEdit(val id: String, val kind: OccurrenceEdit, val day: LocalDate) : Serializable
internal enum class OccurrenceEdit { MOVE, SKIP, EXTRA, REPORT }

/** Only the small pieces of UI needed across screens and configuration changes. */
internal class ReminderSelection {
    var day by mutableStateOf<LocalDate?>(null)
    var detail by mutableStateOf<String?>(null)
    var pending by mutableStateOf<PendingEdit?>(null)
    var journalEditor by mutableStateOf<String?>(null)
    var showSamples by mutableStateOf(false)
    var archive by mutableStateOf<String?>(null)
    var delete by mutableStateOf<String?>(null)
    var quick by mutableStateOf<QuickDraft?>(null)
    var added by mutableStateOf<NewOccurrence?>(null)

    companion object {
        val Saver = mapSaver(
            save = { state -> mapOf(
                "day" to state.day,
                "detail" to state.detail,
                "pending" to state.pending,
                "journalEditor" to state.journalEditor,
                "showSamples" to state.showSamples,
                "archive" to state.archive,
                "delete" to state.delete,
                "quick" to state.quick,
                "added" to state.added,
            ) },
            restore = { values -> ReminderSelection().apply {
                day = values["day"] as? LocalDate
                detail = values["detail"] as? String
                pending = values["pending"] as? PendingEdit
                journalEditor = values["journalEditor"] as? String
                showSamples = values["showSamples"] as? Boolean ?: false
                archive = values["archive"] as? String
                delete = values["delete"] as? String
                quick = values["quick"] as? QuickDraft
                added = values["added"] as? NewOccurrence
            } }
        )
    }
}
