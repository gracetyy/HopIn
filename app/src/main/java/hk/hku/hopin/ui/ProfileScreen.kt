package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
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
    onSignOut: () -> Unit, onDeleteAccount: suspend () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var name by remember(username) { mutableStateOf(username) }
    var savingName by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var confirmDeletion by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var accountInfo by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val takenMessage = stringResource(R.string.profile_username_taken)
    val saveErrorMessage = stringResource(R.string.profile_username_save_failed)
    val deleteErrorMessage = stringResource(R.string.auth_delete_account_failed)
    Column(Modifier.fillMaxSize().padding(16.dp)) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageHeading(stringResource(R.string.app_name), stringResource(R.string.catalog_profile))
        HopCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = SoftPurple) { Bunny(Modifier.size(94.dp)) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(stringResource(R.string.catalog_my_profile), color = MutedPurple)
                    TextButton(onClick = { name = username; nameError = null; editing = true }) { Text(username, style = MaterialTheme.typography.titleLarge); Spacer(Modifier.width(8.dp)); Icon(Icons.Rounded.Edit, stringResource(R.string.catalog_edit)) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileStat(snapshot.completions.size, stringResource(R.string.catalog_checkins), Icons.Rounded.AssignmentTurnedIn, Modifier.weight(1f), true)
                ProfileStat(snapshot.goals.count { goal -> !goal.paused && (goal.weekdays.isNotEmpty() || goal.occurrence(goal.startDate).let { it.closesAt.isAfter(now) && !snapshot.isCompleted(it.id) }) }, stringResource(R.string.catalog_active_goals), Icons.Rounded.Adjust, Modifier.weight(1f))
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
      OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
          Icon(Icons.Rounded.Logout, null)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.auth_sign_out))
      }
      TextButton(onClick = { deleteError = null; confirmDeletion = true }, modifier = Modifier.fillMaxWidth()) {
          Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.auth_delete_account), color = MaterialTheme.colorScheme.error)
      }
    }
    if (editing) AlertDialog(onDismissRequest = { if (!savingName) editing = false }, title = { Text(stringResource(R.string.auth_username)) },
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
        dismissButton = { TextButton(onClick = { editing = false }, enabled = !savingName) { Text(stringResource(R.string.catalog_cancel)) } })
    if (accountInfo) AlertDialog(onDismissRequest = { accountInfo = false }, title = { Text(stringResource(R.string.catalog_account)) },
        text = { Text(stringResource(R.string.catalog_account_info)) }, confirmButton = { TextButton(onClick = { accountInfo = false }) { Text(stringResource(R.string.catalog_done)) } })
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
