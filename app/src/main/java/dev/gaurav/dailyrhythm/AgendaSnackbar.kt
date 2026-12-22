package dev.gaurav.dailyrhythm

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

internal enum class ReminderSaveNotice(val message: String, val actionLabel: String? = null) {
    CREATED("Reminder added", "View"),
    UPDATED("Reminder updated", "Edit"),
    NEEDS_SETUP("Saved · alert needs setup"),
    CHECK_ALERTS("Saved · check alert settings")
}

internal class ReminderSaveFeedback(val entryId: String, val notice: ReminderSaveNotice, val reminderId: String,
                                    val starts: LocalDate, showDate: Boolean = false) : SnackbarVisuals {
    override val message = if (!showDate) notice.message else when (notice) {
        ReminderSaveNotice.CREATED -> "Reminder added for ${shortDate(starts)}"
        ReminderSaveNotice.NEEDS_SETUP -> "Saved for ${shortDate(starts)} · alert needs setup"
        ReminderSaveNotice.CHECK_ALERTS -> "Saved for ${shortDate(starts)} · check alert settings"
        ReminderSaveNotice.UPDATED -> notice.message
    }
    override val actionLabel = notice.actionLabel
    override val withDismissAction = true
    override val duration = SnackbarDuration.Short
}

@Composable
internal fun AgendaSnackbarHost(state: SnackbarHostState) {
    // Only the active dashboard hosts messages. Don't carry them across tabs or into an editor.
    DisposableEffect(state) {
        onDispose { state.currentSnackbarData?.dismiss() }
    }
    // Snackbar(data) adds a 12 dp margin on each side.
    SnackbarHost(state, Modifier.padding(bottom = 4.dp)) { data ->
        Snackbar(data, modifier = Modifier.padding(horizontal = 12.dp), shape = RoundedCornerShape(17.dp))
    }
}
