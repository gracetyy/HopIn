package hk.hku.hopin.platform

import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.Occurrence
import java.time.Instant
import java.time.LocalDate

/** Keeps inbox links aligned with the schedule while retaining real historical occurrences. */
internal fun reconcileReminders(snapshot: GoalSnapshot, reminders: List<GoalReminder>, now: Instant): List<GoalReminder> =
    reminders.mapNotNull { reminder ->
        val retained = snapshot.occurrences.firstOrNull { it.id == reminder.occurrenceId }
            ?: snapshot.completions.firstOrNull { it.occurrence.id == reminder.occurrenceId }?.occurrence
        if (snapshot.isCompleted(reminder.occurrenceId)) return@mapNotNull reminder.copy(read = true)
        if (retained != null && !now.isBefore(retained.closesAt)) return@mapNotNull reminder
        val date = LocalDate.parse(reminder.occurrenceId.substringAfterLast(':'))
        val goal = snapshot.goals.firstOrNull { it.id == reminder.occurrenceId.substringBeforeLast(':') }
        if (goal == null || !goal.reminderEnabled || !goal.occursOn(date)) return@mapNotNull null
        val current = goal.occurrence(date)
        if (current.scheduledAt != reminder.scheduledAt || now.isBefore(current.remindsAt())) return@mapNotNull null
        reminder.copy(title = goal.title, placeName = goal.place.name)
    }

internal fun reminderCandidates(snapshot: GoalSnapshot, now: Instant, delivered: Set<String>): List<Occurrence> =
    reminderCandidates(snapshot.goals, snapshot.completions.mapTo(mutableSetOf()) { it.occurrence.id }, now, delivered)

internal fun reminderCandidates(goals: List<Goal>, completed: Set<String>, now: Instant, delivered: Set<String>): List<Occurrence> =
    goals.filter { !it.paused && it.reminderEnabled }.flatMap { goal ->
        val first = maxOf(goal.startDate, now.minusSeconds(goal.minutesAfter.toLong() * 60).atZone(goal.zoneId).toLocalDate())
        val dueThrough = maxOf(goal.startDate, now.plusSeconds(goal.reminderMinutesBefore.toLong() * 60).atZone(goal.zoneId).toLocalDate())
        generateSequence(goal.nextDate(first)) { goal.nextDate(it.plusDays(1)) }
            .takeWhile { !it.isAfter(dueThrough) || it == goal.nextDate(dueThrough.plusDays(1)) }
            .map { goal.occurrence(it) }
            .filter { it.closesAt.isAfter(now) && it.id !in completed && it.id !in delivered }
            .toList()
    }

internal fun Occurrence.remindsAt(): Instant = scheduledAt.minusSeconds(goal.reminderMinutesBefore.toLong() * 60)
