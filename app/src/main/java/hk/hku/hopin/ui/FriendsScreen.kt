package hk.hku.hopin.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.AuthStatus
import hk.hku.hopin.data.FriendGroup
import hk.hku.hopin.data.FriendPet
import hk.hku.hopin.data.FriendsData
import hk.hku.hopin.data.FriendsHttpException
import hk.hku.hopin.data.FriendsRepository
import hk.hku.hopin.data.FriendsSignInException
import hk.hku.hopin.data.GroupDetail
import hk.hku.hopin.data.GroupMember
import hk.hku.hopin.data.friendActivities
import hk.hku.hopin.data.friendGoals
import hk.hku.hopin.data.friendStats
import hk.hku.hopin.domain.DailyStreak
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.ui.components.BrandHeader
import hk.hku.hopin.ui.components.PeekingBunny
import hk.hku.hopin.ui.theme.Golden
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.Plum
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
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
    "Group description is too long" to R.string.social_description_long,
    "Only the group owner can change this group" to R.string.social_owner_only,
    "You are not in this group" to R.string.social_not_in_group,
    "That friend is already in the group" to R.string.social_already_member,
    "Invite a friend" to R.string.social_invite_needs_friend,
    "Enter a message" to R.string.social_message_required,
    "Choose a group goal" to R.string.social_goal_required,
    "Only the group owner can remove a member" to R.string.social_owner_only,
    "Only the group owner can disband this group" to R.string.social_owner_only,
)

internal fun friendsError(context: Context, error: Throwable, fallback: Int): String = when (error) {
    is FriendsSignInException -> context.getString(R.string.friends_sign_in)
    is FriendsHttpException -> context.getString(R.string.friends_request_failed, error.httpCode)
    else -> friendServerErrors[error.message?.trim()]?.let { context.getString(it) }
        ?: error.message?.takeIf { it.isNotBlank() }
        ?: context.getString(fallback)
}

@Composable
internal fun FriendsScreen(auth: AuthRepository, ownSnapshot: GoalSnapshot, navigator: SocialNavigator) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by auth.status.collectAsStateWithLifecycle()
    val me = (status as? AuthStatus.SignedIn)?.userId.orEmpty()
    var data by remember { mutableStateOf(FriendsData()) }
    var detail by remember { mutableStateOf<GroupDetail?>(null) }
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now(ZoneId.systemDefault()) }
    suspend fun refresh() {
        try {
            runCatching {
                val zoneToday = LocalDate.now(ZoneId.systemDefault())
                val streak = DailyStreak.record(
                    ownSnapshot.goals,
                    ownSnapshot.completions.map { it.occurrence.id }.toSet(),
                    zoneToday,
                ).count
                repository.publish(
                    ownSnapshot.displayName,
                    ownSnapshot.petState.pets.filter { it.alive }.map { FriendPet.fromOwned(it) },
                    friendGoals(ownSnapshot.goals, ownSnapshot.occurrences, ownSnapshot.completions, zoneToday, Instant.now()),
                    friendStats(ownSnapshot.completions, streak, ownSnapshot.coinBalance),
                    friendActivities(ownSnapshot.completions),
                )
            }
            data = repository.load()
            val groupId = selectedGroupId?.takeIf { id -> data.groups.any { it.id == id } } ?: data.groups.firstOrNull()?.id
            selectedGroupId = groupId
            detail = if (groupId == null) null else runCatching { repository.groupDetail(groupId) }.getOrNull()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            message = friendsError(context, error, R.string.friends_load_failed)
        } finally {
            loaded = true
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { refresh() } }
    when {
        !loaded -> SocialLoading()
        data.friends.isEmpty() && data.groups.isEmpty() -> EmptyFriends(data.incoming.size, navigator, message)
        else -> FriendsHome(data, detail, selectedGroupId, me, today, ownSnapshot, message, busy, navigator, { id ->
            selectedGroupId = id
            scope.launch { detail = runCatching { repository.groupDetail(id) }.getOrNull() }
        }, { text -> message = text }, { busy = it }, scope, repository, context)
    }
}

@Composable
private fun EmptyFriends(requests: Int, navigator: SocialNavigator, message: String?) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.friends), style = MaterialTheme.typography.headlineMedium, color = Plum)
                Text(stringResource(R.string.social_tagline_connect), color = MutedPurple, fontSize = 16.sp)
            }
            FilledIconButton(onClick = navigator.find, modifier = Modifier.size(44.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Plum)) {
                Icon(Icons.Rounded.PersonAdd, stringResource(R.string.social_find_friends))
            }
        }
        if (requests > 0) {
            Spacer(Modifier.height(12.dp))
            SocialCard(onClick = navigator.requests) {
                Text(pluralStringResource(R.plurals.social_request_count, requests, requests), fontWeight = FontWeight.Bold, color = Plum)
            }
        }
        SocialMessage(message)
        Spacer(Modifier.height(28.dp))
        Box(Modifier.fillMaxWidth()) {
            PeekingBunny(Modifier.align(Alignment.TopCenter).width(170.dp).height(108.dp))
            SocialCard(Modifier.padding(top = 78.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.social_empty_title), style = MaterialTheme.typography.titleLarge, color = Plum, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.social_empty_body), color = MutedPurple, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    SocialButton(stringResource(R.string.social_add_friends), navigator.find)
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.social_or), color = MutedPurple)
                    Spacer(Modifier.height(12.dp))
                    SocialButton(stringResource(R.string.social_join_a_group), navigator.joinGroup, icon = Icons.Rounded.Groups, container = SocialPurpleSoft, content = SocialPurple)
                }
            }
        }
    }
}

