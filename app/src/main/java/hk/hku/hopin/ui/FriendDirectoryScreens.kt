package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.DiscoverGroup
import hk.hku.hopin.data.FriendCard
import hk.hku.hopin.data.FriendRequest
import hk.hku.hopin.data.GroupGoal
import hk.hku.hopin.data.GroupGoalProgress
import hk.hku.hopin.data.FriendsData
import hk.hku.hopin.data.FriendsRepository
import hk.hku.hopin.data.PersonSuggestion
import hk.hku.hopin.data.groupGoalProgress
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.Plum
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun FindFriendsScreen(auth: AuthRepository, onBack: () -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val username by auth.username.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var people by remember { mutableStateOf<List<PersonSuggestion>>(emptyList()) }
    var outgoing by remember { mutableStateOf<List<FriendRequest>>(emptyList()) }
    var expanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { auth.refreshUsername() } }
    LaunchedEffect(query) {
        kotlinx.coroutines.delay(250)
        runCatching {
            people = repository.searchPeople(query)
            if (query.isBlank()) outgoing = repository.load().outgoing
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            message = friendsError(context, error, R.string.friends_load_failed)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SocialHeader(stringResource(R.string.social_find_title), onBack)
        SocialSearchField(query, { query = it }, stringResource(R.string.social_search_username))
        SocialMessage(message)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.social_suggested), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
            TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.social_see_all), color = SocialPurple) }
        }
        val shown = if (expanded || query.isNotBlank()) people else people.take(3)
        if (shown.isEmpty()) Text(stringResource(R.string.social_suggested_empty), color = MutedPurple)
        shown.forEach { person ->
            PersonRow(person.username, activeText(person.activeAt).ifBlank { "@${person.username}" }, person.pet) {
                val label = when (person.relationship) {
                    "friends" -> stringResource(R.string.social_friends_label)
                    "outgoing" -> stringResource(R.string.social_sent)
                    "incoming" -> stringResource(R.string.friends_accept)
                    else -> stringResource(R.string.social_add)
                }
                PillButton(label, onClick = {
                    scope.launchSocial(context, R.string.friends_send_failed, { busy = it }, { message = it }) {
                        when (person.relationship) {
                            "incoming" -> if (person.requestId.isNotBlank()) repository.respond(person.requestId, true)
                            "none" -> repository.sendRequest(person.username)
                        }
                        people = repository.searchPeople(query)
                    }
                }, enabled = !busy && person.relationship != "friends" && person.relationship != "outgoing")
            }
        }
        if (query.isBlank() && outgoing.isNotEmpty()) {
            Text(stringResource(R.string.friends_outgoing), style = MaterialTheme.typography.titleLarge, color = Plum)
            outgoing.forEach { request ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.friends_waiting, request.username), modifier = Modifier.weight(1f), color = MutedPurple)
                    TextButton(onClick = {
                        scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                            repository.cancelRequest(request.id)
                            outgoing = repository.load().outgoing
                        }
                    }) { Text(stringResource(R.string.friends_cancel_request)) }
                }
            }
        }
        Text(stringResource(R.string.social_invite_section), color = MutedPurple, fontWeight = FontWeight.SemiBold)
        SocialCard(onClick = {
            val name = username.orEmpty()
            if (name.isNotBlank()) sharePlainText(context, context.getString(R.string.social_share_link_message, name))
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Link, null, tint = SocialPurple)
                Text(stringResource(R.string.social_share_your_link), Modifier.weight(1f).padding(horizontal = 10.dp), fontWeight = FontWeight.Bold, color = Plum)
                Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
            }
        }
    }
}

