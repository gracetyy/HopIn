package hk.hku.hopin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.time.*
import java.time.format.TextStyle

@Composable
fun HomeScreen(state: MainState, onGoal: (Occurrence) -> Unit, onAdd: () -> Unit, onWorkspace: () -> Unit, onPet: () -> Unit = {}, onGoals: () -> Unit = {}, onStartCheckIn: (Occurrence) -> Unit = onGoal) {
    val today = state.now.atZone(ZoneId.systemDefault()).toLocalDate()
    val goals = state.snapshot.calendarOccurrences(today, today)
    val done = goals.count { state.snapshot.isCompleted(it.id) }
    val streak = remember(state.snapshot.goals, state.snapshot.completions, today) {
        DailyStreak.record(state.snapshot.goals, state.snapshot.completions.map { it.occurrence.id }.toSet(), today).count
    }
    val next = goals.firstOrNull { it.status(state.now, state.snapshot.isCompleted(it.id)) == OccurrenceStatus.AVAILABLE }
        ?: goals.firstOrNull { it.status(state.now, state.snapshot.isCompleted(it.id)) == OccurrenceStatus.UPCOMING }
    val recent = state.snapshot.completions.maxByOrNull { it.evidence.capturedAt }
    LazyColumn(contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)) {
        item { BrandHeader(today, stringResource(R.string.today), onWorkspace) }
        item {
            Column() {
                CompanionBanner(stringResource(R.string.encouragement), mascotWidth = 172.dp, mascotInset = 30.dp)
                if (next != null) {
                    HopCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(color = if (next.goal.category.id == GoalCategory.FITNESS.id) Color(0xFFFFE5A3) else SoftPurple, shape = CircleShape) {
                                Icon(next.goal.category.icon(), null, Modifier.padding(10.dp).size(28.dp), tint = Plum)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(next.goal.title + " · " + timeLabel(next.scheduledAt, next.goal.zoneId), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            val available = next.status(state.now, false) == OccurrenceStatus.AVAILABLE
                            val minutes = Duration.between(state.now, if (available) next.closesAt else next.opensAt).toMinutes().coerceAtLeast(0)
                            Column(Modifier.width(72.dp), horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.time_left, minutes / 60, minutes % 60), fontSize = if (currentLocale().language == "zh") 14.sp else 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                                Text(if (available) stringResource(R.string.remaining) else stringResource(R.string.opens_later, timeLabel(next.opensAt, next.goal.zoneId)), color = MutedPurple, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Place, null, Modifier.size(17.dp), tint = MutedPurple)
                            Text(next.goal.place.name, color = MutedPurple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        MapPreview(next.goal.place, Modifier.fillMaxWidth().height(94.dp), showLocate = false)
                        val canCheckIn = next.status(state.now, false) == OccurrenceStatus.AVAILABLE
                        Surface(onClick = { if (canCheckIn) onStartCheckIn(next) else onGoal(next) }, color = Golden, shape = RoundedCornerShape(17.dp)) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(if (next.goal.requirePhoto) Icons.Rounded.PhotoCamera else Icons.Rounded.CheckCircle, null, Modifier.size(32.dp), tint = Plum)
                                Spacer(Modifier.width(18.dp))
                                Column {
                                    Text(stringResource(if (!canCheckIn) R.string.view_goal else if (next.goal.requirePhoto) R.string.take_photo_check_in else R.string.check_in), fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else if (goals.isNotEmpty() && done == goals.size) {
                    EmptyState(stringResource(R.string.done_today), stringResource(R.string.done_today_description))
                } else if (goals.any { it.status(state.now, state.snapshot.isCompleted(it.id)) == OccurrenceStatus.MISSED }) {
                    HopCard {
                        Text(stringResource(R.string.home_day_summary), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.home_day_completed, done, goals.size), color = MutedPurple)
                        TextButton(onClick = onGoals) { Text(stringResource(R.string.your_goals)) }
                    }
                } else EmptyState(stringResource(R.string.empty_goals), stringResource(R.string.empty_goals_description))
                recent?.let { completion ->
                    HopCard(Modifier.padding(top = 12.dp)) {
                        Row(Modifier.fillMaxWidth().clickable { onGoal(completion.occurrence) }, verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PhotoImage(completion.evidence.photoPath, Modifier.width(96.dp).height(64.dp), completion.occurrence.goal.category.icon())
                            Column(Modifier.weight(1f)) {
                                Text(completion.occurrence.goal.title, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.verified_at, timeLabel(completion.evidence.capturedAt, completion.occurrence.goal.zoneId)), fontWeight = FontWeight.Bold)
                                Text(completion.occurrence.goal.place.name, color = MutedPurple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Plum)
                        }
                    }
                }
            }
        }
        item {
            HopCard(Modifier.padding(top = 14.dp)) {
                Row(Modifier.clickable(onClick = onPet), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Bunny(Modifier.width(56.dp).height(48.dp))
                    Text(stringResource(R.string.growing_together), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Plum)
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Toll, null, Modifier.size(36.dp).clickable(onClick = onPet), tint = ActiveGold)
                    Text(pluralStringResource(R.plurals.coins, state.snapshot.coinBalance, state.snapshot.coinBalance),
                        Modifier.weight(1f).clickable(onClick = onPet), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Box(Modifier.width(1.dp).height(36.dp).background(SoftPurple))
                    Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(32.dp).clickable(onClick = onGoals), tint = ActiveGold)
                    Column(Modifier.clickable(onClick = onGoals)) {
                        Text(streak.toString(), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(stringResource(R.string.streak_days), color = MutedPurple)
                    }
                }
            }
        }
        item { TextButton(onClick = onAdd) { Icon(Icons.Rounded.Add, null); Text(stringResource(R.string.new_goal)) } }
    }
}

@Composable
fun GoalsScreen(state: MainState, onGoal: (Occurrence) -> Unit, onEdit: (Goal) -> Unit, onAdd: () -> Unit,
    onDate: (LocalDate) -> Unit, readOnly: Boolean = false, ownerName: String? = null, modifier: Modifier = Modifier) {
    val today = state.now.atZone(ZoneId.systemDefault()).toLocalDate()
    var dateString by rememberSaveable { mutableStateOf(today.toString()) }
    var calendarMode by rememberSaveable { mutableIntStateOf(0) }
    val date = LocalDate.parse(dateString)
    val locale = currentLocale()
    val occurrences = remember(state.snapshot, date, today) { state.snapshot.calendarOccurrences(date, today) }
    LaunchedEffect(dateString) { onDate(date) }
    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { BrandHeader(today, showActions = !readOnly) }
            item {
                Row(Modifier.fillMaxWidth().height(74.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ownerName?.let { stringResource(R.string.friends_goals_for, it) } ?: stringResource(R.string.goals), style = MaterialTheme.typography.titleLarge)
                        Text(if (readOnly) stringResource(R.string.friends_read_only) else stringResource(R.string.plan_day), color = MutedPurple, fontSize = 13.sp)
                    }
                    Bunny(Modifier.width(112.dp).height(74.dp))
                }
            }
            item {
                Surface(color = Color.White, shape = RoundedCornerShape(21.dp)) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(Modifier.fillMaxWidth().height(36.dp).clip(CircleShape).background(Color(0xFFF2EDFF))) {
                            listOf(R.string.week, R.string.month, R.string.calendar_year).forEachIndexed { index, label ->
                                Surface(onClick = { calendarMode = index },
                                    color = if (calendarMode == index) Golden else Color.Transparent, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(stringResource(label), fontSize = 14.sp, fontWeight = if (calendarMode == index) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                        CalendarPeriod(state.snapshot, date, today, calendarMode,
                            onDate = { dateString = it.toString() }, onMonth = { dateString = it.toString(); calendarMode = 1 })

                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ownerName?.let { stringResource(R.string.friends_goals_for, it) } ?: stringResource(R.string.your_goals), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Text(pluralStringResource(R.plurals.goals_count, occurrences.size, occurrences.size), color = MutedPurple)
                }
            }
            if (occurrences.isEmpty()) item { EmptyState(stringResource(R.string.empty_date), stringResource(R.string.empty_date_description), Icons.Rounded.CalendarMonth) }
            items(occurrences, key = { it.id }) { occurrence ->
                GoalRow(occurrence, occurrence.status(state.now, state.snapshot.isCompleted(occurrence.id)),
                    photoPath = state.snapshot.completions.firstOrNull { it.occurrence.id == occurrence.id }?.evidence?.photoPath,
                    onClick = if (readOnly) null else { { onGoal(occurrence) } }, showLocation = !readOnly)
            }
            val paused = state.snapshot.goals.filter { it.paused }
            if (paused.isNotEmpty()) item { Text(stringResource(R.string.paused), style = MaterialTheme.typography.titleMedium) }
            items(paused, key = { it.id }) { goal ->
                val pausedContent: @Composable () -> Unit = {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PauseCircle, null, tint = MutedPurple)
                        Text(goal.title, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.paused), color = MutedPurple)
                    }
                }
                if (readOnly) Surface(color = SoftPurple, shape = RoundedCornerShape(17.dp), content = pausedContent)
                else Surface(onClick = { onEdit(goal) }, color = SoftPurple, shape = RoundedCornerShape(17.dp), content = pausedContent)
            }
        }
        if (!readOnly) FloatingActionButton(onClick = onAdd, containerColor = Golden, contentColor = Plum, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 12.dp).size(56.dp)) {
            Icon(Icons.Rounded.Add, stringResource(R.string.new_goal), Modifier.size(30.dp))
        }
    }
}

