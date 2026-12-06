package dev.gaurav.dailyrhythm

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun InlineReminderDraft(
    date: LocalDate, today: LocalDate, title: String, time: LocalTime?, anytime: Boolean, error: String?,
    onTitle: (String) -> Unit, onTime: () -> Unit, onMore: () -> Unit, onCancel: () -> Unit,
    onAnytime: () -> Unit, onSave: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val bringIntoView = remember { BringIntoViewRequester() }
    fun closeKeyboard() {
        focus.clearFocus()
        keyboard?.hide()
    }
    LaunchedEffect(date, time, anytime) { bringIntoView.bringIntoView() }
    Surface(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).bringIntoViewRequester(bringIntoView),
        shape = RoundedCornerShape(22.dp), color = colors.primaryContainer, contentColor = colors.onSurface) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 9.dp)) {
            Text("New reminder", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            OutlinedTextField(title, { onTitle(it.take(128)) }, Modifier.fillMaxWidth(),
                placeholder = { Text("Reminder title…", style = MaterialTheme.typography.titleLarge) },
                label = { Text("Reminder title") }, textStyle = MaterialTheme.typography.titleLarge,
                maxLines = 3, isError = error != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { closeKeyboard() }),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = colors.outlineVariant.copy(alpha = 0f),
                    focusedBorderColor = colors.primary
                ))
            HorizontalDivider(color = colors.outlineVariant)
            val timeLabel = if (time == null && !anytime) "Choose time" else clockLabel(time)
            val dateLabel = if (date == today.plusDays(1)) {
                "Tomorrow, ${date.format(DateTimeFormatter.ofPattern("d MMM"))}"
            } else shortDate(date)
            TextButton(onClick = { closeKeyboard(); onTime() }, contentPadding = PaddingValues(end = 4.dp),
                modifier = Modifier.heightIn(min = 48.dp)) {
                Text("$dateLabel  ·  $timeLabel  ›")
            }
            Text(if (time == null) "Once" else "Once  ·  Notification",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            error?.let {
                Text(it, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.error, style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { closeKeyboard(); onMore() }) { Text("More options") }
                TextButton(onClick = { closeKeyboard(); onCancel() }) { Text("Cancel") }
            }
            if (time == null && !anytime) {
                TextButton(onClick = { closeKeyboard(); onAnytime() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Anytime")
                }
            } else {
                Button(onClick = { closeKeyboard(); onSave() }, enabled = title.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("Create reminder")
                }
            }
        }
    }
}
