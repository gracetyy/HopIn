package hk.hku.hopin.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.MutedPurple
import java.time.*
import java.time.format.TextStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun GoalEditorScreen(goal: Goal?, state: MainState, onBack: () -> Unit, onSave: (Goal) -> Unit,
    onPause: (Goal) -> Unit, requestLocation: (onGranted: () -> Unit) -> Unit,
    currentLocation: suspend () -> LocationEvidence) {
    val context = LocalContext.current
    val locale = currentLocale()
    val scope = rememberCoroutineScope()
    val today = state.now.atZone(ZoneId.systemDefault()).toLocalDate()
    var id by rememberSaveable { mutableStateOf(goal?.id ?: UUID.randomUUID().toString()) }
    var title by rememberSaveable { mutableStateOf(goal?.title.orEmpty()) }
    var category by rememberSaveable { mutableIntStateOf(goal?.category?.ordinal ?: 0) }
    var placeName by rememberSaveable { mutableStateOf(goal?.place?.name.orEmpty()) }
    var latitude by rememberSaveable { mutableStateOf(goal?.place?.latitude?.toString().orEmpty()) }
    var longitude by rememberSaveable { mutableStateOf(goal?.place?.longitude?.toString().orEmpty()) }
    var radius by rememberSaveable { mutableStateOf((goal?.place?.radiusMeters ?: GoalDefaults.RADIUS_METERS).toString()) }
    var dateText by rememberSaveable { mutableStateOf((goal?.startDate ?: today).toString()) }
    var timeText by rememberSaveable { mutableStateOf((goal?.time ?: LocalTime.now().withSecond(0).withNano(0)).toString()) }
    var repeating by rememberSaveable { mutableStateOf(goal?.weekdays?.isNotEmpty() ?: false) }
    var daysMask by rememberSaveable { mutableIntStateOf(goal?.weekdays?.fold(0) { mask, day -> mask or (1 shl day.ordinal) } ?: 0) }
    var before by rememberSaveable { mutableStateOf((goal?.minutesBefore ?: GoalDefaults.MINUTES_BEFORE).toString()) }
    var after by rememberSaveable { mutableStateOf((goal?.minutesAfter ?: GoalDefaults.MINUTES_AFTER).toString()) }
    var photo by rememberSaveable { mutableStateOf(goal?.requirePhoto ?: false) }
    var ai by rememberSaveable { mutableStateOf(goal?.requireAi ?: false) }
    var formError by rememberSaveable { mutableStateOf(false) }
    var locationError by remember { mutableStateOf<AppError?>(null) }
    var locating by remember { mutableStateOf(false) }
    val date = LocalDate.parse(dateText)
    val time = LocalTime.parse(timeText)

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { PageHeading(stringResource(if (goal == null) R.string.new_goal else R.string.edit_goal), onBack = onBack) }
        item { Notice(stringResource(R.string.editor_intro)) }
        item {
            HopCard {
                OutlinedTextField(title, { title = it; formError = false }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.goal_name)) }, placeholder = { Text(stringResource(R.string.goal_hint)) }, singleLine = true)
                Text(stringResource(R.string.category), color = MutedPurple)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoalCategory.entries.forEach { value ->
                        FilterChip(category == value.ordinal, { category = value.ordinal },
                            label = { Text(stringResource(value.label())) }, leadingIcon = { Icon(value.icon(), null, Modifier.size(18.dp)) })
                    }
                }
            }
        }
        item {
            HopCard {
                Text(stringResource(R.string.place), style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(placeName, { placeName = it }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.place_name)) }, singleLine = true)
                OutlinedButton(onClick = {
                    requestLocation {
                        scope.launch {
                            locating = true; locationError = null
                            try {
                                val fix = currentLocation()
                                latitude = fix.latitude.toString(); longitude = fix.longitude.toString()
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                locationError = if (error is SecurityException) AppError.PERMISSION else AppError.LOCATION
                            } finally { locating = false }
                        }
                    }
                }, enabled = !locating, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.MyLocation, null); Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (locating) R.string.checking_location else R.string.current_location))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(latitude, { latitude = it }, Modifier.weight(1f), label = { Text(stringResource(R.string.latitude)) }, singleLine = true)
                    OutlinedTextField(longitude, { longitude = it }, Modifier.weight(1f), label = { Text(stringResource(R.string.longitude)) }, singleLine = true)
                }
                OutlinedTextField(radius, { radius = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.radius)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                locationError?.let { Notice(stringResource(it.label()), error = true) }
            }
        }
        item {
            HopCard {
                Text(stringResource(R.string.schedule), style = MaterialTheme.typography.titleLarge)
                EditorButton(stringResource(R.string.date), dateLabel(date), Icons.Rounded.CalendarMonth) {
                    DatePickerDialog(context, { _, y, m, d -> dateText = LocalDate.of(y, m + 1, d).toString() },
                        date.year, date.monthValue - 1, date.dayOfMonth).show()
                }
                EditorButton(stringResource(R.string.time), timeLabel(time), Icons.Rounded.Schedule) {
                    TimePickerDialog(context, { _, hour, minute -> timeText = LocalTime.of(hour, minute).toString() },
                        time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
                }
                ToggleRow(stringResource(R.string.repeat), stringResource(R.string.repeat_hint), repeating) { repeating = it }
                if (repeating) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { day ->
                            val bit = 1 shl day.ordinal
                            FilterChip(daysMask and bit != 0, { daysMask = daysMask xor bit },
                                label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) })
                        }
                    }
                }
                Text(stringResource(R.string.timezone, goal?.zoneId?.id ?: ZoneId.systemDefault().id), color = MutedPurple,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            HopCard {
                Text(stringResource(R.string.window), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(before, { before = it }, Modifier.weight(1f), label = { Text(stringResource(R.string.minutes_before)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(after, { after = it }, Modifier.weight(1f), label = { Text(stringResource(R.string.minutes_after)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            }
        }
        item {
            HopCard {
                ToggleRow(stringResource(R.string.photo_requirement), stringResource(R.string.photo_description), photo) {
                    photo = it; if (!it) ai = false
                }
                HorizontalDivider()
                ToggleRow(stringResource(R.string.ai_requirement), stringResource(R.string.ai_description), ai, enabled = photo) { ai = it }
            }
        }
        if (formError) item { Notice(stringResource(R.string.form_error), error = true) }
        item {
            PrimaryAction(stringResource(if (state.saving) R.string.saving else R.string.save_goal), {
                val result = runCatching {
                    require(!repeating || daysMask != 0)
                    Goal(id, title.trim(), GoalCategory.entries[category],
                        Place(placeName.trim(), latitude.toDouble(), longitude.toDouble(), radius.toInt()), date, time,
                        goal?.zoneId ?: ZoneId.systemDefault(),
                        if (repeating) DayOfWeek.entries.filter { daysMask and (1 shl it.ordinal) != 0 }.toSet() else emptySet(),
                        before.toInt(), after.toInt(), photo, ai, goal?.paused ?: false)
                }
                result.onSuccess(onSave).onFailure { formError = true }
            }, enabled = !state.saving, icon = Icons.Rounded.Check)
        }
        if (goal != null) item {
            OutlinedButton(onClick = { onPause(goal); onBack() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(if (goal.paused) R.string.resume_goal else R.string.pause_goal))
            }
        }
    }
}

@Composable
private fun EditorButton(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MutedPurple)
            Column { Text(label, color = MutedPurple); Text(value, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun ToggleRow(title: String, description: String, checked: Boolean, enabled: Boolean = true, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, color = MutedPurple, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked, onChecked, enabled = enabled)
    }
}
