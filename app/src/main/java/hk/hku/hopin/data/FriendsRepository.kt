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
)
data class FriendCard(val userId: String, val username: String, val displayName: String, val pets: List<String>, val goals: List<FriendGoal>)
data class FriendRequest(val id: String, val username: String, val incoming: Boolean)
data class FriendsData(val friends: List<FriendCard> = emptyList(), val incoming: List<FriendRequest> = emptyList(), val outgoing: List<FriendRequest> = emptyList())

/** Social actions are mediated by security-definer RPCs; users cannot choose another account's ID. */
class FriendsRepository(private val auth: AuthRepository, private val client: OkHttpClient = OkHttpClient()) {
    private val base = BuildConfig.SUPABASE_URL.trimEnd('/')

    suspend fun load(): FriendsData {
        val value = rpc("hopin_friends_data", JSONObject())
        val friends = value.optJSONArray("friends").objects().map { row ->
            val public = row.optJSONObject("public_data") ?: JSONObject()
            val goals = public.optJSONArray("goals").objects().map {
                FriendGoal(it.optString("title"), it.optString("category"), it.optString("time"), it.optString("weekdays"),
                    it.optString("start_date"), it.optString("recurrence"), it.optInt("repeat_interval", 1),
                    it.optBoolean("paused"), it.optString("zone_id"), it.optString("category_icon", "star"),
                    it.optLong("category_color", 0xFF806091))
            }
            FriendCard(row.optString("user_id"), row.optString("username"), row.optString("display_name"),
                public.optJSONArray("pets").strings(), goals)
        }
        val requests = value.optJSONArray("requests").objects()
        return FriendsData(friends,
            requests.filter { it.optString("direction") == "incoming" && it.optString("status") == "pending" }
                .map { FriendRequest(it.optString("id"), it.optString("username"), true) },
            requests.filter { it.optString("direction") == "outgoing" && it.optString("status") == "pending" }
                .map { FriendRequest(it.optString("id"), it.optString("username"), false) })
    }

    suspend fun sendRequest(username: String) { rpc("hopin_send_friend_request", JSONObject().put("target_username", username.trim())) }
    suspend fun respond(id: String, accept: Boolean) {
        rpc("hopin_respond_friend_request", JSONObject().put("request_id", id).put("accept_request", accept))
    }

    suspend fun publish(displayName: String, pets: List<String>, goals: List<FriendGoal>) {
        val goalJson = JSONArray().also { array -> goals.forEach { goal ->
            array.put(JSONObject().put("title", goal.title).put("category", goal.category)
                .put("time", goal.time).put("weekdays", goal.weekdays).put("start_date", goal.startDate)
                .put("recurrence", goal.recurrence).put("repeat_interval", goal.repeatInterval)
                .put("paused", goal.paused).put("zone_id", goal.zoneId).put("category_icon", goal.categoryIcon)
                .put("category_color", goal.categoryColor))
        } }
        rpc("hopin_publish_friend_data", JSONObject().put("public_data", JSONObject()
            .put("display_name", displayName).put("pets", JSONArray(pets)).put("goals", goalJson)))
    }

    private suspend fun rpc(name: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val userId = (auth.status.value as? AuthStatus.SignedIn)?.userId ?: throw AuthException("Sign in to use Friends.")
        val token = auth.accessTokenFor(userId)
        val request = Request.Builder().url("$base/rest/v1/rpc/$name")
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY).header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw AuthException(runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty().ifBlank { "Friends request failed (${response.code})." })
            auth.requireAccount(userId)
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }

    private fun JSONArray?.objects(): List<JSONObject> = this?.let { array -> (0 until array.length()).map { array.getJSONObject(it) } }.orEmpty()
    private fun JSONArray?.strings(): List<String> = this?.let { array -> (0 until array.length()).map { array.getString(it) } }.orEmpty()
}
