package hk.hku.hopin.data

import android.util.AtomicFile
import hk.hku.hopin.domain.*
import java.io.File
import java.time.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class JsonSnapshotStore(file: File) : SnapshotStore {
    private val atomicFile = AtomicFile(file)
    override suspend fun read(): GoalSnapshot? = withContext(Dispatchers.IO) {
        if (!atomicFile.baseFile.exists()) return@withContext null
        SnapshotJson.decode(JSONObject(atomicFile.openRead().bufferedReader().use { it.readText() }))
    }
    override suspend fun write(snapshot: GoalSnapshot) = withContext(Dispatchers.IO) {
        val output = atomicFile.startWrite()
        try {
            output.write(SnapshotJson.encode(snapshot).toString().toByteArray(Charsets.UTF_8))
            atomicFile.finishWrite(output)
        } catch (error: Throwable) {
            atomicFile.failWrite(output)
            throw error
        }
    }
}

object SnapshotJson {
    fun decode(root: JSONObject): GoalSnapshot {
        require(root.getInt("version") == 1) { "Unsupported local data version" }
        return GoalSnapshot(
            goals = root.getJSONArray("goals").objects().map(::readGoal),
            categories = root.optJSONArray("categories")?.objects()?.map(::readCategory) ?: GoalCategory.entries,
            savedPlaces = root.optJSONArray("savedPlaces")?.objects()?.map { SavedPlace(it.getString("id"), readPlace(it.getJSONObject("place"))) } ?: emptyList(),
            displayName = root.optString("displayName", "HopBunny"),
            occurrences = root.getJSONArray("occurrences").objects().map(::readOccurrence),
            completions = root.getJSONArray("completions").objects().map { json ->
                Completion(readOccurrence(json.getJSONObject("occurrence")), readEvidence(json.getJSONObject("evidence")), json.getInt("coins"))
            },
            materializedThrough = root.getJSONObject("through").let { cursors ->
                cursors.keys().asSequence().associateWith { LocalDate.parse(cursors.getString(it)) }
            },
            petState = readPetState(root.optJSONObject("petState") ?: JSONObject()),
        )

    }
    fun encode(snapshot: GoalSnapshot): JSONObject {
        return JSONObject().put("version", 1)
            .put("through", JSONObject(snapshot.materializedThrough.mapValues { it.value.toString() }))
            .put("categories", JSONArray(snapshot.categories.map(::writeCategory)))
            .put("savedPlaces", JSONArray(snapshot.savedPlaces.map { JSONObject().put("id", it.id).put("place", writePlace(it.place)) }))
            .put("displayName", snapshot.displayName)
            .put("goals", JSONArray(snapshot.goals.map(::writeGoal)))
            .put("occurrences", JSONArray(snapshot.occurrences.map(::writeOccurrence)))
            .put("completions", JSONArray(snapshot.completions.map {
                JSONObject().put("occurrence", writeOccurrence(it.occurrence))
                    .put("evidence", writeEvidence(it.evidence)).put("coins", it.coins)
            }))
            .put("petState", writePetState(snapshot.petState))

    }
    fun readPetState(json: JSONObject): PetState {
        val pets = json.optJSONArray("pets")?.let { array -> (0 until array.length()).map { index ->
            val pet = array.getJSONObject(index)
            val species = PetSpecies.valueOf(pet.getString("species"))
            OwnedPet(pet.getString("id"), species,
                pet.optInt("hunger", 100), pet.optInt("experience", 0), pet.optInt("level", 1),
                LocalDate.parse(pet.getString("lastDecayDate")), pet.optBoolean("alive", true),
                pet.optString("name").ifBlank { species.title })
        } } ?: emptyList()
        return PetState(pets = pets,
            meals = json.optInt("meals"), feasts = json.optInt("feasts"), spentCoins = json.optInt("spentCoins"),
            starterClaimed = json.optBoolean("starterClaimed", pets.isNotEmpty()), potions = json.optInt("potions"))
    }
    fun writePetState(state: PetState): JSONObject = JSONObject()
        .put("pets", JSONArray(state.pets.map { pet -> JSONObject().put("id", pet.id)
            .put("species", pet.species.name).put("hunger", pet.hunger).put("experience", pet.experience)
            .put("level", pet.level).put("lastDecayDate", pet.lastDecayDate.toString()).put("alive", pet.alive)
            .put("name", pet.name) }))
        .put("meals", state.meals).put("feasts", state.feasts).put("potions", state.potions).put("spentCoins", state.spentCoins)
        .put("starterClaimed", state.starterClaimed)
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    fun writeCategory(value: GoalCategory) = JSONObject().put("id", value.id).put("name", value.name).put("icon", value.iconKey).put("colorHex", value.colorHex)
    private fun readCategory(json: JSONObject) = GoalCategory(json.getString("id"), json.getString("name"), json.optString("icon", "star"), json.optLong("colorHex", 0xFF806091))
    fun writePlace(value: Place) = JSONObject().put("name", value.name).put("lat", value.latitude).put("lon", value.longitude).put("radius", value.radiusMeters)
    private fun readPlace(json: JSONObject) = Place(json.getString("name"), json.getDouble("lat"), json.getDouble("lon"), json.getInt("radius"))