@Composable
fun HistoryScreen(state: MainState, onBack: (() -> Unit)? = null, onGoal: (Occurrence) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val history = (state.snapshot.occurrences + state.snapshot.completions.map { it.occurrence }).distinctBy { it.id }
        .filter { state.snapshot.isCompleted(it.id) || !state.now.isBefore(it.closesAt) }
        .sortedByDescending { it.scheduledAt }.filter {
            filter == 0 || if (filter == 1) state.snapshot.isCompleted(it.id) else !state.snapshot.isCompleted(it.id)
        }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PageHeading(stringResource(R.string.catalog_history), onBack = onBack) }
        item {
            Row(Modifier.padding(top = 7.dp, bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.all, R.string.verified, R.string.missed).forEachIndexed { index, label ->
                    Surface(onClick = { filter = index }, color = if (filter == index) Golden else SoftPurple,
                        shape = CircleShape, modifier = Modifier.weight(1f)) {
                        Text(stringResource(label), Modifier.padding(vertical = 7.dp), fontWeight = FontWeight.Bold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
        if (history.isEmpty()) item { EmptyState(stringResource(R.string.empty_history), stringResource(R.string.empty_history_description)) }
        items(history, key = { it.id }) { occurrence ->
            val completion = state.snapshot.completions.firstOrNull { it.occurrence.id == occurrence.id }
            Surface(onClick = { onGoal(occurrence) }, color = Color.White, shape = RoundedCornerShape(17.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PhotoImage(completion?.evidence?.photoPath, Modifier.width(94.dp).height(70.dp), occurrence.goal.category.icon())
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(occurrence.goal.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        HistoryMeta(Icons.Rounded.CalendarToday, dateLabel(occurrence.date))
                        HistoryMeta(Icons.Rounded.Schedule, timeLabel(occurrence.scheduledAt, occurrence.goal.zoneId))
                        HistoryMeta(Icons.Rounded.Place, occurrence.goal.place.name)
                    }
                    StatusPill(occurrence.status(state.now, completion != null))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MutedPurple)
                }
            }
        }
    }
}

@Composable
private fun HistoryMeta(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(12.dp), tint = MutedPurple)
        Text(text, color = MutedPurple, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
