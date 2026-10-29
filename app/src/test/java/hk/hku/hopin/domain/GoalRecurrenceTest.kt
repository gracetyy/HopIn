package hk.hku.hopin.domain

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class GoalRecurrenceTest {
    private val goal = Goal(title = "Library", category = GoalCategory.STUDY,
        place = Place("Library", 22.28, 114.13), startDate = LocalDate.of(2026, 1, 31), time = LocalTime.NOON)

    @Test fun monthlyScheduleSkipsMonthsThatLackTheDate() {
        val monthly = goal.copy(recurrence = Recurrence.MONTHLY)
        assertFalse(monthly.occursOn(LocalDate.of(2026, 2, 28)))
        assertEquals(LocalDate.of(2026, 3, 31), monthly.nextDate(LocalDate.of(2026, 2, 1)))
    }

    @Test fun weeklyIntervalsUseCalendarWeeksAndSelectedDays() {
        val weekly = goal.copy(startDate = LocalDate.of(2026, 10, 28), recurrence = Recurrence.WEEKLY,
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), repeatInterval = 2)
        assertFalse(weekly.occursOn(LocalDate.of(2026, 11, 2)))
        assertEquals(LocalDate.of(2026, 11, 9), weekly.nextDate(LocalDate.of(2026, 10, 29)))
    }

    @Test fun dailyIntervalHonorsInclusiveEndDate() {
        val daily = goal.copy(recurrence = Recurrence.DAILY, repeatInterval = 2, endDate = goal.startDate.plusDays(4))
        assertTrue(daily.occursOn(goal.startDate.plusDays(4)))
        assertFalse(daily.occursOn(goal.startDate.plusDays(6)))
        assertNull(daily.nextDate(goal.startDate.plusDays(5)))
    }

    @Test fun leapDayYearlyScheduleFindsNextLeapYear() {
        val leap = goal.copy(startDate = LocalDate.of(2024, 2, 29), recurrence = Recurrence.YEARLY)
        assertEquals(LocalDate.of(2028, 2, 29), leap.nextDate(LocalDate.of(2025, 1, 1)))
    }
}
