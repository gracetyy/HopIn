package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
import android.net.Uri
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.canhub.cropper.CropImageView
import com.canhub.cropper.CropImageOptions
import java.io.File
import java.util.UUID
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.data.UsernameTakenException
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val profileUsernamePattern = Regex("^[a-z][a-z0-9_]{2,19}$")

@Composable
fun ProfileScreen(snapshot: GoalSnapshot, now: java.time.Instant, onHistory: () -> Unit, onSavedPlaces: () -> Unit,
    onCategories: () -> Unit, onNotifications: () -> Unit, onLanguage: () -> Unit, username: String,
    onSaveName: suspend (String) -> Unit,
    onSignOut: () -> Unit, onDeleteAccount: suspend () -> Unit, avatarPath: String? = null, onSaveAvatar: suspend (String) -> Unit = {}, onDeleteAvatar: suspend () -> Unit = {}) {
    var editing by remember { mutableStateOf(false) }
    var name by remember(username) { mutableStateOf(username) }
    var savingName by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val dismissNameEditor = { if (!savingName) { if (name != username) confirmDiscard = true else editing = false } }
    var confirmDeletion by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var accountInfo by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var savingAvatar by remember { mutableStateOf(false) }
    var deletingAvatar by remember { mutableStateOf(false) }
    var avatarError by remember { mutableStateOf<String?>(null) }
    var viewingAvatar by remember { mutableStateOf(false) }
    var cropUri by remember { mutableStateOf<Uri?>(null) }
    var localPreview by remember { mutableStateOf<File?>(null) }
    val avatarFailure = stringResource(R.string.profile_photo_save_failed)
    val displayedAvatar = if (deletingAvatar) null else localPreview?.path ?: avatarPath
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { avatarError = null; viewingAvatar = false; cropUri = uri }
    }
    val pickAvatar = { avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    DisposableEffect(Unit) { onDispose { localPreview?.delete() } }
    cropUri?.let { uri ->
        AvatarCropDialog(uri, onDismiss = { cropUri = null }, onCropped = { file ->
            cropUri = null
            localPreview = file
            savingAvatar = true
            avatarError = null
            scope.launch {
                try { onSaveAvatar(Uri.fromFile(file).toString()) }
                catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    avatarError = failure.message?.takeIf { it.isNotBlank() } ?: avatarFailure
                } finally {
                    savingAvatar = false
                    localPreview = null
                    file.delete()
                }
            }
        })
    }
    if (viewingAvatar) AvatarViewer(displayedAvatar, savingAvatar, error = avatarError, onDismiss = { viewingAvatar = false },
        onEdit = pickAvatar, onDelete = {
            deletingAvatar = true
            savingAvatar = true
            avatarError = null
            scope.launch {
                try { onDeleteAvatar(); viewingAvatar = false }
                catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    avatarError = failure.message?.takeIf { it.isNotBlank() } ?: avatarFailure
                } finally { savingAvatar = false; deletingAvatar = false }
            }
        })
    val takenMessage = stringResource(R.string.profile_username_taken)
    val saveErrorMessage = stringResource(R.string.profile_username_save_failed)
    val deleteErrorMessage = stringResource(R.string.auth_delete_account_failed)
    Column(Modifier.fillMaxSize().padding(16.dp)) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageHeading(stringResource(R.string.app_name), stringResource(R.string.catalog_profile))
        HopCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { if (displayedAvatar != null) viewingAvatar = true else pickAvatar() }, enabled = !savingAvatar, shape = CircleShape, color = SoftPurple) {
                    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                        if (displayedAvatar == null) {
                            Bunny(Modifier.size(76.dp))
                            Icon(Icons.Rounded.AddAPhoto, stringResource(R.string.profile_edit_photo), Modifier.align(Alignment.BottomEnd).size(24.dp), tint = Plum)
                        } else {
                            PhotoImage(displayedAvatar, Modifier.size(76.dp).clip(CircleShape), Icons.Rounded.Person)
                            Icon(Icons.Rounded.ZoomIn, stringResource(R.string.profile_view_photo), Modifier.align(Alignment.BottomEnd).size(22.dp), tint = Plum)
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(stringResource(R.string.catalog_my_profile), color = MutedPurple)
                    TextButton(onClick = { name = username; nameError = null; editing = true }, contentPadding = PaddingValues(0.dp)) { Text(username, style = MaterialTheme.typography.titleLarge); Spacer(Modifier.width(8.dp)); Icon(Icons.Rounded.Edit, stringResource(R.string.catalog_edit)) }
                }
            }
            if (savingAvatar) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(R.string.profile_photo_saving), style = MaterialTheme.typography.bodySmall, color = MutedPurple) }
            avatarError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileStat(snapshot.completions.size, stringResource(R.string.catalog_checkins), Icons.Rounded.AssignmentTurnedIn, Modifier.weight(1f), true)
                ProfileStat(snapshot.goals.count { goal ->
                    val today = now.atZone(goal.zoneId).toLocalDate()
                    goal.nextDate(today)?.let { date ->
                        date.isAfter(today) || goal.occurrence(date).let { it.closesAt.isAfter(now) && !snapshot.isCompleted(it.id) } || goal.nextDate(today.plusDays(1)) != null
                    } == true
                }, stringResource(R.string.catalog_active_goals), Icons.Rounded.Adjust, Modifier.weight(1f))
                ProfileStat(snapshot.coinBalance, stringResource(R.string.catalog_coins), Icons.Rounded.Toll, Modifier.weight(1f), true)
            }
        }
        HopCard(Modifier.fillMaxWidth()) {
            ProfileLink(R.string.catalog_history, R.string.catalog_history_detail, Icons.Rounded.History, onHistory)
            ProfileLink(R.string.catalog_places, R.string.catalog_places_detail, Icons.Rounded.Bookmark, onSavedPlaces)
            ProfileLink(R.string.catalog_categories, R.string.catalog_categories_detail, Icons.Rounded.GridView, onCategories)
            ProfileLink(R.string.catalog_notifications, R.string.catalog_notifications_detail, Icons.Rounded.Notifications, onNotifications)
            ProfileLink(R.string.catalog_language, R.string.catalog_language_detail, Icons.Rounded.Language, onLanguage)
            ProfileLink(R.string.catalog_account, R.string.catalog_account_detail, Icons.Rounded.Storage) { accountInfo = true }
        }
      }

    }
    if (editing) AlertDialog(onDismissRequest = dismissNameEditor, title = { Text(stringResource(R.string.auth_username)) },
        text = { Column {
            OutlinedTextField(name, { name = it.lowercase(); nameError = null }, singleLine = true,
                label = { Text(stringResource(R.string.auth_username)) },
                supportingText = { Text(stringResource(R.string.auth_username_hint)) },
                isError = nameError != null)
            nameError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } },
        confirmButton = { TextButton(onClick = {
            savingName = true
            scope.launch {
                try { onSaveName(name.trim()); editing = false }
                catch (error: Exception) {
                    if (error is CancellationException) throw error
                    nameError = if (error is UsernameTakenException) takenMessage else error.message ?: saveErrorMessage
                } finally { savingName = false }
            }
        }, enabled = !savingName && profileUsernamePattern.matches(name.trim()) && name.trim() != username) {
            Text(stringResource(R.string.catalog_save))
        } },
        dismissButton = { TextButton(onClick = dismissNameEditor, enabled = !savingName) { Text(stringResource(R.string.catalog_cancel)) } })
    if (accountInfo) androidx.compose.ui.window.Dialog(onDismissRequest = { accountInfo = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = Lavender) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                PageHeading(stringResource(R.string.catalog_account), onBack = { accountInfo = false })
                HopCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.catalog_account_info), color = MutedPurple)
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Rounded.Logout, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.auth_sign_out))
                }
                TextButton(onClick = { deleteError = null; confirmDeletion = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.auth_delete_account), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (confirmDiscard) ProfileDiscardDialog(
        onKeepEditing = { confirmDiscard = false },
        onDiscard = { confirmDiscard = false; editing = false },
    )
    if (confirmSignOut) AlertDialog(
        onDismissRequest = { confirmSignOut = false },
        title = { Text(stringResource(R.string.auth_sign_out)) },
        text = { Text(stringResource(R.string.profile_sign_out_confirm)) },
        confirmButton = { TextButton(onClick = { confirmSignOut = false; onSignOut() }) { Text(stringResource(R.string.auth_sign_out)) } },
        dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.catalog_cancel)) } },
    )
    if (confirmDeletion) AlertDialog(onDismissRequest = { if (!deleting) confirmDeletion = false },
        title = { Text(stringResource(R.string.auth_delete_account)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.auth_delete_account_confirm, username))
            deleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (deleting) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(onClick = {
            deleting = true
            deleteError = null
            scope.launch {
                try { onDeleteAccount(); confirmDeletion = false }
                catch (error: Exception) {
                    if (error is CancellationException) throw error
                    deleteError = error.message ?: deleteErrorMessage
                } finally { deleting = false }
            }
        }, enabled = !deleting) { Text(stringResource(R.string.auth_delete_account), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDeletion = false }, enabled = !deleting) {
            Text(stringResource(R.string.catalog_cancel))
        } })
}

