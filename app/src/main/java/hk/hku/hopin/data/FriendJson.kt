package hk.hku.hopin.data

import hk.hku.hopin.domain.PetSpecies
import org.json.JSONArray
import org.json.JSONObject

internal fun parseFriendsData(value: JSONObject): FriendsData {
    val requests = value.optJSONArray("requests").objects()
    return FriendsData(
        friends = value.optJSONArray("friends").objects().map { it.friendCard() },
        incoming = requests.filter { it.optString("direction") == "incoming" && it.optString("status") == "pending" }.map { it.friendRequest(true) },
        outgoing = requests.filter { it.optString("direction") == "outgoing" && it.optString("status") == "pending" }.map { it.friendRequest(false) },
        groups = value.optJSONArray("groups").objects().map { it.friendGroup() },
    )
}

internal fun parseGroupDetail(value: JSONObject): GroupDetail {
    val members = value.optJSONArray("members").objects().map { it.groupMember() }
    return GroupDetail(
        group = value.friendGroup().copy(
            memberCount = members.size.takeIf { it > 0 } ?: value.optInt("member_count"),
            previews = members.map { it.preview() }.ifEmpty { value.optJSONArray("previews").objects().map { it.preview() } },
        ),
        members = members,
        messages = value.optJSONArray("messages").objects().map { it.groupMessage() },
    )
}

internal fun parsePeople(array: JSONArray?): List<PersonSuggestion> = array.objects().map { it.person() }

internal fun parseDiscoverGroups(array: JSONArray?): List<DiscoverGroup> = array.objects().map { row ->
    DiscoverGroup(
        row.optString("id"),
        row.optString("name"),
        row.optInt("member_count"),
        row.optBoolean("is_public", true),
        row.optBoolean("joined"),
        row.optString("description"),
    )
}

private fun JSONObject.friendCard(): FriendCard {
    val public = optJSONObject("public_data") ?: JSONObject()
    return FriendCard(
        userId = optString("user_id"),
        username = optString("username"),
        displayName = optString("display_name"),
        pets = (public.optJSONArray("pet_details") ?: public.optJSONArray("pets")).pets(),
        goals = public.optJSONArray("goals").objects().map { it.friendGoal() },
        stats = public.stats(),
        activities = public.optJSONArray("activities").activities(),
        mutual = optInt("mutual"),
        activeAt = optString("active_at"),
    )
}

private fun JSONObject.friendGoal() = FriendGoal(
    optString("title"), optString("category"), optString("time"), optString("weekdays"),
    optString("start_date"), optString("recurrence"), optInt("repeat_interval", 1),
    optBoolean("paused"), optString("zone_id"), optString("category_icon", "star"),
    optLong("category_color", 0xFF806091), optString("status"),
    optInt("progress_completed"), optInt("progress_scheduled"),
    optString("pledge"), optBoolean("share_photo"),
)

private fun JSONObject.friendRequest(incoming: Boolean) = FriendRequest(
    optString("id"),
    optString("username"),
    incoming,
    optString("display_name").ifBlank { optString("username") },
    optInt("mutual"),
    optJSONObject("pet")?.pet(),
)

private fun JSONObject.friendGroup(): FriendGroup {
    val previews = optJSONArray("previews").objects().map { it.preview() }
    return FriendGroup(
        id = optString("id"),
        name = optString("name"),
        joinCode = optString("join_code"),
        description = optString("description"),
        isPublic = optBoolean("is_public"),
        ownerId = optString("owner_id"),
        memberCount = optInt("member_count", previews.size),
        goal = groupGoal(),
        previews = previews,
    )
}

private fun JSONObject.groupGoal(): GroupGoal? {
    val source = optJSONObject("goal") ?: return null
    val kind = source.optString("kind")
    if (kind.isBlank()) return null
    return GroupGoal(kind, source.optString("title"), source.optInt("target", 1), source.optString("start"), source.optString("end"))
}

private fun JSONObject.groupMember(): GroupMember {
    val today = optJSONObject("today")
    return GroupMember(
        userId = optString("user_id"),
        username = optString("username"),
        displayName = optString("display_name"),
        owner = optBoolean("owner"),
        pet = optJSONObject("pet")?.pet(),
        stats = stats(),
        todayStatus = today?.optString("status").orEmpty(),
        todayTitle = today?.optString("title").orEmpty(),
        todayTime = today?.optString("time").orEmpty(),
        activities = optJSONArray("activities").activities(),
    )
}

private fun JSONObject.groupMessage() = GroupMessage(
    optString("id"), optString("user_id"), optString("username"),
    optString("display_name").ifBlank { optString("username") }, optString("body"), optString("created_at"),
)

private fun JSONObject.person() = PersonSuggestion(
    optString("user_id"),
    optString("username"),
    optString("display_name").ifBlank { optString("username") },
    optJSONObject("pet")?.pet(),
    optInt("mutual"),
    optString("active_at"),
    optString("relationship").ifBlank { "none" },
    optInt("streak"),
    optString("request_id"),
)

private fun JSONObject.preview() = FriendPreview(
    optString("user_id"),
    optString("username"),
    optString("display_name").ifBlank { optString("username") },
    optJSONObject("pet")?.pet(),
)

private fun JSONObject.stats(): FriendStats {
    val stats = optJSONObject("stats") ?: return FriendStats()
    return FriendStats(stats.optInt("check_ins"), stats.optInt("streak"), stats.optInt("coins"))
}

private fun JSONArray?.activities(): List<FriendActivity> = objects().map {
    FriendActivity(it.optString("title"), it.optString("at"), it.optInt("coins"), it.optString("photo"))
}.filter { it.title.isNotBlank() || it.photoPath.isNotBlank() }

private fun JSONObject.pet(): FriendPet? {
    val species = runCatching { PetSpecies.valueOf(optString("species")) }.getOrNull()
        ?: PetSpecies.entries.firstOrNull { it.title.equals(optString("name"), ignoreCase = true) }
    val name = optString("name").ifBlank { species?.title ?: return null }
    return FriendPet(name, species, optInt("level", 1).coerceAtLeast(1), optInt("stage", 1).coerceIn(1, 3))
}

private fun JSONArray?.pets(): List<FriendPet> = this?.let { array ->
    (0 until array.length()).mapNotNull { index ->
        when (val value = array.opt(index)) {
            is JSONObject -> value.pet()
            is String -> {
                val species = PetSpecies.entries.firstOrNull { it.title.equals(value, ignoreCase = true) }
                FriendPet(value, species, 1, 1)
            }
            else -> null
        }
    }
}.orEmpty()

private fun JSONArray?.objects(): List<JSONObject> =
    this?.let { array -> (0 until array.length()).map { array.getJSONObject(it) } }.orEmpty()
