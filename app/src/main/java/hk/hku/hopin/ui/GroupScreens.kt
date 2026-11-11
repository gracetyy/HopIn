package hk.hku.hopin.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.AuthStatus
import hk.hku.hopin.data.DiscoverGroup
import hk.hku.hopin.data.FriendStats
import hk.hku.hopin.data.FriendsRepository
import hk.hku.hopin.data.GroupDetail
import hk.hku.hopin.data.GroupGoalKind
import hk.hku.hopin.data.GroupMember
import hk.hku.hopin.data.GroupMessage
import hk.hku.hopin.data.groupGoalKind
import hk.hku.hopin.data.groupGoalProgress
import hk.hku.hopin.data.parseSocialTime
import hk.hku.hopin.data.target
import hk.hku.hopin.ui.components.Bunny
import hk.hku.hopin.ui.components.PhotoImage
import hk.hku.hopin.ui.theme.Golden
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.Plum
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

@Composable
private fun GroupRoute(auth: AuthRepository, groupId: String, content: @Composable (GroupDetail, FriendsRepository, () -> Unit) -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    var detail by remember(groupId) { mutableStateOf<GroupDetail?>(null) }
    var error by remember(groupId) { mutableStateOf<String?>(null) }
    var reload by remember(groupId) { mutableIntStateOf(0) }
    LaunchedEffect(groupId, reload) {
        try {
            detail = repository.groupDetail(groupId)
            error = null
        } catch (failure: Exception) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (detail == null) error = friendsError(context, failure, R.string.friends_load_failed)
        }
    }
    when {
        detail != null -> content(detail!!, repository) { reload++ }
        error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error) }
        else -> SocialLoading()
    }
}

@Composable
fun CreateGroupScreen(auth: AuthRepository, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SocialHeader(stringResource(R.string.social_create_title), onBack)
        Box(Modifier.align(Alignment.CenterHorizontally).size(92.dp), contentAlignment = Alignment.Center) {
            Surface(shape = RoundedCornerShape(28.dp), color = SocialPurpleSoft, modifier = Modifier.size(84.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Groups, null, Modifier.size(40.dp), tint = SocialPurple) }
            }
            Surface(Modifier.align(Alignment.BottomEnd).size(28.dp), shape = androidx.compose.foundation.shape.CircleShape, color = SocialPurple) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(16.dp), tint = Color.White) }
            }
        }
        FieldLabel(stringResource(R.string.friends_group_name))
        OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(stringResource(R.string.social_group_name_hint)) }, shape = RoundedCornerShape(16.dp))
        FieldLabel(stringResource(R.string.social_description_label))
        OutlinedTextField(description, { description = it }, modifier = Modifier.fillMaxWidth().height(110.dp), placeholder = { Text(stringResource(R.string.social_description_hint)) }, shape = RoundedCornerShape(16.dp))
        FieldLabel(stringResource(R.string.social_privacy))
        ChoiceCard(stringResource(R.string.social_private), stringResource(R.string.social_private_detail), Icons.Rounded.Lock, !isPublic) { isPublic = false }
        ChoiceCard(stringResource(R.string.social_public), stringResource(R.string.social_public_detail), Icons.Rounded.Public, isPublic) { isPublic = true }
        SocialMessage(message)
        SocialButton(stringResource(R.string.friends_create_group), {
            scope.launchSocial(context, R.string.friends_group_create_failed, { busy = it }, { message = it }) {
                val id = repository.createGroup(name, description, isPublic)
                if (id.isNotBlank()) onCreated(id)
            }
        }, enabled = name.isNotBlank() && !busy)
    }
}

