package hk.hku.hopin.data

import hk.hku.hopin.BuildConfig
import hk.hku.hopin.domain.OwnedPet
import hk.hku.hopin.domain.PetSpecies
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
data class FriendCard(val userId: String, val username: String, val displayName: String, val pets: List<FriendPet>, val goals: List<FriendGoal>)
data class FriendRequest(val id: String, val username: String, val incoming: Boolean)
data class FriendGroup(val id: String, val name: String, val joinCode: String, val members: List<String>)
data class FriendsData(
    val friends: List<FriendCard> = emptyList(),
    val incoming: List<FriendRequest> = emptyList(),
    val outgoing: List<FriendRequest> = emptyList(),
    val groups: List<FriendGroup> = emptyList(),
)
class FriendsSignInException : AuthException("")
class FriendsHttpException(val httpCode: Int) : AuthException("")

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
                    it.optLong("category_color", 0xFF806091), it.optString("status"),
                    it.optInt("progress_completed"), it.optInt("progress_scheduled"),
                    it.optString("pledge"), it.optBoolean("share_photo"))
            }
            FriendCard(row.optString("user_id"), row.optString("username"), row.optString("display_name"),
                (public.optJSONArray("pet_details") ?: public.optJSONArray("pets")).pets(), goals)
        }
        val requests = value.optJSONArray("requests").objects()
        val groups = value.optJSONArray("groups").objects().map { row ->
            FriendGroup(row.optString("id"), row.optString("name"), row.optString("join_code"), row.optJSONArray("members").strings())
        }
        return FriendsData(friends,
            requests.filter { it.optString("direction") == "incoming" && it.optString("status") == "pending" }
                .map { FriendRequest(it.optString("id"), it.optString("username"), true) },
            requests.filter { it.optString("direction") == "outgoing" && it.optString("status") == "pending" }
                .map { FriendRequest(it.optString("id"), it.optString("username"), false) },
            groups)
    }

    suspend fun sendRequest(username: String) { rpc("hopin_send_friend_request", JSONObject().put("target_username", username.trim())) }
    suspend fun respond(id: String, accept: Boolean) {
        rpc("hopin_respond_friend_request", JSONObject().put("request_id", id).put("accept_request", accept))
    }
    suspend fun cancelRequest(id: String) { rpc("hopin_cancel_friend_request", JSONObject().put("request_id", id)) }
    suspend fun removeFriend(userId: String) { rpc("hopin_remove_friend", JSONObject().put("friend_user_id", userId)) }
    suspend fun createGroup(name: String): String =
        rpc("hopin_create_friend_group", JSONObject().put("group_name", name.trim())).optString("join_code")
    suspend fun joinGroup(code: String) { rpc("hopin_join_friend_group", JSONObject().put("join_code", code.trim())) }

    suspend fun publish(displayName: String, pets: List<FriendPet>, goals: List<FriendGoal>) {
        val goalJson = JSONArray().also { array -> goals.forEach { goal ->
            array.put(JSONObject().put("title", goal.title).put("category", goal.category)
                .put("time", goal.time).put("weekdays", goal.weekdays).put("start_date", goal.startDate)
                .put("recurrence", goal.recurrence).put("repeat_interval", goal.repeatInterval)
                .put("paused", goal.paused).put("zone_id", goal.zoneId).put("category_icon", goal.categoryIcon)
                .put("category_color", goal.categoryColor).put("status", goal.status)
                .put("progress_completed", goal.progressCompleted).put("progress_scheduled", goal.progressScheduled)
                .put("pledge", goal.pledge).put("share_photo", goal.sharePhoto))
        } }
        rpc("hopin_publish_friend_data", JSONObject().put("public_data", JSONObject()
            .put("display_name", displayName).put("pets", JSONArray(pets.map { it.name }))
            .put("pet_details", JSONArray(pets.map { pet ->
                JSONObject().put("name", pet.name).put("species", pet.species?.name ?: "")
                    .put("level", pet.level).put("stage", pet.stage)
            })).put("goals", goalJson)))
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

    private fun JSONArray?.objects(): List<JSONObject> = this?.let { array -> (0 until array.length()).map { array.getJSONObject(it) } }.orEmpty()
    private fun JSONArray?.strings(): List<String> = this?.let { array -> (0 until array.length()).map { array.getString(it) } }.orEmpty()
    private fun JSONArray?.pets(): List<FriendPet> = this?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            when (val value = array.opt(index)) {
                is JSONObject -> {
                    val species = runCatching { PetSpecies.valueOf(value.optString("species")) }.getOrNull()
                    FriendPet(value.optString("name").ifBlank { species?.title ?: "Pet" }, species,
                        value.optInt("level", 1).coerceAtLeast(1), value.optInt("stage", 1).coerceIn(1, 3))
                }
                is String -> {
                    val species = PetSpecies.entries.firstOrNull { it.title.equals(value, ignoreCase = true) }
                    FriendPet(value, species, 1, 1)
                }
                else -> null
            }
        }
    }.orEmpty()
}
