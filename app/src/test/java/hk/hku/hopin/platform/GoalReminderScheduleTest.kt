package hk.hku.hopin.platform

import hk.hku.hopin.domain.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class GoalReminderScheduleTest {
    private val now = Instant.parse("2026-10-24T12:00:00Z")
    private fun goal(date: LocalDate = LocalDate.of(2026, 10, 24)) = Goal(
        id = "goal", title = "Study", category = GoalCategory.STUDY,
        place = Place("Library", 22.28, 114.13), startDate = date,
        time = LocalTime.of(12, 30), zoneId = ZoneOffset.UTC,
    )

    @Test fun futureOneOffIsScheduled() {
        val goal = goal(LocalDate.of(2027, 1, 5))
        assertEquals(listOf(goal.occurrence(goal.startDate)), reminderCandidates(GoalSnapshot(goals = listOf(goal)), now, emptySet()))
    }

    @Test fun pausedGoalHasNoReminder() {
        assertTrue(reminderCandidates(GoalSnapshot(goals = listOf(goal().copy(paused = true))), now, emptySet()).isEmpty())
    }

    @Test fun deliveredOccurrenceAdvancesWeeklySchedule() {
        val goal = goal().copy(weekdays = setOf(DayOfWeek.SATURDAY), recurrence = Recurrence.WEEKLY)
        val candidates = reminderCandidates(GoalSnapshot(goals = listOf(goal)), now, setOf("goal:2026-10-24"))
        assertEquals(LocalDate.of(2026, 10, 31), candidates.first().date)
    }

    @Test fun completedOccurrenceHasNoReminder() {
        val goal = goal()
        val occurrence = goal.occurrence(goal.startDate)
        val completion = Completion(occurrence, CheckInEvidence(now, null))
        assertTrue(reminderCandidates(GoalSnapshot(goals = listOf(goal), completions = listOf(completion)), now, emptySet()).isEmpty())
    }
    private fun reminder(goal: Goal = goal()) = goal.occurrence(goal.startDate).let {
        GoalReminder(it.id, it.id, goal.title, goal.place.name, it.scheduledAt)
    }

    @Test fun movingNotifiedGoalToTomorrowRemovesObsoleteLink() {
        val old = reminder()
        val moved = goal().copy(startDate = goal().startDate.plusDays(1))
        val snapshot = GoalSnapshot(goals = listOf(moved))
        assertTrue(reconcileReminders(snapshot, listOf(old), now).isEmpty())
        assertEquals(moved.startDate, reminderCandidates(snapshot, now, emptySet()).first().date)
    }

    @Test fun changingTimeRearmsSameOccurrence() {
        val old = reminder()
        val moved = goal().copy(time = LocalTime.of(15, 0))
        val snapshot = GoalSnapshot(goals = listOf(moved), occurrences = listOf(moved.occurrence(moved.startDate)))
        val inbox = reconcileReminders(snapshot, listOf(old), now)
        assertTrue(inbox.isEmpty())
        assertEquals(moved.occurrence(moved.startDate), reminderCandidates(snapshot, now, inbox.map { it.occurrenceId }.toSet()).single())
    }

    @Test fun changingReminderTimingRearmsReminderForLater() {
        val target = goal().copy(reminderMinutesBefore = 0)
        val snapshot = GoalSnapshot(goals = listOf(target), occurrences = listOf(target.occurrence(target.startDate)))
        assertTrue(reconcileReminders(snapshot, listOf(reminder()), now).isEmpty())
        assertEquals(now.plusSeconds(30 * 60), reminderCandidates(snapshot, now, emptySet()).single().remindsAt())
    }

    @Test fun actualHistoricalAndCompletedOccurrencesKeepTheirInboxLinks() {
        val target = goal()
        val occurrence = target.occurrence(target.startDate)
        val snapshot = GoalSnapshot(occurrences = listOf(occurrence))
        assertEquals(listOf(reminder()), reconcileReminders(snapshot, listOf(reminder()), occurrence.closesAt))
        val completed = snapshot.copy(completions = listOf(Completion(occurrence, CheckInEvidence(now, null))))
        assertEquals(listOf(reminder().copy(read = true)), reconcileReminders(completed, listOf(reminder()), now))
    }

    @Test fun goalReminderCanBeDisabled() {
        val goal = goal().copy(reminderEnabled = false)
        assertTrue(reminderCandidates(GoalSnapshot(goals = listOf(goal)), now, emptySet()).isEmpty())
    }

    @Test fun reminderTimeIsIndependentOfCheckInWindow() {
        val goal = goal().copy(minutesBefore = 5, reminderMinutesBefore = 60)
        val occurrence = reminderCandidates(GoalSnapshot(goals = listOf(goal)), now, emptySet()).single()
        assertEquals(Instant.parse("2026-10-24T11:30:00Z"), occurrence.remindsAt())
        assertEquals(Instant.parse("2026-10-24T12:25:00Z"), occurrence.opensAt)
    }

    @Test fun monthlyReminderArmsNextOccurrenceBeyondAWeek() {
        val goal = goal(LocalDate.of(2026, 10, 1)).copy(recurrence = Recurrence.MONTHLY)
        assertEquals(LocalDate.of(2026, 11, 1), reminderCandidates(GoalSnapshot(goals = listOf(goal)), now, emptySet()).first().date)
    }

}
