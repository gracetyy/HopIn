package hk.hku.hopin.data

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupGoalProgressTest {
    private val today = LocalDate.of(2026, 11, 11)
    private val goal = GroupGoal("check_in", "Check in at HKU", 3, "2026-11-09", "2026-11-16")

    @Test
    fun checkInsInsideTheWindowFillTheGroupBar() {
        val members = listOf(
            member("maya", "2026-11-10T02:00:00Z", "2026-11-08T02:00:00Z"),
            member("leo", "2026-11-11T02:00:00Z"),
            member("sam"),
        )

        val progress = groupGoalProgress(goal, members, today, ZoneOffset.UTC)

        assertEquals(2, progress.completed)
        assertEquals(3, progress.target)
        assertEquals(5, progress.daysLeft)
        assertEquals(listOf(1, 1, 0), progress.members.map { it.completed })
    }

    @Test
    fun collectiveCheckInsStopAtTheTarget() {
        val members = listOf(
            member("maya", "2026-11-10T02:00:00Z", "2026-11-11T02:00:00Z"),
            member("leo", "2026-11-12T02:00:00Z", "2026-11-13T02:00:00Z"),
        )

        val progress = groupGoalProgress(goal, members, today, ZoneOffset.UTC)

        assertEquals(3, progress.completed)
        assertEquals(2, progress.members[0].completed)
    }

    @Test
    fun streakCountsDistinctDays() {
        val streak = goal.copy(kind = "streak", target = 7)
        val members = listOf(member("maya", "2026-11-10T02:00:00Z", "2026-11-10T08:00:00Z", "2026-11-11T02:00:00Z"))

        val progress = groupGoalProgress(streak, members, today, ZoneOffset.UTC)

        assertEquals(2, progress.completed)
        assertEquals(2, progress.members.single().completed)
    }

    private fun member(name: String, vararg times: String) = GroupMember(
        userId = name,
        username = name,
        displayName = name,
        owner = false,
        pet = null,
        stats = FriendStats(),
        todayStatus = "",
        todayTitle = "",
        todayTime = "",
        activities = times.map { FriendActivity("Check in", it, 1) },
    )
}
