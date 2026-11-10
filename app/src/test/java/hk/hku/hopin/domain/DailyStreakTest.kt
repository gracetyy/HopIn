package hk.hku.hopin.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyStreakTest {
    private val monday = LocalDate.of(2026, 11, 9)
    private val empty = StreakRecord(0, 0, null, null)

    @Test
    fun completeScheduledDayIncreasesCount() {
        val next = DailyStreak.closeDay(empty, StreakDay(monday, scheduled = 2, completed = 2))

        assertEquals(1, next.count)
        assertEquals(monday, next.lastClosedDate)
    }

    @Test
    fun secondCompleteDayIncreasesCountAgain() {
        val first = DailyStreak.closeDay(empty, StreakDay(monday, scheduled = 1, completed = 1))
        val second = DailyStreak.closeDay(first, StreakDay(monday.plusDays(1), scheduled = 1, completed = 1))

        assertEquals(2, second.count)
    }

    @Test
    fun missWithoutCouponResetsCount() {
        val opened = DailyStreak.closeDay(StreakRecord(4, 0, null, null), StreakDay(monday, scheduled = 0, completed = 0))
        val spent = DailyStreak.closeDay(opened, StreakDay(monday.plusDays(1), scheduled = 2, completed = 0))
        val reset = DailyStreak.closeDay(spent, StreakDay(monday.plusDays(2), scheduled = 2, completed = 1))

        assertEquals(0, spent.coupons)
        assertEquals(4, spent.count)
        assertEquals(0, reset.count)
        assertEquals(0, reset.coupons)
    }

    @Test
    fun completeDayAfterResetStartsAtOne() {
        val reset = DailyStreak.closeDay(
            StreakRecord(0, 0, monday.plusDays(2), monday),
            StreakDay(monday.plusDays(3), scheduled = 1, completed = 1),
        )

        assertEquals(1, reset.count)
    }

    @Test
    fun dayWithNoScheduledGoalsLeavesCountUnchanged() {
        val record = StreakRecord(3, 1, monday, monday)
        val next = DailyStreak.closeDay(record, StreakDay(monday.plusDays(1), scheduled = 0, completed = 0))

        assertEquals(3, next.count)
        assertEquals(1, next.coupons)
    }

    @Test
    fun firstDayOfWeekGrantsOneCoupon() {
        val next = DailyStreak.closeDay(empty, StreakDay(monday, scheduled = 0, completed = 0))

        assertEquals(1, next.coupons)
        assertEquals(monday, next.couponWeek)
        assertEquals(0, next.count)
    }

    @Test
    fun secondDayOfSameWeekDoesNotGrantAnotherCoupon() {
        val opened = DailyStreak.closeDay(empty, StreakDay(monday, scheduled = 0, completed = 0))
        val next = DailyStreak.closeDay(opened, StreakDay(monday.plusDays(1), scheduled = 0, completed = 0))

        assertEquals(1, next.coupons)
        assertEquals(monday, next.couponWeek)
    }

    @Test
    fun nextWeekGrantsOneMoreCoupon() {
        val opened = DailyStreak.closeDay(empty, StreakDay(monday, scheduled = 0, completed = 0))
        val next = DailyStreak.closeDay(opened, StreakDay(monday.plusWeeks(1), scheduled = 0, completed = 0))

        assertEquals(2, next.coupons)
        assertEquals(monday.plusWeeks(1), next.couponWeek)
    }

    @Test
    fun missWithCouponKeepsCountAndSpendsCoupon() {
        val record = StreakRecord(5, 1, monday, monday)
        val next = DailyStreak.closeDay(record, StreakDay(monday.plusDays(1), scheduled = 3, completed = 2))

        assertEquals(5, next.count)
        assertEquals(0, next.coupons)
    }

    @Test
    fun couponGrantedOnMissDaySavesThatDay() {
        val next = DailyStreak.closeDay(StreakRecord(4, 0, null, null), StreakDay(monday, scheduled = 2, completed = 0))

        assertEquals(4, next.count)
        assertEquals(0, next.coupons)
        assertEquals(monday, next.couponWeek)
    }

    @Test
    fun restDayOpensWeekWithoutChangingCount() {
        val next = DailyStreak.closeDay(StreakRecord(6, 0, null, null), StreakDay(monday, scheduled = 0, completed = 0))

        assertEquals(6, next.count)
        assertEquals(1, next.coupons)
    }

    @Test
    fun alreadyClosedDateIsIgnored() {
        val record = StreakRecord(2, 1, monday.plusDays(1), monday)
        val next = DailyStreak.closeDay(record, StreakDay(monday, scheduled = 4, completed = 0))

        assertEquals(record, next)
    }

    @Test
    fun closeDaysAppliesDatesInOrder() {
        val next = DailyStreak.closeDays(empty, listOf(
            StreakDay(monday.plusDays(1), scheduled = 1, completed = 1),
            StreakDay(monday, scheduled = 1, completed = 1),
        ))

        assertEquals(2, next.count)
        assertEquals(monday.plusDays(1), next.lastClosedDate)
    }

    @Test
    fun recordUsesCompletedOccurrenceIds() {
        val monday = LocalDate.of(2026, 11, 9)
        val goal = Goal(
            id = "read",
            title = "Read",
            category = GoalCategory.STUDY,
            place = Place("Library", 0.0, 0.0),
            startDate = monday,
            time = LocalTime.NOON,
            zoneId = ZoneOffset.UTC,
            recurrence = Recurrence.DAILY,
        )

        val opened = DailyStreak.record(listOf(goal), setOf("read:$monday"), monday)
        val missedNextDay = DailyStreak.record(listOf(goal), setOf("read:$monday"), monday.plusDays(1))

        assertEquals(1, opened.count)
        assertEquals(1, opened.coupons)
        assertEquals(1, missedNextDay.count)
        assertEquals(0, missedNextDay.coupons)
    }
}
