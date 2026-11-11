package hk.hku.hopin.data

import hk.hku.hopin.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class FriendsSignInException : AuthException("")
class FriendsHttpException(val httpCode: Int) : AuthException("")

/** Social actions are mediated by security-definer RPCs; users cannot choose another account's ID. */
class FriendsRepository(private val auth: AuthRepository, private val client: OkHttpClient = OkHttpClient()) {
    private val base = BuildConfig.SUPABASE_URL.trimEnd('/')

    suspend fun load(): FriendsData = parseFriendsData(rpc("hopin_friends_data", JSONObject()))

    suspend fun groupDetail(groupId: String): GroupDetail =
        parseGroupDetail(rpc("hopin_group_detail", JSONObject().put("target_group", groupId)))

    suspend fun searchPeople(query: String): List<PersonSuggestion> =
        parsePeople(rpc("hopin_search_people", JSONObject().put("query", query.trim())).optJSONArray("people"))

    suspend fun popularGroups(query: String): List<DiscoverGroup> =
        parseDiscoverGroups(rpc("hopin_search_groups", JSONObject().put("query", query.trim())).optJSONArray("groups"))

    suspend fun sendRequest(username: String) { rpc("hopin_send_friend_request", JSONObject().put("target_username", username.trim())) }

    suspend fun respond(id: String, accept: Boolean) {
        rpc("hopin_respond_friend_request", JSONObject().put("request_id", id).put("accept_request", accept))
    }

    suspend fun cancelRequest(id: String) { rpc("hopin_cancel_friend_request", JSONObject().put("request_id", id)) }

    suspend fun removeFriend(userId: String) { rpc("hopin_remove_friend", JSONObject().put("friend_user_id", userId)) }

    suspend fun createGroup(name: String, description: String, isPublic: Boolean): String =
        rpc("hopin_create_friend_group", JSONObject()
            .put("group_name", name.trim())
            .put("group_description", description.trim())
            .put("make_public", isPublic)).optString("id")

    suspend fun joinGroup(code: String): String =
        rpc("hopin_join_friend_group", JSONObject().put("join_code", code.trim())).optString("id")

    suspend fun joinPublicGroup(groupId: String): String =
        rpc("hopin_join_public_group", JSONObject().put("target_group", groupId)).optString("id")

    suspend fun updateGroup(groupId: String, name: String, description: String, isPublic: Boolean) {
        rpc("hopin_update_friend_group", JSONObject()
            .put("target_group", groupId)
            .put("group_name", name.trim())
            .put("group_description", description.trim())
            .put("make_public", isPublic))
    }

    suspend fun leaveGroup(groupId: String) { rpc("hopin_leave_friend_group", JSONObject().put("target_group", groupId)) }

    suspend fun disbandGroup(groupId: String) { rpc("hopin_disband_friend_group", JSONObject().put("target_group", groupId)) }

    suspend fun removeMember(groupId: String, userId: String) {
        rpc("hopin_remove_group_member", JSONObject().put("target_group", groupId).put("member_id", userId))
    }

    suspend fun inviteToGroup(groupId: String, username: String) {
        rpc("hopin_invite_to_group", JSONObject().put("target_group", groupId).put("target_username", username.trim()))
    }

    suspend fun setGoal(groupId: String, kind: GroupGoalKind, title: String, target: Int, start: String, end: String) {
        rpc("hopin_set_group_goal", JSONObject()
            .put("target_group", groupId)
            .put("goal_kind", kind.wire())
            .put("goal_title", title)
            .put("goal_target", target)
            .put("goal_start", start)
            .put("goal_end", end))
    }

    suspend fun postMessage(groupId: String, body: String) {
        rpc("hopin_post_group_message", JSONObject().put("target_group", groupId).put("message_body", body.trim()))
    }

    suspend fun publish(displayName: String, pets: List<FriendPet>, goals: List<FriendGoal>, stats: FriendStats = FriendStats(), activities: List<FriendActivity> = emptyList()) {
        val goalJson = JSONArray().also { array -> goals.forEach { goal ->
            array.put(JSONObject().put("title", goal.title).put("category", goal.category)
                .put("time", goal.time).put("weekdays", goal.weekdays).put("start_date", goal.startDate)
                .put("recurrence", goal.recurrence).put("repeat_interval", goal.repeatInterval)
                .put("paused", goal.paused).put("zone_id", goal.zoneId).put("category_icon", goal.categoryIcon)
                .put("category_color", goal.categoryColor).put("status", goal.status)
                .put("progress_completed", goal.progressCompleted).put("progress_scheduled", goal.progressScheduled)
                .put("pledge", goal.pledge).put("share_photo", goal.sharePhoto))
        } }
        val activityJson = JSONArray().also { array -> activities.forEach { activity ->
            array.put(JSONObject().put("title", activity.title).put("at", activity.at)
                .put("coins", activity.coins).put("photo", activity.photoPath))
        } }
        rpc("hopin_publish_friend_data", JSONObject().put("public_data", JSONObject()
            .put("display_name", displayName)
            .put("pets", JSONArray(pets.map { it.name }))
            .put("pet_details", JSONArray(pets.map { pet ->
                JSONObject().put("name", pet.name).put("species", pet.species?.name ?: "")
                    .put("level", pet.level).put("stage", pet.stage)
            }))
            .put("goals", goalJson)
            .put("stats", JSONObject().put("check_ins", stats.checkIns).put("streak", stats.streak).put("coins", stats.coins))
            .put("activities", activityJson)))
    }

    private suspend fun rpc(name: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val userId = (auth.status.value as? AuthStatus.SignedIn)?.userId ?: throw FriendsSignInException()
        val token = auth.accessTokenFor(userId)
        val request = Request.Builder().url("$base/rest/v1/rpc/$name")
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY).header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val serverMessage = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                if (serverMessage.isBlank()) throw FriendsHttpException(response.code) else throw AuthException(serverMessage)
            }
            auth.requireAccount(userId)
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }
}
