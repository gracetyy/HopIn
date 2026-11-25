package hk.hku.hopin.data

import hk.hku.hopin.BuildConfig
import hk.hku.hopin.domain.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Each mutation changes one record in a server transaction and returns the account view. */
class CloudGoalRepository(
    private val auth: AuthRepository,
    private val userId: String,
    private val legacyStore: SnapshotStore,
    private val importPreferences: android.content.SharedPreferences,
) : GoalRepository {
    private val client = OkHttpClient()
    /** Photo upload plus the model call can outlast the default 10 second read limit. */
    private val checkInClient = client.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .callTimeout(75, TimeUnit.SECONDS)
        .build()
    private val mutex = Mutex()
    private val state = MutableStateFlow(GoalSnapshot())
    override val snapshot = state.asStateFlow()
    private val loadedState = MutableStateFlow(false)
    val loaded = loadedState.asStateFlow()
    private var through = LocalDate.now()
    private val sessionId = (auth.status.value as AuthStatus.SignedIn).sessionId
    private val legacyState = MutableStateFlow<GoalSnapshot?>(null)
    val legacy = legacyState.asStateFlow()
    private var checkedLegacy = false
    private val uploadedPhotos = mutableMapOf<String, String>()
    private fun requireSession() {
        check((auth.status.value as? AuthStatus.SignedIn)?.sessionId == sessionId) { "Account session changed" }
    }

    private suspend fun request(path: String, body: JSONObject, http: OkHttpClient = client): JSONObject = withContext(Dispatchers.IO) {
        requireSession()
        val token = auth.accessTokenFor(userId)
        val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use {
            val raw = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                val reason = runCatching { JSONObject(raw).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                throw java.io.IOException(if (path.endsWith("/hopin_pet_action") && reason == "Unknown pet action")
                    "Pet database needs the latest supabase/enable_pets.sql update."
                else if (path.endsWith("/hopin_pet_action") && reason != null)
                    "Pet service: $reason" else "Cloud request failed (${it.code})")
            }
            JSONObject(raw)
        }
    }

    private suspend fun sync(operation: String = "refresh", item: JSONObject = JSONObject()) {
        val result = request("/rest/v1/rpc/hopin_sync", JSONObject().put("operation", operation)
            .put("item", item).put("through_date", through.toString()))
        requireSession()
        val pets = try { petRequest("refresh", "") } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) { state.value.petState.copy(serviceReady = false) }
        state.value = SnapshotJson.decode(result).copy(petState = pets)
        loadedState.value = true
        try { publishFriends() } catch (error: kotlinx.coroutines.CancellationException) { throw error } catch (_: Exception) {}
    }

    private suspend fun publishFriends() {
        val today = LocalDate.now(ZoneId.systemDefault())
        val snapshot = state.value
        val streak = DailyStreak.record(snapshot.goals, snapshot.completions.map { it.occurrence.id }.toSet(), today).count
        FriendsRepository(auth).publish(
            snapshot.displayName,
            snapshot.petState.pets.filter { it.alive }.map { FriendPet.fromOwned(it) },
            friendGoals(snapshot.goals, snapshot.occurrences, snapshot.completions, today, Instant.now()),
            friendStats(snapshot.completions, streak, snapshot.coinBalance),
            friendActivities(snapshot.completions),
        )
    }

    private suspend fun saveStreak() {
        val record = DailyStreak.record(
            state.value.goals,
            state.value.completions.map { it.occurrence.id }.toSet(),
            LocalDate.now(ZoneId.systemDefault()),
        )
        request("/rest/v1/rpc/hopin_save_daily_streak", JSONObject()
            .put("streak_count", record.count)
            .put("coupons", record.coupons)
            .put("last_closed_date", record.lastClosedDate?.toString() ?: JSONObject.NULL)
            .put("coupon_week", record.couponWeek?.toString() ?: JSONObject.NULL))
    }

    override suspend fun refresh(now: Instant, through: LocalDate) = mutex.withLock {
        this.through = maxOf(this.through, through)
        sync()
        if (!checkedLegacy) {
            if (!importPreferences.getBoolean(userId, false)) legacyState.value = legacyStore.read()
            checkedLegacy = true
        }
    }

    /** The user selects which device goals to import; historical entries earn zero server coins. */
    suspend fun importLegacy(goalIds: Set<String>) = mutex.withLock {
        val old = legacyState.value ?: return@withLock
        val completions = old.completions.filter { it.occurrence.goal.id in goalIds }.map { completion ->
            val path = completion.evidence.photoPath
            val remote = if (path == null || path.startsWith("cloud:")) path else "cloud:" + uploadPhoto(path)
            completion.copy(evidence = completion.evidence.copy(photoPath = remote), coins = 0)
        }
        val selected = old.copy(goals = old.goals.filter { it.id in goalIds }, completions = completions)
        val result = request("/rest/v1/rpc/hopin_import_legacy", JSONObject().put("snapshot", SnapshotJson.encode(selected)))
        requireSession()
        state.value = SnapshotJson.decode(result).copy(petState = state.value.petState)
        importPreferences.edit().putBoolean(userId, true).apply()
        legacyState.value = null
    }

    fun keepLegacyOnDevice() {
        legacyState.value = null
    }
    override suspend fun save(goal: Goal, now: Instant) = mutex.withLock { sync("save_goal", SnapshotJson.writeGoal(goal)) }
    override suspend fun setPaused(id: String, paused: Boolean, now: Instant) = mutex.withLock {
        sync("pause", JSONObject().put("id", id).put("paused", paused))
    }
    override suspend fun saveCategory(category: GoalCategory, now: Instant) = mutex.withLock { sync("save_category", SnapshotJson.writeCategory(category)) }
    override suspend fun deleteCategory(id: String, replacementId: String?, now: Instant) = mutex.withLock {
        sync("delete_category", JSONObject().put("id", id).put("replacement", replacementId ?: JSONObject.NULL))
    }
    override suspend fun saveSavedPlace(savedPlace: SavedPlace) = mutex.withLock {
        sync("save_place", JSONObject().put("id", savedPlace.id).put("place", SnapshotJson.writePlace(savedPlace.place)))
    }
    override suspend fun deleteSavedPlace(id: String) = mutex.withLock { sync("delete_place", JSONObject().put("id", id)) }
    override suspend fun setDisplayName(name: String) = mutex.withLock { sync("display_name", JSONObject().put("name", name)) }

    private suspend fun petRequest(action: String, item: String): PetState {
        val result = request("/rest/v1/rpc/hopin_pet_action", JSONObject().put("action", action).put("item", item))
        if (!result.has("starterClaimed") || !result.has("potions"))
            throw java.io.IOException("Pet database is outdated. Apply supabase/enable_pets.sql.")
        return SnapshotJson.readPetState(result)
    }

    override suspend fun petAction(action: String, item: String) = mutex.withLock {
        val pets = petRequest(action, item)
        requireSession()
        state.value = state.value.copy(petState = pets)
        try { publishFriends() } catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (_: Exception) { /* Personal purchase succeeded even if friend sharing failed. */ }
    }

    override suspend fun complete(occurrenceId: String, evidence: CheckInEvidence): CompletionResult = mutex.withLock {
        val occurrence = state.value.occurrences.firstOrNull { it.id == occurrenceId }
            ?: return@withLock CompletionResult.MissingOccurrence
        val existing = state.value.completions.firstOrNull { it.occurrence.id == occurrenceId }
        if (existing != null) return@withLock CompletionResult.Accepted(existing, true)
        val basic = CheckInPolicy.evaluate(occurrence, evidence)
        if (basic.issues.any { it !in setOf(CheckInIssue.AI_PENDING, CheckInIssue.AI_UNAVAILABLE, CheckInIssue.AI_REJECTED) }) {
            return@withLock CompletionResult.Rejected(basic)
        }
        val remotePhoto = evidence.photoPath?.let { path ->
            if (path.startsWith("cloud:")) path.removePrefix("cloud:") else uploadPhoto(path)
        }
        val json = SnapshotJson.writeEvidence(evidence).put("photo", remotePhoto ?: JSONObject.NULL)
        val result = request(if (occurrence.goal.requireAi) "/functions/v1/complete-checkin" else "/rest/v1/rpc/hopin_complete",
            JSONObject().put("occurrence_id", occurrenceId).put("evidence", json),
            if (occurrence.goal.requireAi) checkInClient else client)
        if (result.optBoolean("missing")) return@withLock CompletionResult.MissingOccurrence
        result.optJSONArray("issues")?.let { issues ->
            return@withLock CompletionResult.Rejected(Eligibility((0 until issues.length()).map { CheckInIssue.valueOf(issues.getString(it)) },
                if (result.isNull("distance")) null else result.optDouble("distance")))
        }
        val completion = result.getJSONObject("completion").let {
            Completion(SnapshotJson.readOccurrence(it.getJSONObject("occurrence")), SnapshotJson.readEvidence(it.getJSONObject("evidence")), it.getInt("coins"))
        }
        // Publish an accepted reward even if the following refresh is temporarily unavailable.
        requireSession()
        state.value = state.value.copy(completions = state.value.completions.filterNot { it.occurrence.id == occurrenceId } + completion)
        try {
            saveStreak()
            publishFriends()
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {}
        CompletionResult.Accepted(completion, result.getBoolean("alreadyCompleted"))
    }

    private suspend fun uploadPhoto(path: String): String = withContext(Dispatchers.IO) {
        uploadedPhotos[path]?.let { return@withContext it }
        val file = File(path)
        require(file.isFile && file.length() > 0) { "Photo required" }
        val started = android.os.SystemClock.elapsedRealtime()
        val bytes = CheckInPhoto.jpeg(path)
        val encoded = android.os.SystemClock.elapsedRealtime()
        val objectPath = "$userId/${UUID.randomUUID()}.jpg"
        val token = auth.accessTokenFor(userId)
        val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/storage/v1/object/checkin-photos/$objectPath")
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY).header("Authorization", "Bearer $token")
            .post(bytes.toRequestBody("image/jpeg".toMediaType())).build()
        checkInClient.newCall(request).execute().use { if (!it.isSuccessful) throw java.io.IOException("Photo upload failed (${it.code})") }
        uploadedPhotos[path] = objectPath
        auth.cachePhoto(objectPath, bytes)
        android.util.Log.d("HopInCheckIn", "encodeMs=${encoded - started} uploadMs=${android.os.SystemClock.elapsedRealtime() - encoded} originalBytes=${file.length()} sentBytes=${bytes.size}")
        objectPath
    }
}