@Composable private fun ProfileStat(value: Int, label: String, icon: ImageVector, modifier: Modifier, gold: Boolean = false) {
    Surface(modifier, color = if (gold) Color(0xFFFFF3DB) else SoftPurple.copy(alpha = .55f), shape = RoundedCornerShape(18.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(28.dp), tint = if (gold) ActiveGold else MutedPurple)
            Text(value.toString(), style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MutedPurple, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
@Composable private fun ProfileLink(title: Int, detail: Int, icon: ImageVector, onClick: () -> Unit) {
    Surface(onClick = onClick, color = androidx.compose.ui.graphics.Color.Transparent) {
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = SoftPurple) { Icon(icon, null, Modifier.padding(12.dp).size(25.dp), tint = Plum) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(stringResource(title), style = MaterialTheme.typography.titleMedium); Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = MutedPurple) }
            Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
        }
    }
}

@Composable
fun LanguageSettingsContent(selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        listOf("" to R.string.system_language, "en" to R.string.english, "zh-Hant" to R.string.traditional_chinese).forEach { (tag, label) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).selectable(selected = selected == tag, role = Role.RadioButton, onClick = { onSelect(tag) }).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected == tag, onClick = null)
                Text(stringResource(label), Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
internal fun AvatarViewer(path: String?, busy: Boolean, error: String? = null, onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = Color.White) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PageHeading(stringResource(R.string.profile_photo), onBack = onDismiss) }
                    IconButton(onClick = onEdit, enabled = !busy) { Icon(Icons.Rounded.Edit, stringResource(R.string.profile_edit_photo), tint = Plum) }
                    IconButton(onClick = onDelete, enabled = !busy && path != null) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.profile_delete_photo), tint = MaterialTheme.colorScheme.error) }
                }
                PhotoImage(path, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)), Icons.Rounded.Person)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
