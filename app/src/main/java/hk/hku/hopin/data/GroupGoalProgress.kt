package hk.hku.hopin.data

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class MemberGoalProgress(
    val userId: String,
    val name: String,
    val pet: FriendPet?,
    val completed: Int,
    val target: Int,
)

data class GroupGoalProgress(
    val completed: Int,
    val target: Int,
    val daysLeft: Int,
    val members: List<MemberGoalProgress>,
) {
    val fraction: Float get() = if (target <= 0) 0f else completed.toFloat() / target
}

fun groupGoalProgress(
    goal: GroupGoal,
    members: List<GroupMember>,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): GroupGoalProgress {
    val start = runCatching { LocalDate.parse(goal.start) }.getOrDefault(today)
    val end = runCatching { LocalDate.parse(goal.end) }.getOrDefault(start.plusDays(6))
    val target = goal.target.coerceAtLeast(1)
    val kind = groupGoalKind(goal.kind) ?: GroupGoalKind.WEEK_TASKS
    fun dates(member: GroupMember) = member.activities.mapNotNull { socialLocalDate(it.at, zone) }
        .filter { !it.isBefore(start) && !it.isAfter(end) }
    fun score(dates: List<LocalDate>) = when (kind) {
        GroupGoalKind.STREAK -> dates.distinct().size
        GroupGoalKind.WEEK_TASKS, GroupGoalKind.CHECK_IN -> dates.size
    }
    val rows = members.map { member ->
        MemberGoalProgress(member.userId, member.displayName.ifBlank { member.username }, member.pet, score(dates(member)), target)
    }
    val collective = when (kind) {
        GroupGoalKind.STREAK -> members.flatMap { dates(it) }.distinct().size
        GroupGoalKind.WEEK_TASKS, GroupGoalKind.CHECK_IN -> rows.sumOf { it.completed }
    }.coerceAtMost(target)
    val daysLeft = ChronoUnit.DAYS.between(today, end).toInt().coerceAtLeast(0)
    return GroupGoalProgress(collective, target, daysLeft, rows)
}
