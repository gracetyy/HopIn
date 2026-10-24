package hk.hku.hopin.platform

import hk.hku.hopin.domain.GoalSnapshot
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
        if (goal == null || !goal.occursOn(date)) return@mapNotNull null
        val current = goal.occurrence(date)
        if (current.scheduledAt != reminder.scheduledAt || now.isBefore(current.opensAt)) return@mapNotNull null
        reminder.copy(title = goal.title, placeName = goal.place.name)
    }

internal fun reminderCandidates(snapshot: GoalSnapshot, now: Instant, delivered: Set<String>): List<Occurrence> =
    snapshot.goals.filterNot { it.paused }.flatMap { goal ->
        val first = maxOf(goal.startDate, now.minusSeconds(goal.minutesAfter.toLong() * 60).atZone(goal.zoneId).toLocalDate())
        val last = maxOf(goal.startDate, now.plusSeconds(goal.minutesBefore.toLong() * 60).atZone(goal.zoneId).toLocalDate()).plusDays(7)
        generateSequence(first) { it.plusDays(1) }
            .takeWhile { !it.isAfter(last) }
            .filter { goal.occursOn(it) }
            .map { goal.occurrence(it) }
            .filter { it.closesAt.isAfter(now) && !snapshot.isCompleted(it.id) && it.id !in delivered }
            .toList()
    }