@Composable
fun JoinGroupScreen(auth: AuthRepository, onBack: () -> Unit, onJoined: (String) -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf<List<DiscoverGroup>>(emptyList()) }
    var codeOpen by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        kotlinx.coroutines.delay(250)
        runCatching { groups = repository.popularGroups(query) }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            message = friendsError(context, error, R.string.friends_load_failed)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SocialHeader(stringResource(R.string.social_join_title), onBack)
        SocialSearchField(query, { query = it }, stringResource(R.string.social_search_groups))
        SocialMessage(message)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.social_popular), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
        }
        if (groups.isEmpty()) Text(stringResource(R.string.social_popular_empty), color = MutedPurple)
        groups.forEach { group ->
            SocialCard(onClick = {
                if (group.joined) onJoined(group.id)
                else scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                    val id = repository.joinPublicGroup(group.id)
                    if (id.isNotBlank()) onJoined(id)
                }
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Groups, null, tint = SocialPurple)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(group.name, fontWeight = FontWeight.Bold, color = Plum)
                        Text(pluralStringResource(R.plurals.social_members, group.memberCount, group.memberCount), color = MutedPurple, fontSize = 13.sp)
                    }
                    if (group.joined) Text(stringResource(R.string.social_joined), color = SocialPurple, fontWeight = FontWeight.Bold)
                    else Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
                }
            }
        }
        SocialButton(stringResource(R.string.social_join_with_link), { codeOpen = !codeOpen }, icon = Icons.Rounded.Link, container = SocialPurpleSoft, content = SocialPurple)
        if (codeOpen) {
            OutlinedTextField(code, { code = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(stringResource(R.string.social_enter_code)) }, shape = RoundedCornerShape(16.dp))
            SocialButton(stringResource(R.string.friends_join_group), {
                scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                    val id = repository.joinGroup(code)
                    if (id.isNotBlank()) onJoined(id)
                }
            }, enabled = code.isNotBlank() && !busy)
        }
    }
}