@Composable
fun FriendRequestsScreen(auth: AuthRepository, onBack: () -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var incoming by remember { mutableStateOf<List<FriendRequest>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { incoming = repository.load().incoming }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            message = friendsError(context, error, R.string.friends_load_failed)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SocialHeader(stringResource(R.string.social_requests_title), onBack) {
            if (incoming.isNotEmpty()) {
                Surface(shape = androidx.compose.foundation.shape.CircleShape, color = SocialRedInk, modifier = Modifier.padding(end = 16.dp)) {
                    Text(incoming.size.toString(), Modifier.padding(horizontal = 7.dp, vertical = 2.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        SocialMessage(message)
        if (incoming.isEmpty()) Text(stringResource(R.string.social_no_requests), color = MutedPurple)
        incoming.forEach { request ->
            SocialCard {
                PersonRow(request.displayName.ifBlank { request.username }, requestDetail(request), request.pet)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SocialButton(stringResource(R.string.friends_decline), {
                        scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                            repository.respond(request.id, false)
                            incoming = repository.load().incoming
                        }
                    }, Modifier.weight(1f), container = SocialPurpleSoft, content = SocialPurple, enabled = !busy)
                    SocialButton(stringResource(R.string.friends_accept), {
                        scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                            repository.respond(request.id, true)
                            incoming = repository.load().incoming
                        }
                    }, Modifier.weight(1f), enabled = !busy)
                }
            }
        }
    }
}

@Composable
private fun requestDetail(request: FriendRequest): String =
    if (request.mutual > 0) pluralStringResource(R.plurals.social_mutual_count, request.mutual, request.mutual) else "@${request.username}"

@Composable
fun InviteFriendsScreen(auth: AuthRepository, groupId: String, onBack: () -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var data by remember { mutableStateOf(FriendsData()) }
    var memberNames by remember { mutableStateOf(setOf<String>()) }
    var groupName by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(groupId) {
        runCatching {
            data = repository.load()
            val detail = repository.groupDetail(groupId)
            memberNames = detail.members.map { it.username }.toSet()
            groupName = detail.group.name
            joinCode = detail.group.joinCode
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            message = friendsError(context, error, R.string.friends_load_failed)
        }
    }
    val friends = data.friends.filter { it.username !in memberNames && (query.isBlank() || it.username.contains(query.trim(), true)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SocialHeader(stringResource(R.string.social_invite_title), onBack)
        SocialSearchField(query, { query = it }, stringResource(R.string.social_search_username))
        SocialMessage(message)
        Text(stringResource(R.string.social_suggested), style = MaterialTheme.typography.titleLarge, color = Plum)
        if (friends.isEmpty()) Text(stringResource(R.string.social_suggested_empty), color = MutedPurple)
        friends.forEach { friend ->
            PersonRow(friend.username, streakLabel(friend), friend.pets.firstOrNull()) {
                PillButton(stringResource(R.string.social_invite), onClick = {
                    scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                        repository.inviteToGroup(groupId, friend.username)
                        memberNames = memberNames + friend.username
                    }
                }, enabled = !busy, filled = false)
            }
        }
        SocialButton(stringResource(R.string.social_share_link_button), {
            if (joinCode.isNotBlank()) sharePlainText(context, context.getString(R.string.social_group_invite_message, groupName, joinCode))
        }, icon = Icons.Rounded.Link, container = SocialPurpleSoft, content = SocialPurple)
    }
}

@Composable
private fun streakLabel(friend: FriendCard): String =
    if (friend.stats.streak <= 0) stringResource(R.string.social_no_streak) else stringResource(R.string.social_streak_days, friend.stats.streak)

@Composable
internal fun FriendsBrowseScreen(auth: AuthRepository, navigator: SocialNavigator) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf(FriendsData()) }
    var popular by remember { mutableStateOf<List<DiscoverGroup>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var showAllFriends by remember { mutableStateOf(false) }
    var challenge by remember { mutableStateOf<GroupGoalProgress?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching {
            data = repository.load()
            popular = repository.popularGroups("")
        }.onFailure { error ->
            if (error is CancellationException) throw error
            message = friendsError(context, error, R.string.friends_load_failed)
        }
    }
    val featured = data.groups.firstOrNull { it.goal != null }
    LaunchedEffect(featured?.id, featured?.goal) {
        val group = featured ?: return@LaunchedEffect
        val goal = group.goal ?: return@LaunchedEffect
        val members = runCatching { repository.groupDetail(group.id).members }.getOrDefault(emptyList())
        challenge = groupGoalProgress(goal, members, LocalDate.now())
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SocialHeader(stringResource(R.string.friends), navigator.back) {
            IconButton(onClick = navigator.find) { Icon(Icons.Rounded.PersonAdd, stringResource(R.string.social_find_friends), tint = Plum) }
        }
        PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.social_groups_tab), fontWeight = FontWeight.Bold) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.social_discover), fontWeight = FontWeight.Bold) })
        }
        SocialMessage(message)
        if (tab == 0) {
            if (data.groups.isEmpty()) Text(stringResource(R.string.social_no_groups), color = MutedPurple)
            data.groups.forEach { group ->
                val count = pluralStringResource(R.plurals.social_members, group.memberCount, group.memberCount)
                SocialCard(onClick = { navigator.group(group.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Groups, null, tint = SocialPurple) }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(group.name, fontWeight = FontWeight.Bold, color = Plum)
                            Text(stringResource(R.string.social_dot, count, stringResource(R.string.social_active_today)), color = MutedPurple, fontSize = 13.sp)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.social_your_friends), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
                TextButton(onClick = { showAllFriends = true }) { Text(stringResource(R.string.social_see_all), color = SocialPurple) }
            }
            (if (showAllFriends) data.friends else data.friends.take(3)).forEach { friend ->
                PersonRow(
                    friend.username,
                    if (friend.stats.streak <= 0) stringResource(R.string.social_no_streak) else stringResource(R.string.social_streak_days, friend.stats.streak),
                    friend.pets.firstOrNull(),
                    { navigator.friend(friend.userId) },
                ) { Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple) }
            }
            SocialButton(stringResource(R.string.friends_create_group), navigator.createGroup)
        } else {
            val featuredGoal = featured?.goal
            if (featured != null && featuredGoal != null) {
                ChallengeCard(featured.id, featuredGoal, challenge, navigator)
            }
            Text(stringResource(R.string.social_popular), style = MaterialTheme.typography.titleLarge, color = Plum)
            if (popular.isEmpty()) Text(stringResource(R.string.social_popular_empty), color = MutedPurple)
            popular.forEach { group ->
                SocialCard(onClick = {
                    scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                        val joined = data.groups.any { member -> member.id == group.id }
                        val id = if (joined) group.id else repository.joinPublicGroup(group.id)
                        if (id.isNotBlank()) navigator.group(id)
                    }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Groups, null, tint = SocialPurple)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(group.name, fontWeight = FontWeight.Bold, color = Plum)
                            Text(pluralStringResource(R.plurals.social_members, group.memberCount, group.memberCount), color = MutedPurple, fontSize = 13.sp)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
                    }
                }
            }
            SocialButton(stringResource(R.string.social_join_with_link), navigator.joinGroup, icon = Icons.Rounded.Link, container = SocialPurpleSoft, content = SocialPurple, enabled = !busy)
        }
    }
}

@Composable
private fun ChallengeCard(groupId: String, goal: GroupGoal, progress: GroupGoalProgress?, navigator: SocialNavigator) {
    val completed = progress?.completed ?: 0
    val target = progress?.target ?: goal.target
    val daysLeft = progress?.daysLeft ?: 0
    val timing = if (daysLeft == 0) stringResource(R.string.social_ends_today) else pluralStringResource(R.plurals.social_days_left, daysLeft, daysLeft)
    SocialCard(color = SocialPurpleSoft) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Groups, null, tint = SocialPurple, modifier = Modifier.size(36.dp))
            Text(stringResource(R.string.social_challenge), style = MaterialTheme.typography.titleLarge, color = Plum)
            Text(goal.bodyText(), color = MutedPurple, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            SocialProgress(completed, target)
            Text(stringResource(R.string.social_dot, timing, "$completed/$target"), color = MutedPurple, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            SocialButton(stringResource(R.string.social_view_details), { navigator.goal(groupId) })
        }
    }
}