    fun writeGoal(goal: Goal): JSONObject = JSONObject().apply {
        put("id", goal.id); put("title", goal.title); put("category", writeCategory(goal.category))
        put("place", JSONObject().put("name", goal.place.name).put("lat", goal.place.latitude)
            .put("lon", goal.place.longitude).put("radius", goal.place.radiusMeters))
        put("date", goal.startDate.toString()); put("time", goal.time.toString()); put("zone", goal.zoneId.id)
        put("weekdays", JSONArray(goal.weekdays.map { it.value }))
        put("before", goal.minutesBefore); put("after", goal.minutesAfter)
        put("recurrence", goal.recurrence.name); put("interval", goal.repeatInterval)
        put("endDate", goal.endDate?.toString()); put("reminderEnabled", goal.reminderEnabled); put("reminderBefore", goal.reminderMinutesBefore)
        put("photo", goal.requirePhoto); put("ai", goal.requireAi); put("paused", goal.paused)
        put("pledge", goal.pledge); put("sharePhoto", goal.shareCheckInPhoto)
    }

    internal fun readGoal(json: JSONObject): Goal {
        val place = json.getJSONObject("place")
        val days = json.getJSONArray("weekdays")
        return Goal(
            id = json.getString("id"), title = json.getString("title"),
            category = json.optJSONObject("category")?.let(::readCategory) ?: GoalCategory.valueOf(json.getString("category")),
            place = Place(place.getString("name"), place.getDouble("lat"), place.getDouble("lon"), place.getInt("radius")),
            startDate = LocalDate.parse(json.getString("date")), time = LocalTime.parse(json.getString("time")),
            zoneId = ZoneId.of(json.getString("zone")),
            weekdays = (0 until days.length()).map { DayOfWeek.of(days.getInt(it)) }.toSet(),
            minutesBefore = json.getInt("before"), minutesAfter = json.getInt("after"),
            recurrence = json.optString("recurrence").takeIf { it.isNotBlank() }?.let(Recurrence::valueOf) ?: if (days.length() == 0) Recurrence.ONCE else Recurrence.WEEKLY,
            repeatInterval = json.optInt("interval", 1),
            endDate = json.optString("endDate").takeIf { it.isNotBlank() && it != "null" }?.let(LocalDate::parse),
            reminderEnabled = json.optBoolean("reminderEnabled", true), reminderMinutesBefore = json.optInt("reminderBefore", json.getInt("before")),
            requirePhoto = json.getBoolean("photo"), requireAi = json.getBoolean("ai"), paused = json.getBoolean("paused"),
            pledge = json.optString("pledge"), shareCheckInPhoto = json.optBoolean("sharePhoto", false),
        )
    }

    private fun writeOccurrence(value: Occurrence) = JSONObject().put("id", value.id)
        .put("goal", writeGoal(value.goal)).put("date", value.date.toString())
        .put("scheduled", value.scheduledAt.toString()).put("opens", value.opensAt.toString()).put("closes", value.closesAt.toString())

    fun readOccurrence(json: JSONObject) = Occurrence(
        json.getString("id"), readGoal(json.getJSONObject("goal")), LocalDate.parse(json.getString("date")),
        Instant.parse(json.getString("scheduled")), Instant.parse(json.getString("opens")), Instant.parse(json.getString("closes")),
    )

    fun writeEvidence(value: CheckInEvidence) = JSONObject().apply {
        put("captured", value.capturedAt.toString()); put("photo", value.photoPath ?: JSONObject.NULL)
        put("verdict", value.photoVerdict.name)
        put("location", value.location?.let {
            JSONObject().put("lat", it.latitude).put("lon", it.longitude).put("accuracy", it.accuracyMeters)
                .put("measured", it.measuredAt.toString())
        } ?: JSONObject.NULL)
    }

    fun readEvidence(json: JSONObject): CheckInEvidence {
        val location = json.optJSONObject("location")
        return CheckInEvidence(
            Instant.parse(json.getString("captured")), location?.let {
                LocationEvidence(it.getDouble("lat"), it.getDouble("lon"), it.getDouble("accuracy").toFloat(), Instant.parse(it.getString("measured")))
            }, if (json.isNull("photo")) null else json.getString("photo"), PhotoVerdict.valueOf(json.getString("verdict")),
        )
    }
}