@Composable
internal fun GroupSummaryScreen(auth: AuthRepository, groupId: String, navigator: SocialNavigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    GroupRoute(auth, groupId) { detail, repository, reload ->
        val progress = detail.group.goal?.let { groupGoalProgress(it, detail.members, LocalDate.now()) }
        val count = pluralStringResource(R.plurals.social_members, detail.members.size, detail.members.size)
        val privacy = stringResource(if (detail.group.isPublic) R.string.social_public else R.string.social_private)
        if (confirm) ConfirmSocialDialog(stringResource(R.string.social_leave), stringResource(R.string.social_leave_confirm, detail.group.name), stringResource(R.string.social_leave), {
            confirm = false
            scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                repository.leaveGroup(groupId)
                navigator.back()
            }
        }, { confirm = false })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SocialHeader(stringResource(R.string.social_groups_tab), navigator.back) {
                IconButton(onClick = { navigator.settings(groupId) }) { Icon(Icons.Rounded.Settings, stringResource(R.string.social_settings), tint = Plum) }
            }
            AvatarCluster(detail.members.map { it.pet })
            Text(detail.group.name, style = MaterialTheme.typography.titleLarge, color = Plum)
            Text(stringResource(R.string.social_dot, count, privacy), color = MutedPurple)
            SocialMessage(message)
            val goal = detail.group.goal
            SocialCard(onClick = { navigator.goal(groupId) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.EmojiEvents, null, tint = Golden, modifier = Modifier.size(36.dp)) }
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(stringResource(R.string.social_group_goal), fontWeight = FontWeight.Bold, color = Plum)
                        Text(goal?.bodyText() ?: stringResource(R.string.social_set_goal_prompt), color = MutedPurple, fontSize = 13.sp)
                        if (progress != null && progress.daysLeft > 0) Text(pluralStringResource(R.plurals.social_days_left, progress.daysLeft, progress.daysLeft), color = MutedPurple, fontSize = 12.sp)
                    }
                }
                if (progress != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SocialProgress(progress.completed, progress.target, Modifier.weight(1f))
                        Text("${progress.completed}/${progress.target}", Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold, color = Plum)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.social_members), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
                TextButton(onClick = { navigator.members(groupId) }) { Text(stringResource(R.string.social_see_all), color = SocialPurple) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                detail.members.take(4).forEach { member -> PetFace(member.pet, 48.dp) }
                FilledIconButton(onClick = { navigator.invite(groupId) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = SocialPurpleSoft, contentColor = SocialPurple)) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.social_invite))
                }
            }
            SocialButton(stringResource(R.string.social_open_feed), { navigator.feed(groupId) }, container = SocialPurpleSoft, content = SocialPurple)
            OutlinedButton(onClick = { confirm = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(26.dp)) {
                Icon(Icons.Rounded.Delete, null, tint = SocialRedInk)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.social_leave), color = SocialRedInk, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun GroupDetailsScreen(auth: AuthRepository, groupId: String, membersTab: Boolean, navigator: SocialNavigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by auth.status.collectAsStateWithLifecycle()
    val me = (status as? AuthStatus.SignedIn)?.userId.orEmpty()
    var tab by remember { mutableIntStateOf(if (membersTab) 1 else 0) }
    var confirmLeave by remember { mutableStateOf(false) }
    var removeId by remember { mutableStateOf<GroupMember?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    GroupRoute(auth, groupId) { detail, repository, reload ->
        if (confirmLeave) ConfirmSocialDialog(stringResource(R.string.social_leave), stringResource(R.string.social_leave_confirm, detail.group.name), stringResource(R.string.social_leave), {
            confirmLeave = false
            scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                repository.leaveGroup(groupId)
                navigator.back()
            }
        }, { confirmLeave = false })
        removeId?.let { member ->
            ConfirmSocialDialog(stringResource(R.string.social_remove_member), stringResource(R.string.social_remove_member_confirm, member.displayName.ifBlank { member.username }), stringResource(R.string.social_remove_member), {
                removeId = null
                scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                    repository.removeMember(groupId, member.userId)
                    reload()
                }
            }, { removeId = null })
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SocialHeader(stringResource(R.string.social_details_title), navigator.back)
            Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AvatarCluster(detail.members.map { it.pet })
                Text(detail.group.name, style = MaterialTheme.typography.titleLarge, color = Plum)
                Text(stringResource(R.string.social_dot, pluralStringResource(R.plurals.social_members, detail.members.size, detail.members.size), stringResource(if (detail.group.isPublic) R.string.social_public else R.string.social_private)), color = MutedPurple)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SocialButton(stringResource(R.string.social_share_invite), {
                        sharePlainText(context, context.getString(R.string.social_group_invite_message, detail.group.name, detail.group.joinCode))
                    }, Modifier.weight(1f), icon = Icons.Rounded.Share, container = SocialPurpleSoft, content = SocialPurple)
                    OutlinedButton(onClick = { confirmLeave = true }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(26.dp)) {
                        Icon(Icons.Rounded.Delete, null, tint = SocialRedInk)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.social_leave), color = SocialRedInk, fontWeight = FontWeight.Bold)
                    }
                }
                SocialMessage(message)
                PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.social_feed)) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.social_members)) })
                }
                if (tab == 0) {
                    TextButton(onClick = { navigator.activity(groupId) }) { Text(stringResource(R.string.social_see_all), color = SocialPurple) }
                    detail.members.flatMap { member -> member.activities.map { member to it } }
                        .sortedByDescending { parseSocialTime(it.second.at) }
                        .take(8)
                        .forEach { (member, activity) -> FeedRow(member, activity, me) { if (member.userId != me) navigator.friend(member.userId) } }
                    if (detail.members.all { it.activities.isEmpty() } && detail.messages.isEmpty()) Text(stringResource(R.string.social_no_activity), color = MutedPurple)
                } else {
                    detail.members.forEach { member ->
                        PersonRow(
                            if (member.userId == me) stringResource(R.string.social_you) else member.displayName.ifBlank { member.username },
                            if (member.stats.streak <= 0) stringResource(R.string.social_no_streak) else stringResource(R.string.social_streak_days, member.stats.streak),
                            member.pet,
                            if (member.userId == me) null else ({ navigator.friend(member.userId) }),
                        ) {
                            if (detail.group.ownerId == me && member.userId != me) {
                                TextButton(onClick = { removeId = member }, enabled = !busy) { Text(stringResource(R.string.social_remove_member), color = SocialRedInk) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedRow(member: GroupMember, activity: hk.hku.hopin.data.FriendActivity, me: String, onClick: () -> Unit) {
    val name = if (member.userId == me) stringResource(R.string.social_you) else member.displayName.ifBlank { member.username }
    SocialCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PetFace(member.pet, 42.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(name, fontWeight = FontWeight.Bold, color = Plum)
                Text(stringResource(R.string.social_completed_quote, activity.title), color = MutedPurple, fontSize = 13.sp)
            }
            CoinPill(activity.coins)
        }
        sharedPhotoPath(activity.photoPath)?.let { path ->
            Spacer(Modifier.height(8.dp))
            PhotoImage(path, Modifier.fillMaxWidth().height(120.dp))
        }
        if (activity.at.isNotBlank()) Text(activityWhen(activity.at), color = MutedPurple, fontSize = 12.sp)
    }
}

@Composable
fun GroupActivityScreen(auth: AuthRepository, groupId: String, onBack: () -> Unit, onFriend: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by auth.status.collectAsStateWithLifecycle()
    val me = (status as? AuthStatus.SignedIn)?.userId.orEmpty()
    var filter by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    GroupRoute(auth, groupId) { detail, repository, reload ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SocialHeader(stringResource(R.string.social_activity_title), onBack)
            SocialMessage(message)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.social_filter_all, R.string.social_filter_checkins, R.string.social_filter_messages).forEachIndexed { index, label ->
                    FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(stringResource(label)) })
                }
            }
            if (filter == 2) {
                OutlinedTextField(draft, { draft = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.social_message_hint)) }, shape = RoundedCornerShape(16.dp), trailingIcon = {
                    IconButton(onClick = {
                        scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                            repository.postMessage(groupId, draft)
                            draft = ""
                            reload()
                        }
                    }, enabled = draft.isNotBlank() && !busy) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.social_send), tint = SocialPurple) }
                })
            }
            ActivityList(detail, me, filter, onFriend)
        }
    }
}

