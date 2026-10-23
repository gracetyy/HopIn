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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.time.*
import java.time.format.TextStyle

@Composable
fun HomeScreen(state: MainState, onGoal: (Occurrence) -> Unit, onAdd: () -> Unit, onWorkspace: () -> Unit) {
    val today = state.now.atZone(ZoneId.systemDefault()).toLocalDate()
    val goals = state.snapshot.occurrencesOn(today)
    val done = goals.count { state.snapshot.isCompleted(it.id) }
    val next = goals.firstOrNull { it.status(state.now, state.snapshot.isCompleted(it.id)) == OccurrenceStatus.AVAILABLE }
        ?: goals.firstOrNull { it.status(state.now, state.snapshot.isCompleted(it.id)) == OccurrenceStatus.UPCOMING }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                    Text(dateLabel(today), color = MutedPurple)
                }
                IconButton(onClick = onWorkspace, modifier = Modifier.background(SoftPurple, CircleShape)) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.more), tint = Plum)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Bunny()
                Surface(color = SoftPurple, shape = RoundedCornerShape(24.dp)) {
                    Text(stringResource(R.string.encouragement), Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        item {
            if (next != null) HopCard {
                Text(stringResource(R.string.next_goal), color = MutedPurple, style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(next.goal.category.icon(), null, Modifier.size(32.dp), tint = MutedPurple)
                    Column(Modifier.weight(1f)) {
                        Text(next.goal.title, style = MaterialTheme.typography.titleLarge)
                        Text(timeLabel(next.scheduledAt, next.goal.zoneId), color = MutedPurple)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Place, null, tint = MutedPurple)
                    Text(next.goal.place.name, color = MutedPurple)
                }
                Text(stringResource(R.string.window_description, timeLabel(next.opensAt, next.goal.zoneId),
                    timeLabel(next.closesAt, next.goal.zoneId)), color = MutedPurple, style = MaterialTheme.typography.bodyMedium)
                PrimaryAction(stringResource(R.string.check_in), { onGoal(next) }, icon = Icons.Rounded.PhotoCamera)
            } else EmptyState(stringResource(if (goals.isNotEmpty() && done == goals.size) R.string.done_today else R.string.empty_goals),
                stringResource(if (goals.isNotEmpty() && done == goals.size) R.string.done_today_description else R.string.empty_goals_description))
        }
        item {
            HopCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.daily_progress), style = MaterialTheme.typography.titleMedium)
                Text(pluralStringResource(R.plurals.progress_count, goals.size, done, goals.size), color = MutedPurple)
                LinearProgressIndicator(progress = { if (goals.isEmpty()) 0f else done.toFloat() / goals.size },
                    modifier = Modifier.fillMaxWidth().height(8.dp), color = Golden, trackColor = SoftPurple)
                Text(pluralStringResource(R.plurals.coins, state.snapshot.coinBalance, state.snapshot.coinBalance), style = MaterialTheme.typography.titleLarge)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.today), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onAdd) { Icon(Icons.Rounded.Add, null); Text(stringResource(R.string.new_goal)) }
            }
        }
        items(goals, key = { it.id }) { occurrence ->
            GoalRow(occurrence, occurrence.status(state.now, state.snapshot.isCompleted(occurrence.id))) { onGoal(occurrence) }
        }
        item { Notice(stringResource(R.string.local_workspace)) }
    }
}

@Composable
fun GoalsScreen(state: MainState, onGoal: (Occurrence) -> Unit, onEdit: (Goal) -> Unit, onAdd: () -> Unit,
    onDate: (LocalDate) -> Unit) {
    val today = state.now.atZone(ZoneId.systemDefault()).toLocalDate()
    var dateString by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(dateString)
    val start = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val locale = currentLocale()
    val occurrences = state.snapshot.occurrencesOn(date)
    LaunchedEffect(dateString) { onDate(date) }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { PageHeading(stringResource(R.string.goals), stringResource(R.string.editor_intro)) }
        item {
            HopCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { dateString = date.minusWeeks(1).toString() }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.month_previous))
                    }
                    Text(dateLabel(date), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { dateString = today.toString() }) { Text(stringResource(R.string.today)) }
                    IconButton(onClick = { dateString = date.plusWeeks(1).toString() }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.month_next))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (0L..6L).forEach { offset ->
                        val day = start.plusDays(offset)
                        val selected = day == date
                        Surface(onClick = { dateString = day.toString() }, color = if (selected) Golden else Color.Transparent,
                            shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(8.dp))
                                Text(day.dayOfMonth.toString(), fontWeight = FontWeight.Bold)
                                if (day == today) Box(Modifier.padding(top = 4.dp).size(5.dp).background(Plum, CircleShape))
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.your_goals), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text(pluralStringResource(R.plurals.goals_count, occurrences.size, occurrences.size), color = MutedPurple)
            }
        }
        if (occurrences.isEmpty()) item {
            EmptyState(stringResource(R.string.empty_date), stringResource(R.string.empty_date_description), Icons.Rounded.CalendarMonth)
        }
        items(occurrences, key = { it.id }) { occurrence ->
            GoalRow(occurrence, occurrence.status(state.now, state.snapshot.isCompleted(occurrence.id))) { onGoal(occurrence) }
        }
        val paused = state.snapshot.goals.filter { it.paused }
        if (paused.isNotEmpty()) item { Text(stringResource(R.string.paused), style = MaterialTheme.typography.titleMedium) }
        items(paused, key = { it.id }) { goal ->
            Surface(onClick = { onEdit(goal) }, color = SoftPurple, shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PauseCircle, null, tint = MutedPurple)
                    Text(goal.title, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.paused), color = MutedPurple)
                }
            }
        }
        item { PrimaryAction(stringResource(R.string.new_goal), onAdd, icon = Icons.Rounded.Add) }
    }
}

@Composable
fun HistoryScreen(state: MainState, onGoal: (Occurrence) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val history = state.snapshot.occurrences.filter {
        state.snapshot.isCompleted(it.id) || !state.now.isBefore(it.closesAt)
    }.sortedByDescending { it.scheduledAt }.filter {
        filter == 0 || if (filter == 1) state.snapshot.isCompleted(it.id) else !state.snapshot.isCompleted(it.id)
    }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { PageHeading(stringResource(R.string.history), stringResource(R.string.history_intro)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(R.string.all, R.string.verified, R.string.missed).forEachIndexed { index, label ->
                    FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(stringResource(label)) })
                }
            }
        }
        if (history.isEmpty()) item { EmptyState(stringResource(R.string.empty_history), stringResource(R.string.empty_history_description)) }
        items(history, key = { it.id }) { occurrence ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(dateLabel(occurrence.date), color = MutedPurple, style = MaterialTheme.typography.labelLarge)
                GoalRow(occurrence, occurrence.status(state.now, state.snapshot.isCompleted(occurrence.id))) { onGoal(occurrence) }
            }
        }
    }
}
