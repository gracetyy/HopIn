package hk.hku.hopin.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class StreakRecord(
    val count: Int,
    val coupons: Int,
    val lastClosedDate: LocalDate?,
    val couponWeek: LocalDate?,
) {
    init {
        require(count >= 0)
        require(coupons >= 0)
    }
}

data class StreakDay(val date: LocalDate, val scheduled: Int, val completed: Int) {
    init {
        require(scheduled >= 0)
        require(completed >= 0)
    }
}

object DailyStreak {
    fun closeDay(record: StreakRecord, day: StreakDay): StreakRecord {
        if (record.lastClosedDate != null && !day.date.isAfter(record.lastClosedDate)) return record
        val week = day.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val granted = if (record.couponWeek == week) record else record.copy(coupons = record.coupons + 1, couponWeek = week)
        val next = when {
            day.scheduled == 0 -> granted
            day.completed >= day.scheduled -> granted.copy(count = granted.count + 1)
            granted.coupons > 0 -> granted.copy(coupons = granted.coupons - 1)
            else -> granted.copy(count = 0)
        }
        return next.copy(lastClosedDate = day.date)
    }

    fun closeDays(record: StreakRecord, days: List<StreakDay>): StreakRecord =
        days.sortedBy { it.date }.fold(record) { current, day -> closeDay(current, day) }

    fun record(goals: List<Goal>, completedOccurrenceIds: Set<String>, today: LocalDate): StreakRecord {
        val start = goals.minOfOrNull { it.startDate }
        val first = if (start == null || start.isAfter(today)) today else start
        val days = mutableListOf<StreakDay>()
        var date = first
        while (!date.isAfter(today)) {
            val scheduledGoals = goals.filter { it.occursOn(date) }
            days += StreakDay(
                date,
                scheduledGoals.size,
                scheduledGoals.count { completedOccurrenceIds.contains("${it.id}:$date") },
            )
            date = date.plusDays(1)
        }
        return closeDays(StreakRecord(0, 0, null, null), days)
    }
}
