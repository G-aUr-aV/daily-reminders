package dev.gaurav.dailyrhythm

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InlineReminderDraft(
    date: LocalDate, today: LocalDate, title: String, time: LocalTime?, anytime: Boolean, error: String?,
    onTitle: (String) -> Unit, onTime: () -> Unit, onMore: () -> Unit, onCancel: () -> Unit,
    onAnytime: () -> Unit, onSave: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val titleFocus = remember { FocusRequester() }
    val bringIntoView = remember { BringIntoViewRequester() }
    fun closeKeyboard() {
        focus.clearFocus()
        keyboard?.hide()
    }
    LaunchedEffect(date, time, anytime) { bringIntoView.bringIntoView() }
    LaunchedEffect(Unit) {
        if (title.isEmpty() && time == null && !anytime) {
            withFrameNanos { }
            titleFocus.requestFocus()
            keyboard?.show()
        }
    }

    Surface(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp).bringIntoViewRequester(bringIntoView),
        shape = MaterialTheme.shapes.large, color = colors.primaryContainer, contentColor = colors.onSurface) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("New reminder", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                TextButton(onClick = { closeKeyboard(); onCancel() }, shape = MaterialTheme.shapes.small,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
            }
            val titleStyle = MaterialTheme.typography.titleMedium.copy(
                fontSize = 24.sp, lineHeight = 30.sp, color = colors.onSurface
            )
            BasicTextField(title, { onTitle(it.take(128)) }, Modifier.fillMaxWidth().focusRequester(titleFocus)
                .semantics { text = AnnotatedString("Reminder title") }, textStyle = titleStyle,
                minLines = 1, maxLines = 3, cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { closeKeyboard() }),
                decorationBox = { editor ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(top = 4.dp, bottom = 8.dp),
                        contentAlignment = Alignment.CenterStart) {
                        if (title.isEmpty()) {
                            Text("Reminder title", Modifier.clearAndSetSemantics {},
                                style = titleStyle, color = colors.onSurfaceVariant)
                        }
                        editor()
                    }
                })
            HorizontalDivider(color = if (error == null) colors.outline else colors.error)
            val choice = if (time == null && !anytime) "Choose time" else clockLabel(time)
            val day = if (date == today.plusDays(1)) {
                "Tomorrow, ${date.format(DateTimeFormatter.ofPattern("d MMM"))}"
            } else shortDate(date)
            Surface(onClick = { closeKeyboard(); onTime() }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                shape = MaterialTheme.shapes.small, color = colors.primaryContainer, contentColor = colors.onSurface) {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(end = 4.dp, top = 10.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CompositionLocalProvider(LocalContentColor provides colors.onPrimaryContainer) {
                        ReminderIcon(ReminderGlyph.ALARM, Modifier.size(21.dp).align(Alignment.Top))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("$day  ·  $choice", style = MaterialTheme.typography.labelLarge)
                        Text(if (time == null) "Once" else "Once  ·  Notification",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    CompositionLocalProvider(LocalContentColor provides colors.onPrimaryContainer) {
                        ReminderIcon(ReminderGlyph.NEXT, Modifier.size(18.dp))
                    }
                }
            }
            error?.let {
                Text(it, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.error, style = MaterialTheme.typography.bodyMedium)
            }
            val needsTime = time == null && !anytime
            val more: @Composable (Modifier) -> Unit = { modifier ->
                TextButton(onClick = { closeKeyboard(); onMore() }, modifier = modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small) { Text("More options") }
            }
            val primary: @Composable (Modifier) -> Unit = { modifier ->
                Button(onClick = { closeKeyboard(); if (needsTime) onAnytime() else onSave() },
                    enabled = needsTime || title.isNotBlank(),
                    modifier = modifier.heightIn(min = 50.dp), shape = RoundedCornerShape(18.dp)) {
                    Text(if (needsTime) "Anytime" else "Create reminder")
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.35f) {
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        primary(Modifier.fillMaxWidth())
                        more(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.padding(top = 42.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        more(Modifier.weight(.42f))
                        primary(Modifier.weight(.58f))
                    }
                }
            }
        }
    }
}
