package hk.hku.hopin.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.FriendCard
import hk.hku.hopin.data.FriendPet
import hk.hku.hopin.data.FriendsData
import hk.hku.hopin.data.FriendsRepository
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.ui.components.Bunny
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.SoftPurple
import kotlinx.coroutines.launch

@Composable
fun FriendsScreen(auth: AuthRepository, ownSnapshot: GoalSnapshot, onFriend: (FriendCard) -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf(FriendsData()) }
    var username by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val refresh: suspend () -> Unit = {
        loading = true
        try { data = repository.load(); message = null }
        catch (error: Exception) { message = error.message ?: "Could not load friends." }
        loading = false
    }
    LaunchedEffect(auth) {
        refresh()
        runCatching { repository.publish(ownSnapshot.displayName,
            ownSnapshot.petState.pets.filter { it.alive }.map { FriendPet.fromOwned(it) },
            ownSnapshot.goals.map { goal -> hk.hku.hopin.data.FriendGoal(goal.title, goal.category.name, goal.time.toString(),
                goal.weekdays.sorted().joinToString(",") { it.name }, goal.startDate.toString(), goal.recurrence.name,
                goal.repeatInterval, goal.paused, goal.zoneId.id, goal.category.iconKey, goal.category.colorHex) }) }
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
                        catch (error: Exception) { message = error.message ?: "Could not send the request." }
                        busy = false
                    }
                }, enabled = username.isNotBlank() && !busy) { Text(stringResource(R.string.friends_send_request)) }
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
                        TextButton(onClick = { respond(repository, request.id, true, scope, { refresh() }, { message = it }) }) { Text(stringResource(R.string.friends_accept)) }
                        TextButton(onClick = { respond(repository, request.id, false, scope, { refresh() }, { message = it }) }) { Text(stringResource(R.string.friends_decline)) }
                    }
                }
            }
        }
        if (data.outgoing.isNotEmpty()) {
            Text(stringResource(R.string.friends_outgoing), style = MaterialTheme.typography.titleLarge)
            data.outgoing.forEach { request -> Text(stringResource(R.string.friends_waiting, request.username), color = MutedPurple) }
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
    scope: kotlinx.coroutines.CoroutineScope, refresh: suspend () -> Unit, onError: (String) -> Unit) {
    scope.launch {
        try { repository.respond(id, accept); refresh() }
        catch (error: Exception) { onError(error.message ?: "Could not update the request.") }
    }
}
