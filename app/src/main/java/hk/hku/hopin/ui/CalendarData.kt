package hk.hku.hopin.ui

import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.domain.Occurrence
import java.time.LocalDate

/** Retained days preserve the schedule captured when they occurred. */
fun GoalSnapshot.calendarOccurrences(date: LocalDate, today: LocalDate): List<Occurrence> {
    val retained = (occurrences + completions.map { it.occurrence }).filter { it.date == date && (date <= today || isCompleted(it.id)) }
    val projected = if (date >= today) goals.filter { it.occursOn(date) }.map { it.occurrence(date) } else emptyList()
    return (retained + projected).distinctBy { it.id }.sortedBy { it.scheduledAt }
}

data class CalendarDaySummary(val scheduled: Int, val completed: Int)

fun GoalSnapshot.calendarSummary(date: LocalDate, today: LocalDate): CalendarDaySummary {
    val day = calendarOccurrences(date, today)
    return CalendarDaySummary(day.size, day.count { isCompleted(it.id) })
}