private data class ActivityEntry(val member: GroupMember, val title: String, val at: String, val coins: Int, val photo: String, val message: Boolean, val body: String = "")

@Composable
private fun ActivityList(detail: GroupDetail, me: String, filter: Int, onFriend: (String) -> Unit) {
    val checkins = detail.members.flatMap { member ->
        member.activities.map { ActivityEntry(member, it.title, it.at, it.coins, it.photoPath, false) }
    }
    val messages = detail.messages.map { note ->
        val member = detail.members.firstOrNull { it.userId == note.userId } ?: note.asMember()
        ActivityEntry(member, "", note.createdAt, 0, "", true, note.body)
    }
    val rows = when (filter) {
        1 -> checkins
        2 -> messages
        else -> checkins + messages
    }.sortedByDescending { parseSocialTime(it.at) }
    var lastDate: java.time.LocalDate? = null
    val today = LocalDate.now()
    rows.forEach { entry ->
        val date = parseSocialTime(entry.at)?.atZone(ZoneId.systemDefault())?.toLocalDate()
        if (date != null && date != today && date != lastDate) {
            lastDate = date
            Text(sectionDate(date), color = MutedPurple, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        }
        val name = if (entry.member.userId == me) stringResource(R.string.social_you) else entry.member.displayName.ifBlank { entry.member.username }
        val openFriend = entry.member.userId != me
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).then(if (openFriend) Modifier.clickable { onFriend(entry.member.userId) } else Modifier)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PetFace(entry.member.pet, 42.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    if (entry.message) {
                        Text(name, fontWeight = FontWeight.Bold, color = Plum)
                        Text(entry.body, color = Plum)
                    } else {
                        Text(buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Plum)) { append(name) }
                            append(" ")
                            append(stringResource(R.string.social_completed_rest, entry.title))
                        })
                    }
                    if (entry.at.isNotBlank()) Text(activityWhen(entry.at), color = MutedPurple, fontSize = 12.sp)
                }
                if (!entry.message) CoinPill(entry.coins)
            }
            if (!entry.message) sharedPhotoPath(entry.photo)?.let { PhotoImage(it, Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp)) }
        }
    }
    if (rows.isEmpty()) Text(stringResource(R.string.social_no_activity), color = MutedPurple)
}

