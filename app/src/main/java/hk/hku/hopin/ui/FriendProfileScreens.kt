package hk.hku.hopin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.FriendActivity
import hk.hku.hopin.data.FriendCard
import hk.hku.hopin.data.FriendGoal
import hk.hku.hopin.data.FriendsRepository
import hk.hku.hopin.data.parseSocialTime
import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.GoalCategory
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.domain.Place
import hk.hku.hopin.domain.Recurrence
import hk.hku.hopin.ui.components.Bunny
import hk.hku.hopin.ui.components.EmptyState
import hk.hku.hopin.ui.components.PageHeading
import hk.hku.hopin.ui.components.PhotoImage
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.ui.theme.Plum
import hk.hku.hopin.ui.theme.SoftPurple
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.launch

@Composable
fun FriendProfileRoute(auth: AuthRepository, friendId: String, onBack: () -> Unit, onGoals: () -> Unit, onPets: () -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    FriendRoute(repository, friendId) { friend -> FriendProfileScreen(repository, friend, onBack, onGoals, onPets) }
}

@Composable
fun FriendGoalsRoute(auth: AuthRepository, friendId: String, onBack: () -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    FriendRoute(repository, friendId) { friend ->
        val snapshot = remember(friend) { friend.readOnlySnapshot() }
        Column(Modifier.fillMaxSize()) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
            }
            GoalsScreen(MainState(snapshot = snapshot, now = Instant.now(), loading = false, hasLoaded = true),
                onGoal = {}, onEdit = {}, onAdd = {}, onDate = {}, readOnly = true, ownerName = friend.displayName.ifBlank { friend.username },
                modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun FriendPetsRoute(auth: AuthRepository, friendId: String, onBack: () -> Unit) {
    val repository = remember(auth) { FriendsRepository(auth) }
    FriendRoute(repository, friendId) { friend -> FriendPetScreen(friend, onBack) }
}

@Composable
private fun FriendRoute(repository: FriendsRepository, friendId: String, content: @Composable (FriendCard) -> Unit) {
    val context = LocalContext.current
    var friend by remember(friendId) { mutableStateOf<FriendCard?>(null) }
    var error by remember(friendId) { mutableStateOf<String?>(null) }
    LaunchedEffect(repository, friendId) {
        try {
            friend = repository.load().friends.firstOrNull { it.userId == friendId }
            if (friend == null) error = context.getString(R.string.friends_missing)
        }
        catch (failure: Exception) { error = friendsError(context, failure, R.string.friends_load_friend_failed) }
    }
    when {
        friend != null -> content(friend!!)
        error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error) }
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MutedPurple) }
    }
}

