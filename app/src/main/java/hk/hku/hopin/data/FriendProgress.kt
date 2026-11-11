package hk.hku.hopin.data

import hk.hku.hopin.domain.Completion
import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.Occurrence
import java.time.Instant
import java.time.LocalDate

fun friendGoals(
    goals: List<Goal>,
    occurrences: List<Occurrence>,
    completions: List<Completion>,
    today: LocalDate,
    now: Instant,
): List<FriendGoal> = goals.map { goal ->
    val scheduled = occurrences.filter { it.goal.id == goal.id }
    val done = completions.filter { it.occurrence.goal.id == goal.id }
    val status = if (!goal.occursOn(today)) {
        "unscheduled"
    } else {
        val occurrence = scheduled.firstOrNull { it.date == today } ?: goal.occurrence(today)
        val completed = done.any { it.occurrence.id == occurrence.id }
        occurrence.status(now, completed).name.lowercase()
    }
    FriendGoal(
        title = goal.title,
        category = goal.category.name,
        time = goal.time.toString(),
        weekdays = goal.weekdays.sorted().joinToString(",") { it.name },
        startDate = goal.startDate.toString(),
        recurrence = goal.recurrence.name,
        repeatInterval = goal.repeatInterval,
        paused = goal.paused,
        zoneId = goal.zoneId.id,
        categoryIcon = goal.category.iconKey,
        categoryColor = goal.category.colorHex,
        status = status,
        progressCompleted = done.size,
        progressScheduled = scheduled.size,
        pledge = goal.pledge,
        sharePhoto = goal.shareCheckInPhoto,
    )
}

fun friendStats(completions: List<Completion>, streak: Int, coins: Int) =
    FriendStats(completions.size, streak.coerceAtLeast(0), coins.coerceAtLeast(0))

fun friendActivities(completions: List<Completion>): List<FriendActivity> =
    completions.sortedByDescending { it.evidence.capturedAt }.take(12).map { completion ->
        val raw = completion.evidence.photoPath.orEmpty()
        val shared = completion.occurrence.goal.shareCheckInPhoto && raw.startsWith("cloud:")
        FriendActivity(
            title = completion.occurrence.goal.title,
            at = completion.evidence.capturedAt.toString(),
            coins = completion.coins,
            photoPath = if (shared) sharedPhotoModel(raw.removePrefix("cloud:")).orEmpty() else "",
        )
    }