private fun GroupMessage.asMember() = GroupMember(userId, username, displayName, false, null, FriendStats(), "", "", "", emptyList())

@Composable
fun GroupGoalScreen(auth: AuthRepository, groupId: String, onBack: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    GroupRoute(auth, groupId) { detail, repository, reload ->
        if (detail.group.goal == null || editing) GoalPicker(detail, repository, groupId, onBack) { editing = false; reload() }
        else GoalProgress(detail, onBack) { editing = true }
    }
}

@Composable
private fun GoalPicker(detail: GroupDetail, repository: FriendsRepository, groupId: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(GroupGoalKind.WEEK_TASKS) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val options = listOf(GroupGoalKind.WEEK_TASKS, GroupGoalKind.CHECK_IN, GroupGoalKind.STREAK)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SocialHeader(stringResource(R.string.social_group_goal), onBack)
        SocialCard(color = SocialPurpleSoft) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Adjust, null, tint = Golden, modifier = Modifier.size(54.dp))
                    Bunny(Modifier.size(72.dp))
                }
                Text(stringResource(R.string.social_goal_hero), fontWeight = FontWeight.Bold, color = Plum, textAlign = TextAlign.Center)
                Text(stringResource(R.string.social_goal_hero_body), color = MutedPurple, textAlign = TextAlign.Center)
            }
        }
        options.forEach { kind ->
            val title = when (kind) {
                GroupGoalKind.WEEK_TASKS -> stringResource(R.string.social_goal_week)
                GroupGoalKind.CHECK_IN -> stringResource(R.string.social_goal_place)
                GroupGoalKind.STREAK -> stringResource(R.string.social_goal_streak)
            }
            ChoiceCard(title, stringResource(R.string.social_everyone), kind.icon(), selected == kind) { selected = kind }
        }
        SocialMessage(message)
        SocialButton(stringResource(R.string.social_set_goal), {
            val title = when (selected) {
                GroupGoalKind.WEEK_TASKS -> context.getString(R.string.social_goal_week)
                GroupGoalKind.CHECK_IN -> context.getString(R.string.social_goal_place)
                GroupGoalKind.STREAK -> context.getString(R.string.social_goal_streak)
            }
            val start = LocalDate.now()
            scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                repository.setGoal(groupId, selected, title, selected.target(), start.toString(), start.plusDays(6).toString())
                onSaved()
            }
        }, enabled = !busy)
        if (detail.group.goal != null) TextButton(onClick = onSaved) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
private fun GoalProgress(detail: GroupDetail, onBack: () -> Unit, onEdit: () -> Unit) {
    val goal = detail.group.goal ?: return
    val progress = groupGoalProgress(goal, detail.members, LocalDate.now())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SocialHeader(stringResource(R.string.social_goals_title), onBack)
        SocialCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = Golden, modifier = Modifier.size(42.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text(stringResource(R.string.social_this_week), fontWeight = FontWeight.Bold, color = Plum)
                    Text(goal.bodyText(), color = MutedPurple)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SocialProgress(progress.completed, progress.target, Modifier.weight(1f))
                Text("${progress.completed}/${progress.target}", Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.social_members_progress), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            progress.members.forEach { member ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PetFace(member.pet, 64.dp)
                    Text("${member.completed}/${member.target}", fontWeight = FontWeight.Bold, color = Plum, fontSize = 12.sp)
                }
            }
        }
        if (progress.daysLeft == 0) Text(stringResource(R.string.social_ends_today), color = MutedPurple)
        else Text(pluralStringResource(R.plurals.social_days_left, progress.daysLeft, progress.daysLeft), color = MutedPurple)
        TextButton(onClick = onEdit) { Text(stringResource(R.string.social_change_goal), color = SocialPurple) }
    }
}

