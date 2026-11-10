package hk.hku.hopin.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun GoalEditorScreen(goal: Goal?, state: MainState, onBack: () -> Unit, onSave: (Goal) -> Unit,
    onPause: (Goal) -> Unit, requestLocation: (onGranted: () -> Unit) -> Unit,
    currentLocation: suspend () -> LocationEvidence, onSavePlace: (Place) -> Unit) {
    val context = LocalContext.current
    val locale = currentLocale()
    val today = state.now.atZone(ZoneId.systemDefault()).toLocalDate()
    var id by rememberSaveable { mutableStateOf(goal?.id ?: UUID.randomUUID().toString()) }
    var title by rememberSaveable { mutableStateOf(goal?.title.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(goal?.category?.id ?: GoalCategory.STUDY.id) }
    var newCategoryName by rememberSaveable { mutableStateOf("") }
    var newCategoryIcon by rememberSaveable { mutableStateOf("star") }
    var newCategoryColor by rememberSaveable { mutableLongStateOf(0xFF806091) }
    var newCategoryId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var creatingCategory by rememberSaveable { mutableStateOf(false) }
    val category = if (categoryId == newCategoryId) GoalCategory(newCategoryId, newCategoryName.trim().ifBlank { context.getString(R.string.category) }, newCategoryIcon, newCategoryColor)
        else state.snapshot.categories.firstOrNull { it.id == categoryId } ?: state.snapshot.categories.first()
    var placeName by rememberSaveable { mutableStateOf(goal?.place?.name.orEmpty()) }
    var latitude by rememberSaveable { mutableStateOf(goal?.place?.latitude?.toString().orEmpty()) }
    var longitude by rememberSaveable { mutableStateOf(goal?.place?.longitude?.toString().orEmpty()) }
    var radius by rememberSaveable { mutableStateOf((goal?.place?.radiusMeters ?: GoalDefaults.RADIUS_METERS).toString()) }
    var dateText by rememberSaveable { mutableStateOf((goal?.startDate ?: today).toString()) }
    var timeText by rememberSaveable { mutableStateOf((goal?.time ?: LocalTime.now().withSecond(0).withNano(0)).toString()) }
    var recurrenceName by rememberSaveable { mutableStateOf((goal?.recurrence ?: Recurrence.ONCE).name) }
    val recurrence = Recurrence.valueOf(recurrenceName)
    val repeating = recurrence != Recurrence.ONCE
    var repeatInterval by rememberSaveable { mutableStateOf((goal?.repeatInterval ?: 1).toString()) }
    var endDateText by rememberSaveable { mutableStateOf(goal?.endDate?.toString().orEmpty()) }
    var reminderEnabled by rememberSaveable { mutableStateOf(goal?.reminderEnabled ?: true) }
    var reminderBefore by rememberSaveable { mutableStateOf((goal?.reminderMinutesBefore ?: GoalDefaults.MINUTES_BEFORE).toString()) }
    var daysMask by rememberSaveable { mutableIntStateOf(goal?.weekdays?.fold(0) { mask, day -> mask or (1 shl day.ordinal) } ?: 0) }
    var before by rememberSaveable { mutableStateOf((goal?.minutesBefore ?: GoalDefaults.MINUTES_BEFORE).toString()) }
    var after by rememberSaveable { mutableStateOf((goal?.minutesAfter ?: GoalDefaults.MINUTES_AFTER).toString()) }
    var photo by rememberSaveable { mutableStateOf(goal?.requirePhoto ?: false) }
    var ai by rememberSaveable { mutableStateOf(goal?.requireAi ?: false) }
    var sharePhoto by rememberSaveable { mutableStateOf(goal?.shareCheckInPhoto ?: false) }
    var pledge by rememberSaveable { mutableStateOf(goal?.pledge.orEmpty()) }
    var customReminder by rememberSaveable { mutableStateOf((goal?.reminderMinutesBefore ?: GoalDefaults.MINUTES_BEFORE) !in listOf(0, 5, 15, 30, 60, 1440)) }
    var formError by rememberSaveable { mutableStateOf(false) }
    val nameLabel = stringResource(R.string.goal_name)
    val pledgeLabel = stringResource(R.string.editor_pledge)
    val date = LocalDate.parse(dateText)
    val time = LocalTime.parse(timeText)

    var dialog by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf<Int?>(null) }
    fun fields() = listOf(title, categoryId, placeName, latitude, longitude, radius, dateText, timeText,
        recurrenceName, repeatInterval, endDateText, reminderEnabled.toString(), reminderBefore, daysMask.toString(),
        before, after, photo.toString(), ai.toString(), sharePhoto.toString(), pledge, newCategoryName, newCategoryIcon, newCategoryColor.toString())
    val initialFields = rememberSaveable { fields() }
    var dialogFields by remember { mutableStateOf<List<String>?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    fun restore(values: List<String>) {
        title = values[0]; categoryId = values[1]; placeName = values[2]; latitude = values[3]; longitude = values[4]
        radius = values[5]; dateText = values[6]; timeText = values[7]; recurrenceName = values[8]; repeatInterval = values[9]
        endDateText = values[10]; reminderEnabled = values[11].toBoolean(); reminderBefore = values[12]; customReminder = reminderBefore.toIntOrNull() !in listOf(0, 5, 15, 30, 60, 1440); daysMask = values[13].toInt()
        before = values[14]; after = values[15]; photo = values[16].toBoolean(); ai = values[17].toBoolean()
        sharePhoto = values[18].toBoolean(); pledge = values[19]
        newCategoryName = values[20]; newCategoryIcon = values[21]; newCategoryColor = values[22].toLong()
    }
    fun openDialog(value: String) { dialogFields = fields(); if (value == "category") creatingCategory = categoryId == newCategoryId; dialog = value }
    fun closeDialog() {
        if (dialogFields != fields()) discardDialog = true else { dialog = null; creatingCategory = false }
    }
    fun leaveEditor() { if (fields() != initialFields) confirmDiscard = true else onBack() }
    BackHandler(enabled = dialog == null) { leaveEditor() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = { leaveEditor() }, modifier = Modifier.align(Alignment.CenterStart).size(40.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
            }
            Text(stringResource(if (goal == null) R.string.new_goal else R.string.edit_goal),
                style = MaterialTheme.typography.titleLarge)
        }
        CompanionBanner(stringResource(R.string.editor_intro), Modifier.fillMaxWidth().height(60.dp), textSize = 16.sp)
        if (goal != null && goal.recurrence != Recurrence.ONCE) Text(stringResource(R.string.future_checkins_edit),
            Modifier.padding(vertical = 8.dp), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
        Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Flag, null, Modifier.size(24.dp), tint = MutedPurple)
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
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(24.dp), tint = MutedPurple)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.editor_pledge), color = MutedPurple, fontSize = 11.sp)
                            BasicTextField(pledge, { pledge = it; formError = false }, Modifier.fillMaxWidth().semantics { contentDescription = pledgeLabel }, singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Plum, fontSize = 16.sp),
                                decorationBox = { inner ->
                                    if (pledge.isEmpty()) Text(stringResource(R.string.editor_pledge_hint), color = MutedPurple, fontSize = 16.sp)
                                    inner()
                                })
                        }
                    }
                }
                EditorField(stringResource(R.string.category), category.displayName(), category.icon(), onClick = { openDialog("category") })
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Column(Modifier.padding(bottom = if (latitude.toDoubleOrNull() != null && longitude.toDoubleOrNull() != null) 12.dp else 0.dp)) {
                        EditorField(stringResource(R.string.editor_location), placeName.ifBlank { stringResource(R.string.editor_choose_place) }, Icons.Rounded.LocationOn,
                            outlined = false, onClick = { openDialog("location") })
                        if (latitude.toDoubleOrNull() != null && longitude.toDoubleOrNull() != null) {
                            MapPreview(Place(placeName.ifBlank { context.getString(R.string.place) }, latitude.toDouble(), longitude.toDouble(), radius.toIntOrNull()?.takeIf { it > 0 } ?: GoalDefaults.RADIUS_METERS),
                                Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(90.dp), onOpen = { openDialog("location") }, onLocate = { openDialog("location") })
                        }
                    }
                }
                EditorField(stringResource(R.string.editor_schedule),
                    stringResource(R.string.editor_schedule_summary, timeLabel(time),
                        timeLabel(time.minusMinutes(before.toLongOrNull() ?: 0)), timeLabel(time.plusMinutes(after.toLongOrNull() ?: 0))),
                    Icons.Rounded.Schedule, onClick = { openDialog("schedule") })
                val repeatValue = (if (repeating && repeatInterval.toIntOrNull() != 1)
                    stringResource(R.string.repeat_interval_summary, repeatInterval.toIntOrNull() ?: 1, stringResource(recurrence.unitLabel()))
                    else stringResource(recurrence.label())) + if (recurrence == Recurrence.WEEKLY)
                    " · " + DayOfWeek.entries.filter { daysMask and (1 shl it.ordinal) != 0 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) } else ""
                EditorField(stringResource(R.string.editor_repeat), repeatValue, Icons.Rounded.EventRepeat, onClick = { openDialog("repeat") })
                EditorField(stringResource(R.string.editor_start_date), dateLabel(date), Icons.Rounded.CalendarToday, onClick = { openDialog("date") })
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Column {
                        EditorSwitch(stringResource(R.string.goal_reminder), reminderEnabled, Icons.Rounded.Notifications,
                            onHelp = { help = R.string.goal_reminder_help }) { reminderEnabled = it }
                        if (reminderEnabled) EditorField(stringResource(R.string.goal_reminder_timing),
                            stringResource(R.string.goal_minutes_before, reminderBefore.toIntOrNull() ?: 0), Icons.Rounded.NotificationsActive,
                            outlined = false, onClick = { openDialog("reminder") })
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SoftPurple), color = Color.White) {
                    Column {
                        EditorSwitch(stringResource(R.string.editor_photo), photo, Icons.Rounded.PhotoCamera,
                            onHelp = { help = R.string.photo_description }) { photo = it; if (!it) ai = false }
                        HorizontalDivider(Modifier.padding(horizontal = 10.dp), color = SoftPurple)
                        EditorSwitch(stringResource(R.string.editor_ai), ai, Icons.Rounded.AutoAwesome, enabled = photo,
                            onHelp = { help = R.string.ai_description }) { ai = it }
                        HorizontalDivider(Modifier.padding(horizontal = 10.dp), color = SoftPurple)
                        EditorSwitch(stringResource(R.string.editor_share_photo), sharePhoto, Icons.Rounded.Photo,
                            onHelp = { help = R.string.photo_description }) { sharePhoto = it }
                    }
                }
                if (formError) Notice(stringResource(R.string.form_error), error = true)
                Button(onClick = {
                    val result = runCatching {
                    require(recurrence != Recurrence.WEEKLY || daysMask != 0)
                    require(categoryId != newCategoryId || newCategoryName.isNotBlank())
                    Goal(id, title.trim(), category,
                        Place(placeName.trim(), latitude.toDouble(), longitude.toDouble(), radius.toInt()), date, time,
                        goal?.zoneId ?: ZoneId.systemDefault(),
                        if (recurrence == Recurrence.WEEKLY) DayOfWeek.entries.filter { daysMask and (1 shl it.ordinal) != 0 }.toSet() else emptySet(),
                        before.toInt(), after.toInt(), photo, ai, goal?.paused ?: false, recurrence, repeatInterval.toInt(),
                        endDateText.takeIf { it.isNotBlank() }?.let(LocalDate::parse), reminderEnabled, reminderBefore.toInt(),
                        pledge.trim(), sharePhoto)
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
    dialog?.takeUnless { it == "location" || it == "date" || it == "endDate" }?.let { active ->
        AlertDialog(onDismissRequest = { closeDialog() }, containerColor = Color.White,
            title = { Text(stringResource(when (active) { "category" -> R.string.category; "location" -> R.string.place; "schedule" -> R.string.editor_schedule; "reminder" -> R.string.goal_reminder; else -> R.string.schedule })) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (active) {
                        "category" -> {
                            state.snapshot.categories.forEach { value ->
                                Row(Modifier.fillMaxWidth().clickable { categoryId = value.id; creatingCategory = false }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(categoryId == value.id, { categoryId = value.id; creatingCategory = false })
                                    Icon(value.icon(), null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp)); Text(value.displayName())
                                }
                            }
                            TextButton(onClick = { creatingCategory = true }) { Text(stringResource(R.string.catalog_add_category)) }
                            if (creatingCategory) {
                                OutlinedTextField(newCategoryName, { newCategoryName = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.catalog_name)) }, singleLine = true)
                                LazyVerticalGrid(GridCells.Adaptive(56.dp), Modifier.fillMaxWidth().height(180.dp)) {
                                    items(categoryIcons, key = { it.key }) { option ->
                                        FilledTonalIconButton(onClick = { newCategoryIcon = option.key }, colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = if (newCategoryIcon == option.key) Color(newCategoryColor).copy(alpha = .2f) else Color.Transparent)) {
                                            Icon(option.image, stringResource(option.label), tint = Color(newCategoryColor))
                                        }
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0xFF806091, 0xFF426C9D, 0xFF347366, 0xFFB26B29, 0xFFB45467, 0xFF706A42).forEach { color ->
                                        FilledIconButton(onClick = { newCategoryColor = color }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(color))) {
                                            if (newCategoryColor == color) Icon(Icons.Rounded.Check, stringResource(R.string.catalog_selected))
                                        }
                                    }
                                }
                            }
                        }
                        "reminder" -> {
                            Text(stringResource(R.string.goal_reminder_help))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0, 5, 15, 30, 60, 1440).forEach { minutes ->
                                    FilterChip(!customReminder && reminderBefore.toIntOrNull() == minutes,
                                        { reminderBefore = minutes.toString(); customReminder = false },
                                        label = { Text(reminderPresetLabel(minutes)) }, colors = scheduleChipColors())
                                }
                                FilterChip(customReminder, { customReminder = true },
                                    label = { Text(stringResource(R.string.schedule_custom)) }, colors = scheduleChipColors())
                            }
                            if (customReminder) OutlinedTextField(reminderBefore, { reminderBefore = it }, Modifier.fillMaxWidth(),
                                label = { Text(stringResource(R.string.minutes_before)) }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        "schedule" -> GoalScheduleEditor(date, time, before, after,
                            onTime = { timeText = it.toString() }, onBefore = { before = it }, onAfter = { after = it })
                        else -> {
                            Recurrence.entries.forEach { option ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    recurrenceName = option.name
                                    if (option == Recurrence.WEEKLY && daysMask == 0) daysMask = 1 shl date.dayOfWeek.ordinal
                                }, verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(option == recurrence, { recurrenceName = option.name; if (option == Recurrence.WEEKLY && daysMask == 0) daysMask = 1 shl date.dayOfWeek.ordinal })
                                    Text(stringResource(option.label()))
                                }
                            }
                            if (repeating) {
                                OutlinedTextField(repeatInterval, { repeatInterval = it }, Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.repeat_every)) }, suffix = { Text(stringResource(recurrence.unitLabel())) },
                                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                if (recurrence == Recurrence.WEEKLY) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    DayOfWeek.entries.forEach { day ->
                                        val bit = 1 shl day.ordinal
                                        FilterChip(daysMask and bit != 0, { daysMask = daysMask xor bit }, label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) }, colors = scheduleChipColors())
                                    }
                                }
                                if (recurrence == Recurrence.MONTHLY || recurrence == Recurrence.YEARLY) Text(stringResource(R.string.repeat_missing_date), style = MaterialTheme.typography.bodySmall)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.repeat_end_date), Modifier.weight(1f))
                                    Switch(endDateText.isNotBlank(), { endDateText = if (it) date.plusMonths(1).toString() else "" })
                                }
                                if (endDateText.isNotBlank()) OutlinedButton(onClick = {
                                    dialog = "endDate"
                                }, modifier = Modifier.fillMaxWidth()) { Text(dateLabel(LocalDate.parse(endDateText))) }
                            }
                            Text(stringResource(R.string.timezone, goal?.zoneId?.id ?: ZoneId.systemDefault().id), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { if (creatingCategory && newCategoryName.isNotBlank()) categoryId = newCategoryId; creatingCategory = false; dialog = null }, enabled = !creatingCategory || newCategoryName.isNotBlank()) { Text(stringResource(R.string.editor_done)) } },
            dismissButton = { TextButton(onClick = { closeDialog() }) { Text(stringResource(R.string.catalog_cancel)) } })
    }
    var dismissPlacePicker by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (dialog == "location") androidx.compose.ui.window.Dialog(onDismissRequest = { dismissPlacePicker?.invoke() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = Lavender) {
            val initial = if (latitude.toDoubleOrNull() != null && longitude.toDoubleOrNull() != null)
                Place(placeName.ifBlank { context.getString(R.string.place) }, latitude.toDouble(), longitude.toDouble(), radius.toIntOrNull()?.takeIf { it > 0 } ?: GoalDefaults.RADIUS_METERS) else null
            PlacePickerScreen(initial, state.snapshot.savedPlaces, { closeDialog() }, requestLocation, currentLocation, onDismissReady = { dismissPlacePicker = it },
                onSelect = { place, save ->
                    placeName = place.name; latitude = place.latitude.toString(); longitude = place.longitude.toString(); radius = place.radiusMeters.toString()
                    if (save) onSavePlace(place)
                    dialog = null
                })
        }
    }
    if (dialog == "date" || dialog == "endDate") {
        val editingEnd = dialog == "endDate"
        val selected = if (editingEnd) LocalDate.parse(endDateText) else date
        val picker = rememberDatePickerState(initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        var discardDate by remember { mutableStateOf(false) }
        fun closeDate() {
            val original = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            if (picker.selectedDateMillis != original) discardDate = true else dialog = if (editingEnd) "repeat" else null
        }
        DatePickerDialog(onDismissRequest = { closeDate() }, confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { millis ->
                    val chosen = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    if (editingEnd) endDateText = chosen else dateText = chosen
                }
                dialog = if (editingEnd) "repeat" else null
            }) { Text(stringResource(R.string.editor_done)) }
        }, dismissButton = { TextButton(onClick = { closeDate() }) { Text(stringResource(R.string.catalog_cancel)) } }) {
            DatePicker(picker, modifier = Modifier.fillMaxWidth())
        }
        if (discardDate) AlertDialog(onDismissRequest = { discardDate = false },
            title = { Text(stringResource(R.string.editor_discard_title)) }, text = { Text(stringResource(R.string.editor_discard_message)) },
            confirmButton = { TextButton(onClick = { discardDate = false; dialog = if (editingEnd) "repeat" else null }) { Text(stringResource(R.string.editor_discard)) } },
            dismissButton = { TextButton(onClick = { discardDate = false }) { Text(stringResource(R.string.editor_keep_editing)) } })
    }
    if (confirmDiscard || discardDialog) AlertDialog(onDismissRequest = { confirmDiscard = false; discardDialog = false },
        title = { Text(stringResource(R.string.editor_discard_title)) },
        text = { Text(stringResource(R.string.editor_discard_message)) },
        confirmButton = { TextButton(onClick = {
            if (discardDialog) { dialogFields?.let(::restore); dialog = null; creatingCategory = false; discardDialog = false }
            else { confirmDiscard = false; onBack() }
        }) { Text(stringResource(R.string.editor_discard)) } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false; discardDialog = false }) { Text(stringResource(R.string.editor_keep_editing)) } })
    help?.let { message ->
        AlertDialog(onDismissRequest = { help = null }, containerColor = Color.White, text = { Text(stringResource(message)) },
            confirmButton = { TextButton(onClick = { help = null }) { Text(stringResource(R.string.editor_done)) } })
    }
}

