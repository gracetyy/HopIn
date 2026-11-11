package hk.hku.hopin.data

import hk.hku.hopin.domain.OwnedPet
import hk.hku.hopin.domain.PetSpecies

data class FriendGoal(
    val title: String,
    val category: String,
    val time: String,
    val weekdays: String,
    val startDate: String = "",
    val recurrence: String = "",
    val repeatInterval: Int = 1,
    val paused: Boolean = false,
    val zoneId: String = "",
    val categoryIcon: String = "star",
    val categoryColor: Long = 0xFF806091,
    val status: String = "",
    val progressCompleted: Int = 0,
    val progressScheduled: Int = 0,
    val pledge: String = "",
    val sharePhoto: Boolean = false,
)

data class FriendPet(val name: String, val species: PetSpecies?, val level: Int, val stage: Int) {
    companion object {
        fun fromOwned(pet: OwnedPet) = FriendPet(pet.name, pet.species, pet.level, pet.evolution)
    }
}

data class FriendStats(val checkIns: Int = 0, val streak: Int = 0, val coins: Int = 0)

data class FriendActivity(val title: String, val at: String, val coins: Int = 0, val photoPath: String = "")

data class FriendCard(
    val userId: String,
    val username: String,
    val displayName: String,
    val pets: List<FriendPet>,
    val goals: List<FriendGoal>,
    val stats: FriendStats = FriendStats(),
    val activities: List<FriendActivity> = emptyList(),
    val mutual: Int = 0,
    val activeAt: String = "",
)

data class FriendRequest(
    val id: String,
    val username: String,
    val incoming: Boolean,
    val displayName: String = "",
    val mutual: Int = 0,
    val pet: FriendPet? = null,
)

data class FriendPreview(
    val userId: String,
    val username: String,
    val displayName: String,
    val pet: FriendPet? = null,
)

data class GroupGoal(
    val kind: String,
    val title: String,
    val target: Int,
    val start: String,
    val end: String,
)

data class FriendGroup(
    val id: String,
    val name: String,
    val joinCode: String,
    val description: String = "",
    val isPublic: Boolean = false,
    val ownerId: String = "",
    val memberCount: Int = 0,
    val goal: GroupGoal? = null,
    val previews: List<FriendPreview> = emptyList(),
)

data class GroupMember(
    val userId: String,
    val username: String,
    val displayName: String,
    val owner: Boolean,
    val pet: FriendPet?,
    val stats: FriendStats,
    val todayStatus: String,
    val todayTitle: String,
    val todayTime: String,
    val activities: List<FriendActivity>,
) {
    fun preview() = FriendPreview(userId, username, displayName, pet)
}

data class GroupMessage(
    val id: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val body: String,
    val createdAt: String,
)

data class GroupDetail(
    val group: FriendGroup,
    val members: List<GroupMember>,
    val messages: List<GroupMessage>,
)

data class PersonSuggestion(
    val userId: String,
    val username: String,
    val displayName: String,
    val pet: FriendPet?,
    val mutual: Int,
    val activeAt: String,
    val relationship: String,
    val streak: Int,
    val requestId: String,
)

data class DiscoverGroup(
    val id: String,
    val name: String,
    val memberCount: Int,
    val isPublic: Boolean,
    val joined: Boolean,
    val description: String,
)

data class FriendsData(
    val friends: List<FriendCard> = emptyList(),
    val incoming: List<FriendRequest> = emptyList(),
    val outgoing: List<FriendRequest> = emptyList(),
    val groups: List<FriendGroup> = emptyList(),
)

enum class GroupGoalKind { WEEK_TASKS, CHECK_IN, STREAK }

fun groupGoalKind(value: String): GroupGoalKind? = when (value) {
    "week_tasks" -> GroupGoalKind.WEEK_TASKS
    "check_in" -> GroupGoalKind.CHECK_IN
    "streak" -> GroupGoalKind.STREAK
    else -> null
}

fun GroupGoalKind.wire(): String = when (this) {
    GroupGoalKind.WEEK_TASKS -> "week_tasks"
    GroupGoalKind.CHECK_IN -> "check_in"
    GroupGoalKind.STREAK -> "streak"
}

fun GroupGoalKind.target(): Int = when (this) {
    GroupGoalKind.WEEK_TASKS -> 7
    GroupGoalKind.CHECK_IN -> 3
    GroupGoalKind.STREAK -> 7
}

internal fun sharedPhotoModel(path: String): String? =
    path.takeIf { it.matches(Regex("[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}\\.jpg")) }?.lowercase()
