package dev.gaurav.dailyrhythm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderTimePicker(
    initial: LocalTime, onDismiss: () -> Unit, onAnytime: () -> Unit, anytimeLabel: String = "Anytime",
    day: LocalDate? = null, rollElapsed: Boolean = false, onChangeDay: (() -> Unit)? = null,
    alarmActive: Boolean = false, onAlarm: () -> Unit = {},
    now: () -> ZonedDateTime = ZonedDateTime::now,
    onTime: (LocalTime) -> Unit
) {
    val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour)
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val compact = config.screenWidthDp < 360 || config.fontScale > 1.4f || config.screenHeightDp < 520
    val fullScreen = day != null
    var type by rememberSaveable { mutableStateOf(compact || fullScreen) }
    fun formattedHour(hour: Int) = if (is24Hour) hour.toString().padStart(2, '0') else ((hour + 11) % 12 + 1).toString()
    var hourText by rememberSaveable { mutableStateOf(formattedHour(state.hour)) }
    var minuteText by rememberSaveable { mutableStateOf(state.minute.toString().padStart(2, '0')) }
    var afternoon by rememberSaveable { mutableStateOf(state.hour >= 12) }
    val hour = hourText.toIntOrNull()
    val minute = minuteText.toIntOrNull()
    val hourRange = if (is24Hour) 0..23 else 1..12
    val validHour = hour != null && hour in hourRange
    val validMinute = minute != null && minute in 0..59
    val selected = if (!type) LocalTime.of(state.hour, state.minute) else if (validHour && validMinute) {
        val entered = requireNotNull(hour)
        LocalTime.of(if (is24Hour) entered else (entered % 12) + if (afternoon) 12 else 0, requireNotNull(minute))
    } else null
    val colors = TimePickerDefaults.colors(
        clockDialColor = MaterialTheme.colorScheme.surfaceContainer,
        selectorColor = MaterialTheme.colorScheme.primary,
        containerColor = MaterialTheme.colorScheme.surface,
        timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        timeSelectorUnselectedContainerColor = MaterialTheme.colorScheme.surfaceContainer
    )
    val pickerContent: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (type) {
                val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
                val invalidHour = hourText.isNotEmpty() && !validHour
                val invalidMinute = minuteText.isNotEmpty() && !validMinute
                val textStyle = if (fullScreen && !compact)
                    MaterialTheme.typography.headlineMedium.copy(fontSize = 45.sp, lineHeight = 52.sp)
                else MaterialTheme.typography.headlineSmall
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(hourText, { hourText = it.filter(Char::isDigit).take(2) },
                        Modifier.weight(1f), label = { Text("Hour") }, singleLine = true,
                        textStyle = textStyle, keyboardOptions = keyboard,
                        isError = invalidHour,
                        supportingText = if (invalidHour) ({ Text("${hourRange.first}–${hourRange.last}") }) else null)
                    OutlinedTextField(minuteText, { minuteText = it.filter(Char::isDigit).take(2) },
                        Modifier.weight(1f), label = { Text("Minute") }, singleLine = true,
                        textStyle = textStyle, keyboardOptions = keyboard,
                        isError = invalidMinute,
                        supportingText = if (invalidMinute) ({ Text("0–59") }) else null)
                }
                if (!is24Hour) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false, true).forEachIndexed { index, pm ->
                        SegmentedButton(selected = afternoon == pm, onClick = { afternoon = pm },
                            shape = SegmentedButtonDefaults.itemShape(index, 2)) {
                            Text(if (pm) "PM" else "AM")
                        }
                    }
                }
            } else {
                TimePicker(state, colors = colors, layoutType = TimePickerLayoutType.Vertical)
            }
            if (day != null && type) {
                HorizontalDivider()
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selected != null) Text(clockLabel(selected), style = MaterialTheme.typography.headlineMedium)
                    val previewDay = if (rollElapsed && selected != null) oneTimeDateFor(day, selected, now()) else day
                    Text(dayLabel(previewDay), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(enabled = selected != null, onClick = {
                if (type) {
                    val entered = selected ?: return@TextButton
                    state.hour = entered.hour
                    state.minute = entered.minute
                } else {
                    hourText = formattedHour(state.hour)
                    minuteText = state.minute.toString().padStart(2, '0')
                    afternoon = state.hour >= 12
                }
                type = !type
            }) { Text(if (type) if (fullScreen) "Use clock face" else "Use clock dial" else "Type time") }
            if (onChangeDay != null) TextButton(onClick = onChangeDay) { Text("Change date") }
        }
    }
    if (day == null) {
        ReminderDialog(if (type) "Enter time" else "Choose time", onDismiss, footer = {
            TextButton(onClick = onAnytime) { Text(anytimeLabel) }
            Button(onClick = { selected?.let(onTime) }, enabled = selected != null) { Text("Set time") }
        }) { pickerContent() }
    } else {
        androidx.activity.compose.BackHandler(onBack = onDismiss)
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        QuietRoute("Set a time", onDismiss, alarmActive, onAlarm, largeHeader = true, supporting = dayLabel(day), footer = {
            if (onChangeDay != null) TextButton(onClick = onAnytime, modifier = Modifier.fillMaxWidth()) { Text("Anytime") }
            Button(onClick = {
                focus.clearFocus()
                keyboard?.hide()
                selected?.let(onTime)
            }, enabled = selected != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Text("Set time")
            }
        }) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) { pickerContent() }
            }
        }
    }
}
