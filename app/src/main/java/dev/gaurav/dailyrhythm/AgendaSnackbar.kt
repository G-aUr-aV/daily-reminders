package dev.gaurav.dailyrhythm

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import java.time.LocalDate

internal enum class ReminderSaveNotice(val message: String, val actionLabel: String? = null) {
    CREATED("Reminder added", "View"),
    UPDATED("Reminder updated", "Edit"),
    NEEDS_SETUP("Saved · alert needs setup"),
    CHECK_ALERTS("Saved · check alert settings")
}

internal class ReminderSaveFeedback(val entryId: String, val notice: ReminderSaveNotice, val reminderId: String,
                                    val starts: LocalDate, dateChanged: Boolean = false) : SnackbarVisuals {
    override val message = if (!dateChanged) notice.message else when (notice) {
        ReminderSaveNotice.CREATED -> "Reminder added for ${shortDate(starts)}"
        ReminderSaveNotice.NEEDS_SETUP -> "Saved for ${shortDate(starts)} · alert needs setup"
        ReminderSaveNotice.CHECK_ALERTS -> "Saved for ${shortDate(starts)} · check alert settings"
        ReminderSaveNotice.UPDATED -> notice.message
    }
    override val actionLabel = notice.actionLabel
    override val withDismissAction = false
    override val duration = SnackbarDuration.Short
}

@Composable
internal fun AgendaSnackbarHost(state: SnackbarHostState, saveFeedback: ReminderSaveFeedback?) {
    val colors = MaterialTheme.colorScheme
    SnackbarHost(state) { data ->
        val visuals = data.visuals
        if (visuals !is ReminderSaveFeedback) {
            Snackbar(data)
        } else if (visuals === saveFeedback) {
            when (visuals.notice) {
                ReminderSaveNotice.CREATED -> Snackbar(data,
                    containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
                    actionColor = colors.onPrimaryContainer)
                ReminderSaveNotice.UPDATED -> Snackbar(data,
                    containerColor = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer,
                    actionColor = colors.onTertiaryContainer)
                ReminderSaveNotice.NEEDS_SETUP, ReminderSaveNotice.CHECK_ALERTS -> Snackbar(data,
                    containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer)
            }
        }
    }
}