@Composable
private fun FriendProfileScreen(repository: FriendsRepository, friend: FriendCard, onBack: () -> Unit, onGoals: () -> Unit, onPets: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val activity = friend.activities.ifEmpty {
        friend.goals.filter { it.status == "completed" }.map { FriendActivity(it.title, "", 0, "") }
    }
    val checkIns = friend.stats.checkIns.takeIf { it > 0 } ?: friend.goals.sumOf { it.progressCompleted }
    if (confirm) ConfirmSocialDialog(stringResource(R.string.friends_remove), stringResource(R.string.social_remove_friend_confirm, friend.username), stringResource(R.string.friends_remove), {
        confirm = false
        scope.launchSocial(context, R.string.friends_update_failed, { busy = it }, { message = it }) {
            repository.removeFriend(friend.userId)
            onBack()
        }
    }, { confirm = false })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SocialHeader(friend.username, onBack) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more), tint = Plum) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.goals)) }, onClick = { menu = false; onGoals() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.pet)) }, onClick = { menu = false; onPets() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.friends_remove)) }, onClick = { menu = false; confirm = true })
                }
            }
        }
        PetFace(friend.pets.firstOrNull(), 96.dp, online = parseSocialTime(friend.activeAt)?.isAfter(java.time.Instant.now().minusSeconds(86_400)) == true)
        Text(activeText(friend.activeAt), color = MutedPurple)
        SocialMessage(message)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileStat(checkIns.toString(), stringResource(R.string.social_checkins), Modifier.weight(1f))
            ProfileStat(friend.stats.streak.toString(), stringResource(R.string.social_streak), Modifier.weight(1f))
            ProfileStat(friend.stats.coins.toString(), stringResource(R.string.social_coins), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.social_recent), style = MaterialTheme.typography.titleLarge, color = Plum, modifier = Modifier.weight(1f))
            TextButton(onClick = onGoals) { Text(stringResource(R.string.social_see_all), color = SocialPurple) }
        }
        if (activity.isEmpty()) Text(stringResource(R.string.social_no_activity), color = MutedPurple)
        activity.take(6).forEach { item ->
            SocialCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    sharedPhotoPath(item.photoPath)?.let { PhotoImage(it, Modifier.size(64.dp)) }
                        ?: Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(SoftPurple), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = SocialGreenInk)
                        }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(stringResource(R.string.social_completed_quote, item.title), fontWeight = FontWeight.Bold, color = Plum)
                        if (item.at.isNotBlank()) Text(activityWhen(item.at), color = MutedPurple, fontSize = 12.sp)
                        if (friend.goals.firstOrNull { it.title == item.title }?.pledge?.isNotBlank() == true) {
                            Text(stringResource(R.string.friends_pledge, friend.goals.first { it.title == item.title }.pledge), color = MutedPurple, fontSize = 12.sp)
                        }
                    }
                    CoinPill(item.coins)
                }
            }
        }
        if (busy) CircularProgressIndicator(color = SocialPurple, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ProfileStat(value: String, label: String, modifier: Modifier) {
    SocialCard(modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Plum)
            Text(label, color = MutedPurple, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FriendStatusLabel(status: String): String = stringResource(when (status) {
    "completed" -> R.string.friends_status_completed
    "missed" -> R.string.friends_status_missed
    "available" -> R.string.friends_status_available
    "upcoming" -> R.string.friends_status_upcoming
    else -> R.string.friends_status_unscheduled
})

@Composable
private fun FriendProfileLink(title: Int, detail: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = SoftPurple) { Icon(icon, null, Modifier.padding(12.dp).size(25.dp)) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = MutedPurple)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MutedPurple)
        }
    }
}

@Composable
private fun FriendPetScreen(friend: FriendCard, onBack: () -> Unit) {
    val displayName = friend.displayName.ifBlank { friend.username }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageHeading(stringResource(R.string.friends_pets_for, displayName), onBack = onBack)
        Text(stringResource(R.string.friends_read_only), color = MutedPurple)
        if (friend.pets.isEmpty()) EmptyState(stringResource(R.string.friends_no_pets), stringResource(R.string.friends_no_pets))
        friend.pets.forEach { pet ->
            Card(shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(18.dp), color = SoftPurple) {
                        if (pet.species != null) PetAvatar(pet.species, pet.stage, false, Modifier.size(150.dp).padding(14.dp), animate = true)
                        else Bunny(Modifier.size(150.dp).padding(14.dp))
                    }
                    Text(pet.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${pet.species?.label() ?: stringResource(R.string.pet)} · ${stringResource(R.string.pet_level, pet.level)} · ${stringResource(R.string.pet_stage, pet.stage)}",
                        color = MutedPurple)
                }
            }
        }
    }
}

private fun FriendCard.readOnlySnapshot(): GoalSnapshot = GoalSnapshot(goals = goals.mapIndexed { index, item -> item.asGoal("$userId-$index") })

private fun FriendGoal.asGoal(id: String): Goal {
    val scheduleDays = this.weekdays.split(',').mapNotNull { runCatching { DayOfWeek.valueOf(it) }.getOrNull() }.toSet()
    val scheduleRecurrence = runCatching { Recurrence.valueOf(this.recurrence) }.getOrNull()
        ?: if (scheduleDays.isEmpty()) Recurrence.ONCE else Recurrence.WEEKLY
    return Goal(id = id, title = this.title.ifBlank { "Untitled goal" }, category = GoalCategory("friend-$id", this.category.ifBlank { "Goal" }, this.categoryIcon, this.categoryColor),
        place = Place("Private", 0.0, 0.0), startDate = runCatching { LocalDate.parse(this.startDate) }.getOrDefault(LocalDate.now()),
        time = runCatching { LocalTime.parse(this.time) }.getOrDefault(LocalTime.NOON),
        zoneId = runCatching { ZoneId.of(this.zoneId) }.getOrDefault(ZoneId.systemDefault()), weekdays = scheduleDays,
        recurrence = if (scheduleRecurrence == Recurrence.WEEKLY && scheduleDays.isEmpty()) Recurrence.ONCE else scheduleRecurrence,
        repeatInterval = this.repeatInterval.coerceAtLeast(1), paused = this.paused)
}
