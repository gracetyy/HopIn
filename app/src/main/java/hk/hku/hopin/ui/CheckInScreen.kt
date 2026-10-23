package hk.hku.hopin.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.platform.PhotoFiles
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun CheckInScreen(occurrence: Occurrence?, state: MainState, checkIn: CheckInState,
    onBack: () -> Unit, onEdit: (Goal) -> Unit, onHistory: () -> Unit,
    onLocate: () -> Unit, onPhoto: (String) -> Unit, onSubmit: () -> Unit,
    onCancel: () -> Unit, onError: (AppError) -> Unit) {
    val context = LocalContext.current
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri?.let(Uri::parse)
        pendingUri = null
        if (success && uri != null) {
            val path = PhotoFiles.localPath(context, uri)
            if (File(path).length() > 0) onPhoto(path) else onError(AppError.CAMERA)
        } else {
            uri?.let { File(PhotoFiles.localPath(context, it)).delete() }
            onError(AppError.CAMERA)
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
    val busy = checkIn.phase in setOf(CheckInPhase.LOCATING, CheckInPhase.VERIFYING, CheckInPhase.SAVING)
    val eligibility = evidence?.let { CheckInPolicy.evaluate(occurrence, it) }
    val basicIssues = eligibility?.issues?.filter { it !in setOf(CheckInIssue.PHOTO_REQUIRED, CheckInIssue.AI_PENDING,
        CheckInIssue.AI_REJECTED, CheckInIssue.AI_UNAVAILABLE) }.orEmpty()
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { PageHeading(stringResource(if (success) R.string.success_title else R.string.check_in), onBack = onBack) }
        item {
            HopCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(occurrence.goal.category.icon(), null, Modifier.size(32.dp), tint = MutedPurple)
                    Text(occurrence.goal.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
                StatusPill(status)
                Text(dateLabel(occurrence.date) + " · " + timeLabel(occurrence.scheduledAt, occurrence.goal.zoneId), color = MutedPurple)
                Text(occurrence.goal.place.name, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.window_description, timeLabel(occurrence.opensAt, occurrence.goal.zoneId),
                    timeLabel(occurrence.closesAt, occurrence.goal.zoneId)), color = MutedPurple)
                Text(stringResource(if (occurrence.goal.requirePhoto) R.string.photo_required else R.string.photo_optional), color = MutedPurple)
                if (occurrence.goal.requireAi) Text(stringResource(R.string.ai_required), color = MutedPurple)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onEdit(state.snapshot.goals.firstOrNull { it.id == occurrence.goal.id } ?: occurrence.goal) }) {
                        Icon(Icons.Rounded.Edit, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.edit_goal))
                    }
                    TextButton(onClick = {
                        val place = occurrence.goal.place
                        val uri = Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}(${Uri.encode(place.name)})")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    }) { Text(stringResource(R.string.open_map)) }
                }
            }
        }
        if (success) {
            item { Notice(stringResource(if (checkIn.duplicate) R.string.already_completed else R.string.success_description)) }
            evidence?.photoPath?.let { path -> item { EvidencePhoto(path) } }
            item { PrimaryAction(stringResource(R.string.view_history), onHistory, icon = Icons.Rounded.CheckCircle) }
        } else {
            if (status == OccurrenceStatus.UPCOMING) item { Notice(stringResource(R.string.issue_too_early)) }
            if (status == OccurrenceStatus.MISSED) item { Notice(stringResource(R.string.issue_closed), error = true) }
            item { Text(stringResource(R.string.checkin_description), color = MutedPurple) }
            if (checkIn.error != null) item { Notice(stringResource(checkIn.error.label()), error = true) }
            evidence?.location?.let { location ->
                item {
                    HopCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.location_ready), style = MaterialTheme.typography.titleMedium)
                        val distance = occurrence.goal.place.distanceMeters(location.latitude, location.longitude)
                        Text(stringResource(R.string.location_distance, distance.roundToInt(), location.accuracyMeters.roundToInt()), color = MutedPurple)
                    }
                }
            }
            basicIssues.forEach { issue -> item { Notice(stringResource(issue.label()), error = true) } }
            evidence?.photoPath?.let { path -> item { EvidencePhoto(path) } }
            checkIn.eligibility?.issues?.filterNot { it in basicIssues }?.forEach { issue ->
                item { Notice(stringResource(issue.label()), error = true) }
            }
            if (busy) item {
                HopCard(Modifier.fillMaxWidth()) {
                    CircularProgressIndicator(color = MutedPurple)
                    Text(stringResource(when (checkIn.phase) {
                        CheckInPhase.LOCATING -> R.string.checking_location
                        CheckInPhase.VERIFYING -> R.string.verifying_photo
                        else -> R.string.saving
                    }))
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                }
            } else {
                item {
                    PrimaryAction(stringResource(if (evidence == null) R.string.checkin_action else R.string.retry), onLocate,
                        enabled = status == OccurrenceStatus.AVAILABLE, icon = Icons.Rounded.MyLocation)
                }
                if (occurrence.goal.requirePhoto && evidence != null && basicIssues.isEmpty()) item {
                    PrimaryAction(stringResource(if (evidence.photoPath == null) R.string.take_photo else R.string.retake_photo), {
                        try {
                            val uri = PhotoFiles.create(context)
                            pendingUri = uri.toString()
                            camera.launch(uri)
                        } catch (_: Exception) { onError(AppError.CAMERA) }
                    }, enabled = status == OccurrenceStatus.AVAILABLE, icon = Icons.Rounded.PhotoCamera)
                }
                if (evidence != null) item {
                    PrimaryAction(stringResource(R.string.submit_checkin), onSubmit,
                        enabled = basicIssues.isEmpty() && (!occurrence.goal.requirePhoto || evidence.photoPath != null) &&
                            (status == OccurrenceStatus.AVAILABLE || evidence.photoPath != null), icon = Icons.Rounded.Check)
                }
            }
        }
    }
}

@Composable
private fun EvidencePhoto(path: String) {
    val displayWidth = LocalResources.current.displayMetrics.widthPixels
    val image by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= displayWidth) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
    image?.let { bitmap ->
        Image(bitmap.asImageBitmap(), stringResource(R.string.photo_ready), Modifier.fillMaxWidth().height(220.dp)
            .clip(RoundedCornerShape(24.dp)), contentScale = ContentScale.Crop)
    }
}