internal fun AvatarCropDialog(uri: Uri, onDismiss: () -> Unit, onCropped: (File) -> Unit) {
    val context = LocalContext.current
    val output = remember(uri) {
        val directory = File(context.cacheDir, "avatar-crops").apply { mkdirs() }
        File(directory, "${UUID.randomUUID()}.jpg")
    }
    val outputUri = remember(output) { FileProvider.getUriForFile(context, "${context.packageName}.photos", output) }
    var cropView by remember { mutableStateOf<CropImageView?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    var delivered by remember { mutableStateOf(false) }
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val failureMessage = stringResource(R.string.profile_photo_crop_failed)
    DisposableEffect(output) {
        onDispose {
            cropView?.setOnSetImageUriCompleteListener(null)
            disposed.set(true)
            if (!cropping) { cropView?.setOnCropImageCompleteListener(null); cropView?.clearImage() }
            if (!delivered) output.delete()
        }
    }
    Dialog(onDismissRequest = { if (!cropping) confirmDiscard = true }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = Color.White) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageHeading(stringResource(R.string.profile_crop_photo), onBack = { if (!cropping) confirmDiscard = true })
                Text(stringResource(R.string.profile_crop_hint), color = MutedPurple)
                AndroidView(factory = { ctx ->
                    CropImageView(ctx).apply {
                        setImageCropOptions(CropImageOptions().apply {
                            cropShape = CropImageView.CropShape.OVAL
                            fixAspectRatio = true
                            aspectRatioX = 1
                            aspectRatioY = 1
                            multiTouchEnabled = true
                            centerMoveEnabled = true
                            autoZoomEnabled = true
                            initialCropWindowPaddingRatio = 0.1f
                            touchRadius = 24f * resources.displayMetrics.density
                            borderCornerLength = 24f * resources.displayMetrics.density
                            guidelines = CropImageView.Guidelines.ON
                        })
                        setOnSetImageUriCompleteListener { _, _, failure -> loaded = failure == null; error = failure?.message ?: if (failure != null) failureMessage else null }
                        setOnCropImageCompleteListener { view, result ->
                            cropping = false
                            if (disposed.get()) { output.delete(); view.setOnCropImageCompleteListener(null); view.clearImage() }
                            else if (result.isSuccessful && result.uriContent == outputUri && output.isFile) { delivered = true; onCropped(output) }
                            else { error = result.error?.message ?: failureMessage; output.delete() }
                        }
                        setImageUriAsync(uri)
                        cropView = this
                    }
                }, modifier = Modifier.fillMaxWidth().weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { cropView?.rotateImage(90) }, enabled = loaded && !cropping) {
                        Icon(Icons.Rounded.RotateRight, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.profile_rotate_photo))
                    }
                    TextButton(onClick = { cropView?.resetCropRect() }, enabled = loaded && !cropping) {
                        Icon(Icons.Rounded.RestartAlt, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.profile_reset_crop))
                    }
                }
                if (!loaded || cropping) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                PrimaryAction(stringResource(R.string.profile_use_photo), {
                    cropping = true
                    cropView?.croppedImageAsync(Bitmap.CompressFormat.JPEG, 82, 256, 256,
                        CropImageView.RequestSizeOptions.RESIZE_EXACT, outputUri)
                }, enabled = loaded && !cropping, icon = Icons.Rounded.Check)
                TextButton(onClick = { confirmDiscard = true }, enabled = !cropping, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.catalog_cancel)) }
            }
        }
    }
    if (confirmDiscard) ProfileDiscardDialog(onKeepEditing = { confirmDiscard = false }, onDiscard = onDismiss)
}


@Composable
private fun ProfileDiscardDialog(onKeepEditing: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.profile_discard_title)) },
        text = { Text(stringResource(R.string.profile_discard_message)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.profile_discard)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.profile_keep_editing)) } },
    )
}
