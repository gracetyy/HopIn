package hk.hku.hopin.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.time.*
import java.time.format.TextStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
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
    val nameLabel = stringResource(R.string.goal_name)
    val date = LocalDate.parse(dateText)
    val time = LocalTime.parse(timeText)

    var dialog by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf<Int?>(null) }
    val openTime = {
        TimePickerDialog(context, { _, hour, minute -> timeText = LocalTime.of(hour, minute).toString() },
            time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
        Unit
    }
    val openDate = {
        DatePickerDialog(context, { _, y, m, d -> dateText = LocalDate.of(y, m + 1, d).toString() },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).size(40.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
            }
            Text(stringResource(if (goal == null) R.string.new_goal else R.string.edit_goal),
                fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        CompanionBanner(stringResource(R.string.editor_intro), Modifier.fillMaxWidth().height(60.dp), textSize = 16.sp)
        Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconButton(onClick = { dialog = "category" }, modifier = Modifier.size(36.dp).background(Golden.copy(alpha = .32f), CircleShape)) {
                            Icon(GoalCategory.entries[category].icon(), stringResource(R.string.category), Modifier.size(22.dp), tint = Plum)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.goal_name), color = MutedPurple, fontSize = 11.sp)
                            BasicTextField(title, { title = it; formError = false }, Modifier.fillMaxWidth().semantics { contentDescription = nameLabel }, singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Plum, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                                decorationBox = { inner ->
                                    if (title.isEmpty()) Text(stringResource(R.string.goal_hint), color = MutedPurple, fontSize = 16.sp)
                                    inner()
                                })
                        }
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Column(Modifier.padding(bottom = 7.dp)) {
                        EditorField(stringResource(R.string.editor_location), placeName.ifBlank { stringResource(R.string.editor_choose_place) }, Icons.Rounded.LocationOn,
                            outlined = false, onClick = { dialog = "location" })
                        MapPreview(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(90.dp), onOpen = { dialog = "location" })
                    }
                }
                EditorField(stringResource(R.string.editor_start_time), timeLabel(time), Icons.Rounded.Schedule, onClick = openTime)
                EditorField(stringResource(R.string.editor_allowed_window),
                    "${timeLabel(time.minusMinutes(before.toLongOrNull() ?: 0))} – ${timeLabel(time.plusMinutes(after.toLongOrNull() ?: 0))}",
                    Icons.Rounded.Schedule, onClick = { dialog = "window" })
                val repeatValue = if (repeating) DayOfWeek.entries.filter { daysMask and (1 shl it.ordinal) != 0 }
                    .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) } else stringResource(R.string.editor_once)
                EditorField(stringResource(R.string.editor_repeat), repeatValue, Icons.Rounded.CalendarMonth, onClick = { dialog = "repeat" })
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Column {
                        EditorSwitch(stringResource(R.string.editor_photo), photo, Icons.Rounded.PhotoCamera,
                            onHelp = { help = R.string.photo_description }) { photo = it; if (!it) ai = false }
                        HorizontalDivider(Modifier.padding(horizontal = 10.dp), color = SoftPurple)
                        EditorSwitch(stringResource(R.string.editor_ai), ai, Icons.Rounded.AutoAwesome, enabled = photo,
                            onHelp = { help = R.string.ai_description }) { ai = it }
                    }
                }
                if (formError) Notice(stringResource(R.string.form_error), error = true)
                Button(onClick = {
                    val result = runCatching {
                    require(!repeating || daysMask != 0)
                    Goal(id, title.trim(), GoalCategory.entries[category],
                        Place(placeName.trim(), latitude.toDouble(), longitude.toDouble(), radius.toInt()), date, time,
                        goal?.zoneId ?: ZoneId.systemDefault(),
                        if (repeating) DayOfWeek.entries.filter { daysMask and (1 shl it.ordinal) != 0 }.toSet() else emptySet(),
                        before.toInt(), after.toInt(), photo, ai, goal?.paused ?: false)
                }
                result.onSuccess(onSave).onFailure { formError = true }
                }, enabled = !state.saving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Golden, contentColor = Plum)) {
                    Icon(Icons.Rounded.Save, null, Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(if (state.saving) R.string.saving else R.string.save_goal), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                if (goal != null) TextButton(onClick = { onPause(goal); onBack() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (goal.paused) R.string.resume_goal else R.string.pause_goal))
                }
            }
        }
    }
    dialog?.let { active ->
        AlertDialog(onDismissRequest = { dialog = null },
            title = { Text(stringResource(when (active) { "category" -> R.string.category; "location" -> R.string.place; "window" -> R.string.window; else -> R.string.schedule })) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (active) {
                        "category" -> GoalCategory.entries.forEach { value ->
                            Row(Modifier.fillMaxWidth().clickable { category = value.ordinal; dialog = null }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(category == value.ordinal, { category = value.ordinal; dialog = null })
                                Icon(value.icon(), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp)); Text(stringResource(value.label()))
                            }
                        }
                        "location" -> {
                            OutlinedTextField(placeName, { placeName = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.place_name)) }, singleLine = true)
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
                            }, enabled = !locating, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.MyLocation, null); Spacer(Modifier.width(8.dp))
                                Text(stringResource(if (locating) R.string.checking_location else R.string.current_location))
                            }
                            OutlinedTextField(latitude, { latitude = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.latitude)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
                            OutlinedTextField(longitude, { longitude = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.longitude)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
                            OutlinedTextField(radius, { radius = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.radius)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            locationError?.let { Notice(stringResource(it.label()), error = true) }
                        }
                        "window" -> {
                            OutlinedTextField(before, { before = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.minutes_before)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            OutlinedTextField(after, { after = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.minutes_after)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        else -> {
                            Row(Modifier.fillMaxWidth().toggleable(repeating, role = Role.Switch, onValueChange = { repeating = it }), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.repeat), Modifier.weight(1f)); Switch(repeating, null)
                            }
                            if (repeating) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    DayOfWeek.entries.forEach { day ->
                                        val bit = 1 shl day.ordinal
                                        FilterChip(daysMask and bit != 0, { daysMask = daysMask xor bit }, label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) })
                                    }
                                }
                            }
                            OutlinedButton(onClick = { openDate() }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text(dateLabel(date))
                            }
                            Text(stringResource(R.string.timezone, goal?.zoneId?.id ?: ZoneId.systemDefault().id), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.editor_done)) } })
    }
    help?.let { message ->
        AlertDialog(onDismissRequest = { help = null }, text = { Text(stringResource(message)) },
            confirmButton = { TextButton(onClick = { help = null }) { Text(stringResource(R.string.editor_done)) } })
    }
}