@Composable
internal fun GroupSettingsScreen(auth: AuthRepository, groupId: String, navigator: SocialNavigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by auth.status.collectAsStateWithLifecycle()
    val me = (status as? AuthStatus.SignedIn)?.userId.orEmpty()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    var editAbout by remember { mutableStateOf(false) }
    var editPrivacy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    GroupRoute(auth, groupId) { detail, repository, reload ->
        var name by remember(detail.group.name) { mutableStateOf(detail.group.name) }
        var about by remember(detail.group.description) { mutableStateOf(detail.group.description) }
        var isPublic by remember(detail.group.isPublic) { mutableStateOf(detail.group.isPublic) }
        val owner = detail.group.ownerId == me
        if (confirm && owner) ConfirmSocialDialog(stringResource(R.string.social_disband), stringResource(R.string.social_disband_confirm, detail.group.name), stringResource(R.string.social_disband), {
            confirm = false
            scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                repository.disbandGroup(groupId)
                navigator.back()
            }
        }, { confirm = false })
        if (editName) NameDialog(name, { name = it }, { editName = false }) {
            scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                repository.updateGroup(groupId, name, about, isPublic)
                editName = false
                reload()
            }
        }
        if (editAbout) NameDialog(about, { about = it }, { editAbout = false }, singleLine = false, title = stringResource(R.string.social_description_row)) {
            scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                repository.updateGroup(groupId, name, about, isPublic)
                editAbout = false
                reload()
            }
        }
        if (editPrivacy) {
            AlertDialog(
                onDismissRequest = { editPrivacy = false },
                title = { Text(stringResource(R.string.social_privacy_row)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceCard(stringResource(R.string.social_private), stringResource(R.string.social_private_detail), Icons.Rounded.Lock, !isPublic) { isPublic = false }
                        ChoiceCard(stringResource(R.string.social_public), stringResource(R.string.social_public_detail), Icons.Rounded.Public, isPublic) { isPublic = true }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
                            repository.updateGroup(groupId, name, about, isPublic)
                            editPrivacy = false
                            reload()
                        }
                    }) { Text(stringResource(R.string.social_save)) }
                },
                dismissButton = { TextButton(onClick = { editPrivacy = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SocialHeader(stringResource(R.string.social_settings_title), navigator.back)
            AvatarCluster(detail.members.map { it.pet })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(detail.group.name, style = MaterialTheme.typography.titleLarge, color = Plum)
                if (owner) IconButton(onClick = { editName = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.social_edit_name), tint = MutedPurple) }
            }
            SocialMessage(message)
            SettingsRow(Icons.Rounded.Lock, stringResource(R.string.social_privacy_row), stringResource(if (detail.group.isPublic) R.string.social_public else R.string.social_private)) { if (owner) editPrivacy = true }
            SettingsRow(Icons.Rounded.Edit, stringResource(R.string.social_description_row), detail.group.description.ifBlank { stringResource(R.string.social_description_empty) }) { if (owner) editAbout = true }
            SettingsRow(Icons.Rounded.Groups, stringResource(R.string.social_manage_members), pluralStringResource(R.plurals.social_members, detail.members.size, detail.members.size)) { navigator.members(groupId) }
            if (owner) {
                OutlinedButton(onClick = { confirm = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(26.dp)) {
                    Icon(Icons.Rounded.Delete, null, tint = SocialRedInk)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.social_disband), color = SocialRedInk, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, onClick: () -> Unit) {
    SocialCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = SocialPurple)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, fontWeight = FontWeight.Bold, color = Plum)
                Text(detail, color = MutedPurple, fontSize = 13.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
        }
    }
}

@Composable
private fun NameDialog(value: String, onValue: (String) -> Unit, onDismiss: () -> Unit, singleLine: Boolean = true, title: String = stringResource(R.string.social_edit_name), onSave: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value, onValue, modifier = Modifier.fillMaxWidth(), singleLine = singleLine) },
        confirmButton = { TextButton(onClick = onSave) { Text(stringResource(R.string.social_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = Plum, fontWeight = FontWeight.SemiBold)
}

