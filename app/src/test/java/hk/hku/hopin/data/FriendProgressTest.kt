package hk.hku.hopin.data

import hk.hku.hopin.domain.CheckInEvidence
import hk.hku.hopin.domain.Completion
import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.GoalCategory
import hk.hku.hopin.domain.Place
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class FriendProgressTest {
    private val today = LocalDate.of(2026, 11, 10)

    @Test
    fun completedGoalReportsCompletedStatusAndCount() {
        val goal = goal(today, pledge = "Show up", sharePhoto = true)
        val occurrence = goal.occurrence(today)
        val completion = Completion(occurrence, CheckInEvidence(occurrence.scheduledAt, null))

        val published = friendGoals(listOf(goal), listOf(occurrence), listOf(completion), today, occurrence.scheduledAt).single()

        assertEquals("completed", published.status)
        assertEquals(1, published.progressCompleted)
        assertEquals(1, published.progressScheduled)
        assertEquals("Show up", published.pledge)
        assertEquals(true, published.sharePhoto)
        assertEquals("Read chapter", published.title)
        assertEquals("Study", published.category)
        assertEquals(today.toString(), published.startDate)
    }

    @Test
    fun missedGoalReportsMissed() {
        val goal = goal(today)
        val occurrence = goal.occurrence(today)

        val published = friendGoals(listOf(goal), listOf(occurrence), emptyList(), today, occurrence.closesAt).single()

        assertEquals("missed", published.status)
        assertEquals(0, published.progressCompleted)
        assertEquals(1, published.progressScheduled)
        assertEquals("", published.pledge)
        assertEquals(false, published.sharePhoto)
    }

    @Test
    fun goalOnAnotherDayIsUnscheduledAndDoesNotUseOtherProgress() {
        val todayGoal = goal(today)
        val other = goal(today.plusDays(1), title = "Later")
        val occurrence = todayGoal.occurrence(today)
        val completion = Completion(occurrence, CheckInEvidence(occurrence.scheduledAt, null))

        val published = friendGoals(
            listOf(todayGoal, other),
            listOf(occurrence),
            listOf(completion),
            today,
            occurrence.scheduledAt,
        )

        assertEquals("unscheduled", published[1].status)
        assertEquals(0, published[1].progressCompleted)
        assertEquals(0, published[1].progressScheduled)
        assertEquals(1, published[0].progressCompleted)
        assertEquals("Later", published[1].title)
    }

    @Test
    fun activityPhotoFollowsTheShareChoice() {
        val cloud = "cloud:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa/bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb.jpg"
        val shared = completion(goal(today, sharePhoto = true), cloud, Instant.parse("2026-11-10T15:00:00Z"), 10)
        val hidden = completion(goal(today, sharePhoto = false), cloud, Instant.parse("2026-11-10T14:00:00Z"), 1)
        val local = completion(goal(today, title = "Local", sharePhoto = true), "check-in.jpg", Instant.parse("2026-11-10T13:00:00Z"), 1)

        val activities = friendActivities(listOf(local, hidden, shared))

        assertEquals(listOf("Read chapter", "Read chapter", "Local"), activities.map { it.title })
        assertEquals("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa/bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb.jpg", activities[0].photoPath)
        assertEquals("", activities[1].photoPath)
        assertEquals("", activities[2].photoPath)
        assertEquals(10, activities[0].coins)
        assertEquals(3, friendStats(listOf(shared, hidden, local), 4, 12).checkIns)
        assertEquals(4, friendStats(listOf(shared), 4, 12).streak)
    }

    private fun completion(goal: Goal, photo: String, at: Instant, coins: Int) =
        Completion(goal.occurrence(today), CheckInEvidence(at, null, photo), coins)

    private fun goal(date: LocalDate, title: String = "Read chapter", pledge: String = "", sharePhoto: Boolean = false) = Goal(
        title = title,
        category = GoalCategory.STUDY,
        place = Place("Library", 0.0, 0.0),
        startDate = date,
        time = LocalTime.NOON,
        zoneId = ZoneOffset.UTC,
        pledge = pledge,
        shareCheckInPhoto = sharePhoto,
    )
}