@Composable
private fun EditorField(label: String, value: String, icon: ImageVector, outlined: Boolean = true, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        border = if (outlined) BorderStroke(1.dp, SoftPurple) else null, color = Color.White) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(24.dp), tint = MutedPurple)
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
        .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = MutedPurple)
        Text(title, Modifier.weight(1f), fontSize = 14.sp, color = if (enabled) Plum else MutedPurple)
        IconButton(onClick = onHelp, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.HelpOutline, stringResource(R.string.editor_help), Modifier.size(16.dp), tint = MutedPurple)
        }
        Switch(checked, null, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Golden, checkedThumbColor = Color.White, checkedBorderColor = Golden))
    }
}

private fun Recurrence.label(): Int = when (this) {
    Recurrence.ONCE -> R.string.editor_once
    Recurrence.DAILY -> R.string.repeat_daily
    Recurrence.WEEKLY -> R.string.repeat_weekly
    Recurrence.MONTHLY -> R.string.repeat_monthly
    Recurrence.YEARLY -> R.string.repeat_yearly
}
private fun Recurrence.unitLabel(): Int = when (this) {
    Recurrence.DAILY -> R.string.repeat_days
    Recurrence.WEEKLY -> R.string.repeat_weeks
    Recurrence.MONTHLY -> R.string.repeat_months
    Recurrence.YEARLY -> R.string.repeat_years
    Recurrence.ONCE -> R.string.repeat_days
}

@Composable
private fun scheduleChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color.White, labelColor = Plum, selectedContainerColor = Golden,
    selectedLabelColor = Plum, selectedLeadingIconColor = Plum)

@Composable
private fun durationPresetLabel(minutes: Int): String = when {
    minutes == 0 -> stringResource(R.string.schedule_exact_time)
    minutes % 60 == 0 -> stringResource(R.string.schedule_hours, minutes / 60)
    else -> stringResource(R.string.schedule_minutes, minutes)
}

@Composable
private fun reminderPresetLabel(minutes: Int): String = when (minutes) {
    0 -> stringResource(R.string.reminder_at_time)
    1440 -> stringResource(R.string.reminder_day_before)
    else -> stringResource(R.string.reminder_before_preset, durationPresetLabel(minutes))
}
