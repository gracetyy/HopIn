package hk.hku.hopin.ui

import hk.hku.hopin.domain.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class CalendarDataTest {
    private val today = LocalDate.of(2026, 10, 24)
    private fun goal() = Goal(id = "daily", title = "Study", category = GoalCategory.STUDY,
        place = Place("Library", 22.28, 114.13), startDate = today.minusDays(10), time = LocalTime.NOON,
        weekdays = DayOfWeek.entries.toSet())

    @Test fun selectedFutureDayIsReadyBeforeMaterialization() {
        val goal = goal()
        val snapshot = GoalSnapshot(goals = listOf(goal))
        assertEquals(listOf(goal.occurrence(today.plusDays(2))), snapshot.calendarOccurrences(today.plusDays(2), today))
    }

    @Test fun retainedHistoryKeepsOriginalScheduleAfterGoalEdit() {
        val goal = goal()
        val yesterday = today.minusDays(1)
        val original = goal.occurrence(yesterday)
        val snapshot = GoalSnapshot(goals = listOf(goal.copy(time = LocalTime.MIDNIGHT)), occurrences = listOf(original))
        assertEquals(listOf(original), snapshot.calendarOccurrences(yesterday, today))
        assertTrue(snapshot.calendarOccurrences(today.minusDays(2), today).isEmpty())
    }

    @Test fun editedFutureScheduleUsesCurrentGoal() {
        val goal = goal()
        val future = today.plusDays(2)
        val updated = goal.copy(time = LocalTime.of(14, 0))
        val snapshot = GoalSnapshot(goals = listOf(updated), occurrences = listOf(goal.occurrence(future)))
        assertEquals(listOf(updated.occurrence(future)), snapshot.calendarOccurrences(future, today))
    }

    @Test fun completionSuppliesRetainedDayAndSummary() {
        val occurrence = goal().occurrence(today.minusDays(1))
        val completion = Completion(occurrence, CheckInEvidence(occurrence.scheduledAt, null))
        val snapshot = GoalSnapshot(completions = listOf(completion))
        assertEquals(CalendarDaySummary(1, 1), snapshot.calendarSummary(occurrence.date, today))
        assertEquals(CalendarDaySummary(0, 0), snapshot.calendarSummary(today, today))
    }

    @Test fun retainedAndProjectedCurrentDayRemainUnique() {
        val goal = goal()
        val occurrence = goal.occurrence(today)
        val snapshot = GoalSnapshot(goals = listOf(goal), occurrences = listOf(occurrence))
        assertEquals(listOf(occurrence), snapshot.calendarOccurrences(today, today))
    }
}