@Composable
private fun FriendsHome(
    data: FriendsData,
    detail: GroupDetail?,
    selectedGroupId: String?,
    me: String,
    today: LocalDate,
    ownSnapshot: GoalSnapshot,
    message: String?,
    busy: Boolean,
    navigator: SocialNavigator,
    onSelect: (String) -> Unit,
    setMessage: (String?) -> Unit,
    setBusy: (Boolean) -> Unit,
    scope: CoroutineScope,
    repository: FriendsRepository,
    context: Context,
) {
    val group = data.groups.firstOrNull { it.id == selectedGroupId } ?: data.groups.firstOrNull()
    val crew = detail?.takeIf { it.group.id == group?.id }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        BrandHeader(today)
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.friends), style = MaterialTheme.typography.headlineMedium, color = Plum)
                    Text(
                        stringResource(if (group == null) R.string.social_tagline_connect else R.string.social_tagline_move),
                        color = MutedPurple,
                        fontSize = 16.sp,
                    )
                }
                FilledIconButton(onClick = navigator.find, modifier = Modifier.size(44.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Plum)) {
                    Icon(Icons.Rounded.PersonAdd, stringResource(R.string.social_find_friends))
                }
            }
            if (data.incoming.isNotEmpty()) {
                SocialCard(onClick = navigator.requests) {
                    Text(pluralStringResource(R.plurals.social_request_count, data.incoming.size, data.incoming.size), fontWeight = FontWeight.Bold, color = Plum)
                }
            }
            SocialMessage(message)
            if (data.groups.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.groups.forEach { item ->
                        val selected = item.id == group?.id
                        Surface(onClick = { onSelect(item.id) }, shape = CircleShape, color = if (selected) SocialPurple else Color.White) {
                            Text(item.name, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = if (selected) Color.White else SocialPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (group != null) {
                CrewCard(group, crew, me) { navigator.group(group.id) }
                GoalBanner(group, crew) { navigator.goal(group.id) }
                FriendsToday(crew, data, me) { navigator.friend(it) }
                HomeActions(group, ownSnapshot, today, busy, navigator, setMessage, setBusy, scope, repository, context)
            } else {
                Text(stringResource(R.string.social_your_friends), style = MaterialTheme.typography.titleLarge, color = Plum)
                data.friends.forEach { friend ->
                    PersonRow(friend.displayName.ifBlank { friend.username }, streakLabel(friend.stats.streak), friend.pets.firstOrNull(), { navigator.friend(friend.userId) }) {
                        Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SocialButton(stringResource(R.string.friends_create_group), navigator.createGroup, Modifier.weight(1f))
                    SocialButton(stringResource(R.string.social_join_a_group), navigator.joinGroup, Modifier.weight(1f), container = SocialPurpleSoft, content = SocialPurple)
                }
            }
            val outside = data.friends.filter { friend -> crew?.members?.none { it.userId == friend.userId } != false }
            if (group != null && outside.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.social_your_friends), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
                    TextButton(onClick = navigator.browse) { Text(stringResource(R.string.social_see_all), color = SocialPurple) }
                }
                outside.take(3).forEach { friend ->
                    PersonRow(friend.displayName.ifBlank { friend.username }, streakLabel(friend.stats.streak), friend.pets.firstOrNull(), { navigator.friend(friend.userId) }) {
                        Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
                    }
                }
            } else if (group != null) {
                TextButton(onClick = navigator.browse, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.social_discover_groups), color = SocialPurple, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun streakLabel(streak: Int): String =
    if (streak <= 0) stringResource(R.string.social_no_streak) else stringResource(R.string.social_streak_days, streak)

@Composable
private fun CrewCard(group: FriendGroup, detail: GroupDetail?, me: String, onClick: () -> Unit) {
    val faces = detail?.members?.map { it.pet } ?: group.previews.map { it.pet }
    val count = detail?.members?.size ?: group.memberCount
    SocialCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Golden), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Groups, null, tint = Plum)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(group.name, style = MaterialTheme.typography.titleLarge, color = Plum)
                Text(
                    stringResource(R.string.social_dot, pluralStringResource(R.plurals.social_friend_count, count, count), stringResource(R.string.social_staying)),
                    color = MutedPurple,
                    fontSize = 13.sp,
                )
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val labeled = detail?.members?.take(4) ?: emptyList()
            if (labeled.isEmpty()) {
                faces.take(4).forEach { pet ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PetFace(pet, 52.dp)
                    }
                }
            } else labeled.forEach { member ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
                    PetFace(member.pet, 52.dp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (member.userId == me) stringResource(R.string.social_you) else member.displayName.ifBlank { member.username },
                        color = MutedPurple,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalBanner(group: FriendGroup, detail: GroupDetail?, onClick: () -> Unit) {
    val goal = group.goal
    val todayGoal = detail?.members?.firstOrNull { it.todayTitle.isNotBlank() }
    val title = when {
        goal != null -> goal.bodyText()
        todayGoal != null && todayGoal.todayTime.isNotBlank() -> stringResource(R.string.social_goal_banner, todayGoal.todayTitle, prettyClock(todayGoal.todayTime))
        todayGoal != null -> stringResource(R.string.social_goal_banner_title, todayGoal.todayTitle)
        else -> stringResource(R.string.social_set_goal_prompt)
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = SocialCream, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(Golden), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.FitnessCenter, null, tint = Plum)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.social_our_goal), color = Color(0xFFD89A1A), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                Text(title, color = Plum, fontWeight = FontWeight.Bold)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
        }
    }
}

@Composable
private fun FriendsToday(detail: GroupDetail?, data: FriendsData, me: String, onFriend: (String) -> Unit) {
    val members = detail?.members.orEmpty().sortedBy { if (it.userId == me) "" else it.username }
    SocialCard {
        Text(stringResource(R.string.social_today_count, if (members.isEmpty()) data.friends.size else members.size), style = MaterialTheme.typography.titleLarge, color = Plum)
        if (members.isEmpty()) {
            data.friends.forEach { friend ->
                PersonRow(friend.displayName.ifBlank { friend.username }, "@${friend.username}", friend.pets.firstOrNull(), { onFriend(friend.userId) }) {
                    Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
                }
            }
        } else members.forEach { member ->
            MemberTodayRow(member, me) { if (member.userId != me) onFriend(member.userId) }
        }
    }
}

@Composable
private fun MemberTodayRow(member: GroupMember, me: String, onClick: () -> Unit) {
    val detail = when (member.todayStatus) {
        "completed" -> stringResource(R.string.social_checked_in_at, prettyClock(member.todayTime).ifBlank { member.todayTitle })
        "available" -> stringResource(R.string.social_on_the_way)
        "missed" -> stringResource(R.string.social_not_yet)
        "upcoming" -> stringResource(R.string.social_starts_at, prettyClock(member.todayTime))
        else -> stringResource(R.string.social_no_goal_today)
    }
    val open = member.userId != me
    Row(
        Modifier.fillMaxWidth().then(if (open) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PetFace(member.pet, 44.dp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(if (member.userId == me) stringResource(R.string.social_you) else member.displayName.ifBlank { member.username }, fontWeight = FontWeight.Bold, color = Plum)
            Text(detail, color = MutedPurple, fontSize = 13.sp)
        }
        StatusChip(member.todayStatus)
        if (open) Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
    }
}

@Composable
private fun HomeActions(
    group: FriendGroup,
    ownSnapshot: GoalSnapshot,
    today: LocalDate,
    busy: Boolean,
    navigator: SocialNavigator,
    setMessage: (String?) -> Unit,
    setBusy: (Boolean) -> Unit,
    scope: CoroutineScope,
    repository: FriendsRepository,
    context: Context,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = {
                val completion = ownSnapshot.completions
                    .filter { it.evidence.capturedAt.atZone(ZoneId.systemDefault()).toLocalDate() == today }
                    .maxByOrNull { it.evidence.capturedAt }
                if (completion == null) {
                    setMessage(context.getString(R.string.social_share_needs_checkin))
                    return@Button
                }
                val text = context.getString(R.string.social_share_body, completion.occurrence.goal.title)
                scope.launchSocial(context, R.string.friends_update_failed, setBusy, setMessage) {
                    repository.postMessage(group.id, text)
                    sharePlainText(context, text)
                }
            },
            enabled = !busy,
            modifier = Modifier.weight(1.35f).height(74.dp),
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Golden, contentColor = Plum),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.Share, null)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(stringResource(R.string.social_share_checkin), fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp)
                Text(stringResource(R.string.social_share_hint), fontSize = 11.sp, lineHeight = 13.sp)
            }
        }
        Button(
            onClick = navigator.createGroup,
            modifier = Modifier.weight(1f).height(74.dp).border(1.dp, SocialLine, RoundedCornerShape(22.dp)),
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Plum),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.GroupAdd, null, tint = SocialPurple)
            Spacer(Modifier.width(6.dp))
            Column {
                Text(stringResource(R.string.friends_create_group), fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp)
                Text(stringResource(R.string.social_create_hint), color = MutedPurple, fontSize = 11.sp, lineHeight = 13.sp)
            }
        }
    }
}