@Composable
private fun EditorField(label: String, value: String, icon: ImageVector, outlined: Boolean = true, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        border = if (outlined) BorderStroke(1.dp, SoftPurple) else null, color = Color.White) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).background(SoftPurple.copy(alpha = .65f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(23.dp), tint = MutedPurple)
            }
            Column(Modifier.weight(1f)) {
                Text(label, color = MutedPurple, fontSize = 11.sp)
                Text(value, color = Plum, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(22.dp), tint = Plum)
        }
    }
}

@Composable
private fun EditorSwitch(title: String, checked: Boolean, icon: ImageVector, enabled: Boolean = true, onHelp: () -> Unit, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChecked)
        .heightIn(min = 40.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(32.dp).background(if (icon == Icons.Rounded.PhotoCamera) Golden.copy(alpha = .18f) else SoftPurple.copy(alpha = .65f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (icon == Icons.Rounded.PhotoCamera) Golden else MutedPurple)
        }
        Text(title, Modifier.weight(1f), fontSize = 12.sp, color = if (enabled) Plum else MutedPurple)
        IconButton(onClick = onHelp, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Rounded.HelpOutline, stringResource(R.string.editor_help), Modifier.size(16.dp), tint = MutedPurple)
        }
        Switch(checked, null, enabled = enabled, modifier = Modifier.scale(.72f).width(42.dp),
            colors = SwitchDefaults.colors(checkedTrackColor = Golden, checkedThumbColor = Color.White, checkedBorderColor = Golden))
    }
}
