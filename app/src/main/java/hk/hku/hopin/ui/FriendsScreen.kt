package hk.hku.hopin.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.FriendCard
import hk.hku.hopin.data.FriendGroup
import hk.hku.hopin.data.FriendPet
import hk.hku.hopin.data.FriendsData
import hk.hku.hopin.data.FriendsHttpException
import hk.hku.hopin.data.FriendsRepository
import hk.hku.hopin.data.FriendsSignInException
import hk.hku.hopin.data.friendGoals
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.ui.components.Bunny
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.SoftPurple
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val friendServerErrors = mapOf(
    "Enter a group name" to R.string.friends_group_name_required,
    "Could not create the group" to R.string.friends_group_create_failed,
    "No group uses that code" to R.string.friends_group_unknown_code,
    "You are already in this group" to R.string.friends_group_already_joined,
    "This group is full" to R.string.friends_group_full,
    "Join a group from a friend" to R.string.friends_group_needs_friend,
    "Friend request is no longer available" to R.string.friends_request_unavailable,
    "This user is no longer in your friends list" to R.string.friends_missing,
    "No HopIn user has that username" to R.string.friends_user_unknown,
    "You cannot add yourself" to R.string.friends_cannot_add_self,
    "You are already friends" to R.string.friends_already_friends,
    "This user already sent you a request" to R.string.friends_request_incoming,
    "A request is already pending" to R.string.friends_request_pending,
    "Invalid friend data" to R.string.friends_data_invalid,
    "Sign in required" to R.string.friends_sign_in,
)

internal fun friendsError(context: Context, error: Exception, fallback: Int): String = when (error) {
    is FriendsSignInException -> context.getString(R.string.friends_sign_in)
    is FriendsHttpException -> context.getString(R.string.friends_request_failed, error.httpCode)
    else -> friendServerErrors[error.message?.trim()]?.let { context.getString(it) }
        ?: error.message?.takeIf { it.isNotBlank() }
        ?: context.getString(fallback)
}

@Composable
fun FriendsScreen(auth: AuthRepository, ownSnapshot: GoalSnapshot, onFriend: (FriendCard) -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf(FriendsData()) }
    var username by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val refresh: suspend () -> Unit = {
        loading = true
        try { data = repository.load(); message = null }
        catch (error: Exception) { message = friendsError(context, error, R.string.friends_load_failed) }
        loading = false
    }
    LaunchedEffect(auth) {
        refresh()
        runCatching {
            repository.publish(
                ownSnapshot.displayName,
                ownSnapshot.petState.pets.filter { it.alive }.map { FriendPet.fromOwned(it) },
                friendGoals(ownSnapshot.goals, ownSnapshot.occurrences, ownSnapshot.completions, LocalDate.now(ZoneId.systemDefault()), Instant.now()),
            )
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.friends), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.friends_intro), color = MutedPurple)
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.friends_add_title), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.auth_username)) })
                Button(onClick = {
                    if (username.isBlank() || busy) return@Button
                    busy = true
                    scope.launch {
                        try { repository.sendRequest(username); username = ""; message = null; refresh() }
                        catch (error: Exception) { message = friendsError(context, error, R.string.friends_send_failed) }
                        busy = false
                    }
                }, enabled = username.isNotBlank() && !busy) { Text(stringResource(R.string.friends_send_request)) }
            }
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.friends_group_title), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(groupName, { groupName = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.friends_group_name)) })
                Button(onClick = {
                    if (groupName.isBlank() || busy) return@Button
                    busy = true
                    scope.launch {
                        try { repository.createGroup(groupName); groupName = ""; message = null; refresh() }
                        catch (error: Exception) { message = friendsError(context, error, R.string.friends_update_failed) }
                        busy = false
                    }
                }, enabled = groupName.isNotBlank() && !busy) { Text(stringResource(R.string.friends_create_group)) }
                OutlinedTextField(joinCode, { joinCode = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.friends_join_code)) })
                Button(onClick = {
                    if (joinCode.isBlank() || busy) return@Button
                    busy = true
                    scope.launch {
                        try { repository.joinGroup(joinCode); joinCode = ""; message = null; refresh() }
                        catch (error: Exception) { message = friendsError(context, error, R.string.friends_update_failed) }
                        busy = false
                    }
                }, enabled = joinCode.isNotBlank() && !busy) { Text(stringResource(R.string.friends_join_group)) }
            }
        }
        if (message != null) Text(message.orEmpty(), color = MaterialTheme.colorScheme.error)
        if (loading) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MutedPurple) }
        if (data.incoming.isNotEmpty()) {
            Text(stringResource(R.string.friends_incoming), style = MaterialTheme.typography.titleLarge)
            data.incoming.forEach { request ->
                Card(shape = RoundedCornerShape(18.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(request.username, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { respond(repository, request.id, true, scope, context, { refresh() }, { message = it }) }) { Text(stringResource(R.string.friends_accept)) }
                        TextButton(onClick = { respond(repository, request.id, false, scope, context, { refresh() }, { message = it }) }) { Text(stringResource(R.string.friends_decline)) }
                    }
                }
            }
        }
        if (data.outgoing.isNotEmpty()) {
            Text(stringResource(R.string.friends_outgoing), style = MaterialTheme.typography.titleLarge)
            data.outgoing.forEach { request ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.friends_waiting, request.username), modifier = Modifier.weight(1f), color = MutedPurple)
                    TextButton(onClick = {
                        scope.launch {
                            try { repository.cancelRequest(request.id); refresh() }
                            catch (error: Exception) { message = friendsError(context, error, R.string.friends_update_failed) }
                        }
                    }) { Text(stringResource(R.string.friends_cancel_request)) }
                }
            }
        }
        if (data.groups.isNotEmpty()) {
            Text(stringResource(R.string.friends_groups), style = MaterialTheme.typography.titleLarge)
            data.groups.forEach { group -> FriendGroupItem(group) }
        }
        Text(stringResource(R.string.friends_list), style = MaterialTheme.typography.titleLarge)
        if (data.friends.isEmpty() && !loading) Text(stringResource(R.string.friends_empty), color = MutedPurple)
        data.friends.forEach { friend -> FriendItem(friend) { onFriend(friend) } }
    }
}

@Composable
private fun FriendItem(friend: FriendCard, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = SoftPurple) {
                val firstPet = friend.pets.firstOrNull()
                if (firstPet?.species != null) PetAvatar(firstPet.species, firstPet.stage, false, Modifier.size(48.dp), animate = false)
                else Bunny(Modifier.size(48.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(friend.displayName.ifBlank { friend.username }, style = MaterialTheme.typography.titleMedium)
                Text("@${friend.username}", color = MutedPurple)
                friend.pets.firstOrNull()?.let { Text(it.name, color = MutedPurple) }
                Text(stringResource(R.string.friends_view_profile), color = MutedPurple)
            }
        }
    }
}

private fun respond(repository: FriendsRepository, id: String, accept: Boolean,
    scope: CoroutineScope, context: Context, refresh: suspend () -> Unit, onError: (String) -> Unit) {
    scope.launch {
        try { repository.respond(id, accept); refresh() }
        catch (error: Exception) { onError(friendsError(context, error, R.string.friends_update_failed)) }
    }
}

@Composable
private fun FriendGroupItem(group: FriendGroup) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(group.name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.friends_group_created, group.joinCode), color = MutedPurple)
            Text(stringResource(R.string.friends_group_members, group.members.joinToString(", ")), color = MutedPurple)
        }
    }
}
