package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.ui.components.dateLabel
import hk.hku.hopin.ui.components.timeLabel
import hk.hku.hopin.ui.theme.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalScheduleEditor(date: LocalDate, time: LocalTime, before: String, after: String,
    onTime: (LocalTime) -> Unit, onBefore: (String) -> Unit, onAfter: (String) -> Unit) {
    val context = LocalContext.current
    val picker = rememberTimePickerState(time.hour, time.minute,
        android.text.format.DateFormat.is24HourFormat(context))
    LaunchedEffect(picker.hour, picker.minute) { onTime(LocalTime.of(picker.hour, picker.minute)) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.editor_start_time), style = MaterialTheme.typography.titleSmall)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimeInput(picker, Modifier.testTag("schedule-time-input"), colors = TimePickerDefaults.colors(
                containerColor = Color.White, selectorColor = MutedPurple,
                timeSelectorSelectedContainerColor = MutedPurple,
                timeSelectorSelectedContentColor = Color.White,
                timeSelectorUnselectedContainerColor = Color.White,
                timeSelectorUnselectedContentColor = Plum,
                periodSelectorSelectedContainerColor = MutedPurple,
                periodSelectorSelectedContentColor = Color.White,
                periodSelectorUnselectedContainerColor = Color.White,
                periodSelectorUnselectedContentColor = Plum))
        }
        CheckInWindowSummary(date.atTime(time), before.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            after.toIntOrNull()?.coerceAtLeast(0) ?: 0)
        WindowDuration(stringResource(R.string.window_early), "before", before, onBefore)
        WindowDuration(stringResource(R.string.window_late), "after", after, onAfter)
    }
}

@Composable
private fun CheckInWindowSummary(scheduled: LocalDateTime, before: Int, after: Int) {
    val opens = scheduled.minusMinutes(before.toLong())
    val closes = scheduled.plusMinutes(after.toLong())
    Text(stringResource(R.string.editor_allowed_window) + ": " +
        windowLabel(opens, scheduled.toLocalDate()) + " – " + windowLabel(closes, scheduled.toLocalDate()),
        Modifier.fillMaxWidth().testTag("window-summary"), color = MutedPurple,
        style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun windowLabel(value: LocalDateTime, goalDate: LocalDate): String =
    if (value.toLocalDate() == goalDate) timeLabel(value.toLocalTime())
    else dateLabel(value.toLocalDate()) + " · " + timeLabel(value.toLocalTime())

@Composable
private fun WindowDuration(label: String, tag: String, value: String, onValue: (String) -> Unit) {
    val presets = listOf(0, 15, 30, 60)
    var expanded by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(value.toIntOrNull() !in presets) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().testTag("window-$tag-selector")) {
                Text(if (custom) stringResource(R.string.schedule_custom) else stringResource(R.string.schedule_minutes, value.toIntOrNull() ?: 0), Modifier.weight(1f))
                Icon(Icons.Rounded.ArrowDropDown, null)
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                presets.forEach { minutes ->
                    DropdownMenuItem(text = { Text(stringResource(R.string.schedule_minutes, minutes)) },
                        onClick = { custom = false; onValue(minutes.toString()); expanded = false },
                        modifier = Modifier.testTag("window-$tag-$minutes"))
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.schedule_custom)) },
                    onClick = { custom = true; expanded = false }, modifier = Modifier.testTag("window-$tag-custom"))
            }
        }
        if (custom) OutlinedTextField(value, onValue,
            Modifier.fillMaxWidth().testTag("window-$tag-minutes").semantics { contentDescription = label },
            suffix = { Text(stringResource(R.string.window_minutes)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
}
