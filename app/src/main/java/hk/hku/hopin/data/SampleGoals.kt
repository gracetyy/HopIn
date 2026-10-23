package hk.hku.hopin.data

import hk.hku.hopin.domain.*
import java.time.*

object SampleGoals {
    fun create(now: Instant, zone: ZoneId): GoalSnapshot {
        val today = now.atZone(zone).toLocalDate()
        val days = DayOfWeek.entries.toSet()
        return GoalSnapshot(goals = listOf(
            Goal(title = "Library session", category = GoalCategory.STUDY,
                place = Place("HKU Main Library", 22.2830, 114.1371), startDate = today,
                time = now.atZone(zone).toLocalTime().withSecond(0).withNano(0), zoneId = zone, weekdays = days),
            Goal(title = "Evening workout", category = GoalCategory.FITNESS,
                place = Place("HKU Sports Centre", 22.2834, 114.1349), startDate = today,
                time = LocalTime.of(18, 30), zoneId = zone, weekdays = days, requirePhoto = true),
            Goal(title = "Plan tomorrow", category = GoalCategory.PERSONAL,
                place = Place("HKU Main Building", 22.2838, 114.1378), startDate = today,
                time = LocalTime.of(20, 0), zoneId = zone),
        ))
    }
}
