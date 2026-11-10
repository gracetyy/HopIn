package hk.hku.hopin.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.platform.PhotoFiles
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.io.File
import kotlin.math.roundToInt

@Composable
fun CheckInScreen(occurrence: Occurrence?, state: MainState, checkIn: CheckInState,
    onBack: () -> Unit, onEdit: (Goal) -> Unit, onHistory: () -> Unit,
    onLocate: () -> Unit, onPhoto: (String) -> Unit, onSubmit: () -> Unit,
    onCancel: () -> Unit, onError: (AppError) -> Unit, startOnOpen: Boolean = false, onPhotoStarted: () -> Unit = {}) {
    val context = LocalContext.current
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var captureRequested by rememberSaveable { mutableStateOf(false) }
    var photoBaseline by remember { mutableStateOf<CheckInEvidence?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri?.let(Uri::parse)
        pendingUri = null
        if (success && uri != null) {
            val path = PhotoFiles.localPath(context, uri)
            if (File(path).length() > 0) onPhoto(path) else onError(AppError.CAMERA)
        } else {
            uri?.let { File(PhotoFiles.localPath(context, it)).delete() }
            onCancel()
        }
    }
    if (occurrence == null) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PageHeading(stringResource(R.string.check_in), onBack = onBack)
            Notice(stringResource(R.string.error_missing), error = true)
        }
        return
    }
    val completion = state.snapshot.completions.firstOrNull { it.occurrence.id == occurrence.id }
    val status = occurrence.status(state.now, completion != null)
    val success = checkIn.phase == CheckInPhase.SUCCESS || completion != null
    val evidence = completion?.evidence ?: checkIn.evidence
    val busy = checkIn.phase in setOf(CheckInPhase.LOCATING, CheckInPhase.CAPTURING, CheckInPhase.VERIFYING, CheckInPhase.SAVING)
    val eligibility = evidence?.let { CheckInPolicy.evaluate(occurrence, it) }
    val basicIssues = eligibility?.issues?.filter { it !in setOf(CheckInIssue.PHOTO_REQUIRED, CheckInIssue.AI_PENDING,
        CheckInIssue.AI_REJECTED, CheckInIssue.AI_UNAVAILABLE) }.orEmpty()
    val resultIssues = (basicIssues + checkIn.eligibility?.issues.orEmpty()).distinct()
    val capturedPhotoReady = occurrence.goal.requirePhoto && evidence?.photoPath != null && basicIssues.isEmpty()
    val closed = status == OccurrenceStatus.MISSED && !capturedPhotoReady
    val hasProblem = !success && (checkIn.error != null || resultIssues.isNotEmpty() || closed)
    val takePhoto = {
        photoBaseline = checkIn.evidence
        captureRequested = true
        onLocate()
    }
    var started by rememberSaveable(occurrence.id) { mutableStateOf(false) }
    LaunchedEffect(startOnOpen, occurrence.id) {
        if (startOnOpen && !started && !success && status == OccurrenceStatus.AVAILABLE) {
            started = true
            if (occurrence.goal.requirePhoto) takePhoto() else onLocate()
        }
    }
    LaunchedEffect(captureRequested, checkIn.phase, checkIn.evidence, checkIn.error) {
        if (captureRequested && checkIn.error != null) captureRequested = false
        if (captureRequested && checkIn.phase == CheckInPhase.READY && checkIn.evidence?.location != null && checkIn.evidence != photoBaseline) {
            captureRequested = false
            if (status == OccurrenceStatus.AVAILABLE && basicIssues.isEmpty()) try {
                val uri = PhotoFiles.create(context)
                pendingUri = uri.toString()
                onPhotoStarted()
                camera.launch(uri)
            } catch (_: Exception) { onError(AppError.CAMERA) }
        }
    }
    val openMap = rememberOpenPlace(occurrence.goal.place)
    var actionsOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)) {
        BrandHeader(occurrence.date)
        CompanionBanner(stringResource(when {
            success -> R.string.checkin_visual_success_banner
            closed -> R.string.issue_closed
            hasProblem -> R.string.checkin_visual_retry_banner
            else -> R.string.checkin_visual_ready_banner
        }), Modifier.fillMaxWidth().height(70.dp), mascotWidth = 172.dp, mascotInset = 30.dp)
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(48.dp).background(if (success) SoftGreen else Golden.copy(alpha = .35f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (success) Icons.Rounded.Check else if (hasProblem) Icons.Rounded.PriorityHigh else occurrence.goal.category.icon(),
                            null, Modifier.size(30.dp), tint = if (success) GoodGreen else ActiveGold)
                    }
                    Text(stringResource(if (success || hasProblem) R.string.checkin_visual_result else R.string.check_in), fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (!success && !closed) {
                        FilledIconButton(
                            onClick = onLocate,
                            enabled = !busy,
                            modifier = Modifier.size(40.dp).border(1.dp, SoftPurple, CircleShape),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Plum),
                        ) {
                            Icon(Icons.Rounded.MyLocation, stringResource(R.string.current_location))
                        }
                    }
                    Box {
                        IconButton(onClick = { actionsOpen = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.checkin_visual_actions)) }
                        DropdownMenu(expanded = actionsOpen, onDismissRequest = { actionsOpen = false }) {
                            if (status == OccurrenceStatus.UPCOMING || status == OccurrenceStatus.AVAILABLE)
                                DropdownMenuItem(text = { Text(stringResource(R.string.edit_goal)) }, onClick = { actionsOpen = false; onEdit(state.snapshot.goals.firstOrNull { it.id == occurrence.goal.id } ?: occurrence.goal) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_map)) }, onClick = { actionsOpen = false; openMap() })
                        }
                    }
                }
                if (!success && !closed && occurrence.goal.requirePhoto) {
                    Surface(onClick = takePhoto, enabled = !busy && status == OccurrenceStatus.AVAILABLE,
                        shape = RoundedCornerShape(16.dp), color = Golden.copy(alpha = .16f), modifier = Modifier.fillMaxWidth()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (evidence?.photoPath != null) PhotoImage(evidence.photoPath, Modifier.fillMaxWidth().height(116.dp), Icons.Rounded.PhotoCamera)
                            else Icon(Icons.Rounded.PhotoCamera, null, Modifier.padding(14.dp).size(48.dp), tint = MutedPurple)
                            Text(stringResource(if (evidence?.photoPath == null) R.string.take_photo_check_in else R.string.retake_photo),
                                fontWeight = FontWeight.Bold, color = Plum)
                        }
                    }
                } else if (success || status == OccurrenceStatus.MISSED || evidence?.photoPath != null) {
                    PhotoImage(evidence?.photoPath, Modifier.fillMaxWidth().height(116.dp), occurrence.goal.category.icon())
                } else {
                    MapPreview(occurrence.goal.place, Modifier.fillMaxWidth().height(148.dp), onLocate = { if (!busy && status == OccurrenceStatus.AVAILABLE) onLocate() }, deviceLocation = evidence?.location)
                }
                Text(when {
                    success -> stringResource(R.string.success_title)
                    closed -> stringResource(R.string.issue_closed)
                    hasProblem -> stringResource(R.string.checkin_visual_almost)
                    else -> occurrence.goal.title
                }, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Plum)
                if (success) {
                    Text(stringResource(if (checkIn.duplicate) R.string.already_completed else R.string.success_description), color = MutedPurple)
                } else if (hasProblem && !closed) {
                    Text(stringResource(R.string.checkin_visual_retry_description), color = MutedPurple, fontSize = 14.sp, lineHeight = 18.sp)
                } else if (!closed) {
                    Text(stringResource(R.string.checkin_description), color = MutedPurple, fontSize = 14.sp, lineHeight = 18.sp)
                }
                if (success) Text(occurrence.goal.title, color = MutedPurple, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                if (!success) {
                    checkIn.error?.let { CheckInDetail(Icons.Rounded.ErrorOutline, stringResource(it.label()), warning = true) }
                    evidence?.location?.let { location ->
                        val distance = occurrence.goal.place.distanceMeters(location.latitude, location.longitude)
                        CheckInDetail(Icons.Rounded.LocationOn,
                            stringResource(R.string.location_distance, distance.roundToInt(), location.accuracyMeters.roundToInt()),
                            if (CheckInIssue.OUTSIDE_RADIUS in resultIssues) stringResource(R.string.issue_distance) else occurrence.goal.place.name,
                            warning = CheckInIssue.OUTSIDE_RADIUS in resultIssues)
                    }
                    resultIssues.filterNot { it == CheckInIssue.OUTSIDE_RADIUS && evidence?.location != null }.forEach { issue -> CheckInDetail(Icons.Rounded.Info, stringResource(issue.label()), warning = true) }
                    if (status == OccurrenceStatus.UPCOMING && CheckInIssue.TOO_EARLY !in resultIssues)
                        CheckInDetail(Icons.Rounded.Schedule, stringResource(R.string.issue_too_early), warning = true)
                    if (closed && CheckInIssue.WINDOW_CLOSED !in resultIssues)
                        CheckInDetail(Icons.Rounded.Schedule, stringResource(R.string.issue_closed), warning = true)
                }
                CheckInDetail(Icons.Rounded.Schedule,
                    if (hasProblem) stringResource(R.string.window) else dateLabel(occurrence.date) + " · " + timeLabel(occurrence.scheduledAt, occurrence.goal.zoneId),
                    stringResource(R.string.window_description, timeLabel(occurrence.opensAt, occurrence.goal.zoneId), timeLabel(occurrence.closesAt, occurrence.goal.zoneId)))
                if (success || evidence?.location == null) {
                    CheckInDetail(Icons.Rounded.LocationOn, occurrence.goal.place.name,
                        stringResource(if (occurrence.goal.requirePhoto) R.string.photo_required else R.string.photo_optional))
                }
                if (!success && occurrence.goal.requireAi) Text(stringResource(R.string.ai_required), color = MutedPurple, fontSize = 12.sp)
                if (success) {
                    CheckInAction(stringResource(R.string.view_history), Icons.Rounded.CheckCircle, onClick = onHistory)
                } else if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = MutedPurple, strokeWidth = 2.dp)
                        Text(stringResource(when (checkIn.phase) {
                            CheckInPhase.LOCATING -> R.string.checking_location
                            CheckInPhase.CAPTURING -> R.string.take_photo
                            CheckInPhase.VERIFYING -> R.string.verifying_photo
                            else -> R.string.saving
                        }), Modifier.weight(1f))
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                    }
                } else if (closed) {
                    CheckInAction(stringResource(R.string.view_history), Icons.Rounded.History, onClick = onHistory)
                } else {
                    if (occurrence.goal.requirePhoto) {
                        if (evidence?.photoPath != null && basicIssues.isEmpty()) CheckInAction(stringResource(R.string.retry_photo_check_in),
                            Icons.Rounded.Refresh, enabled = status == OccurrenceStatus.AVAILABLE || capturedPhotoReady, onClick = onSubmit)
                    } else CheckInAction(stringResource(if (evidence == null) R.string.checkin_action else R.string.retry),
                        Icons.Rounded.Check, enabled = status == OccurrenceStatus.AVAILABLE,
                        onClick = if (evidence != null && basicIssues.isEmpty()) onSubmit else onLocate)
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SoftPurple)) {
                    Icon(Icons.Rounded.ArrowBack, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.checkin_visual_back), fontWeight = FontWeight.Bold)
                }

            }
        }
    }
}

@Composable
private fun CheckInDetail(icon: ImageVector, title: String, description: String? = null, warning: Boolean = false) {
    Row(Modifier.fillMaxWidth().background(if (warning) Golden.copy(alpha = .10f) else SoftPurple.copy(alpha = .28f), RoundedCornerShape(14.dp))
        .padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp).background(if (warning) Golden.copy(alpha = .25f) else SoftPurple, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(23.dp), tint = if (warning) ActiveGold else MutedPurple)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Plum, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
            description?.let { Text(it, color = MutedPurple, fontSize = 11.sp, lineHeight = 14.sp) }
        }
    }
}

@Composable
private fun CheckInAction(text: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Golden, contentColor = Plum)) {
        Icon(icon, null, Modifier.size(22.dp)); Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}
