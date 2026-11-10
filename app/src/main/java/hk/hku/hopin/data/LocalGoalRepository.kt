package hk.hku.hopin.data

import hk.hku.hopin.domain.*
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SnapshotStore {
    suspend fun read(): GoalSnapshot?
    suspend fun write(snapshot: GoalSnapshot)
}

/** Local fixture implementation of the same atomic completion contract used by the backend. */
class LocalGoalRepository(
    private val store: SnapshotStore,
    private val seed: () -> GoalSnapshot,
) : GoalRepository {
    private val mutex = Mutex()
    private val state = MutableStateFlow(GoalSnapshot())
    override val snapshot = state.asStateFlow()
    private var loaded = false
    private var petProgress: PetProgress? = null

    override suspend fun loadPetProgress(): PetProgress? = mutex.withLock { petProgress }

    override suspend fun savePetProgress(progress: PetProgress) = mutex.withLock {
        petProgress = progress
    }

    private suspend fun load() {
        if (!loaded) {
            val initial = store.read() ?: seed().also { store.write(it) }
            state.value = initial
            loaded = true
        }
    }

    private suspend fun publish(next: GoalSnapshot) {
        store.write(next)
        state.value = next
    }

    private fun materialize(snapshot: GoalSnapshot, through: LocalDate): GoalSnapshot {
        val occurrences = snapshot.occurrences.associateBy { it.id }.toMutableMap()
        val cursors = snapshot.materializedThrough.toMutableMap()
        snapshot.goals.forEach { goal ->
            var date = maxOf(goal.startDate, cursors[goal.id]?.plusDays(1) ?: goal.startDate)
            while (!date.isAfter(through)) {
                if (goal.occursOn(date)) {
                    val occurrence = goal.occurrence(date)
                    occurrences.putIfAbsent(occurrence.id, occurrence)
                }
                date = date.plusDays(1)
            }
            cursors[goal.id] = maxOf(through, cursors[goal.id] ?: through)
        }
        return snapshot.copy(occurrences = occurrences.values.sortedBy { it.scheduledAt }, materializedThrough = cursors)
    }

    override suspend fun saveCategory(category: GoalCategory, now: Instant) = mutex.withLock {
        load()
        val current = state.value
        val categories = if (current.categories.any { it.id == category.id })
            current.categories.map { if (it.id == category.id) category else it }
        else current.categories + category
        publish(current.copy(categories = categories,
            goals = current.goals.map { if (it.category.id == category.id) it.copy(category = category) else it },
            occurrences = current.occurrences.map { if (it.goal.category.id == category.id && now.isBefore(it.closesAt) && !current.isCompleted(it.id))
                it.copy(goal = it.goal.copy(category = category)) else it }))
    }

    override suspend fun deleteCategory(id: String, replacementId: String?, now: Instant) = mutex.withLock {
        load()
        val current = state.value
        if (current.categories.none { it.id == id }) return@withLock
        require(current.categories.size > 1) { "Keep at least one category" }
        val remaining = current.categories.filterNot { it.id == id }
        val inUse = current.goals.any { it.category.id == id }
        val replacement = remaining.firstOrNull { it.id == replacementId }
        require(!inUse || replacement != null) { "Choose a replacement category" }
        val updatedGoals = current.goals.map { if (it.category.id == id) it.copy(category = replacement!!) else it }
        val occurrences = current.occurrences.map { occurrence ->
            if (occurrence.goal.category.id == id && now.isBefore(occurrence.closesAt) && !current.isCompleted(occurrence.id))
                occurrence.copy(goal = occurrence.goal.copy(category = replacement ?: occurrence.goal.category))
            else occurrence
        }
        publish(current.copy(categories = remaining, goals = updatedGoals, occurrences = occurrences))
    }

    override suspend fun saveSavedPlace(savedPlace: SavedPlace) = mutex.withLock {
        load()
        val current = state.value
        publish(current.copy(savedPlaces = if (current.savedPlaces.any { it.id == savedPlace.id })
            current.savedPlaces.map { if (it.id == savedPlace.id) savedPlace else it }
        else current.savedPlaces + savedPlace))
    }

    override suspend fun deleteSavedPlace(id: String) = mutex.withLock {
        load(); publish(state.value.copy(savedPlaces = state.value.savedPlaces.filterNot { it.id == id }))
    }

    override suspend fun setDisplayName(name: String) = mutex.withLock {
        require(name.isNotBlank())
        load(); publish(state.value.copy(displayName = name.trim()))
    }

    override suspend fun refresh(now: Instant, through: LocalDate) = mutex.withLock {
        load()
        val next = materialize(state.value, through).let { snapshot -> snapshot.copy(
            petState = snapshot.petState.copy(pets = snapshot.petState.pets.map {
                PetRules.age(it, now.atZone(java.time.ZoneOffset.UTC).toLocalDate()) })) }
        if (next != state.value) publish(next)
    }

    override suspend fun petAction(action: String, item: String) = mutex.withLock {
        load()
        val today = LocalDate.now(java.time.ZoneOffset.UTC)
        val current = state.value
        val pets = current.petState.copy(pets = current.petState.pets.map { PetRules.age(it, today) })
        val next = when (action) {
            "claim_starter" -> {
                val species = PetSpecies.valueOf(item)
                require(!pets.starterClaimed && pets.pets.isEmpty()) { "Starter pet already chosen" }
                pets.copy(pets = listOf(OwnedPet(java.util.UUID.randomUUID().toString(), species, lastDecayDate = today)),
                    starterClaimed = true)
            }
            "buy_pet" -> {
                val species = PetSpecies.valueOf(item)
                require(current.coinBalance >= species.price) { "Not enough coins" }
                pets.copy(pets = pets.pets + OwnedPet(java.util.UUID.randomUUID().toString(), species, lastDecayDate = today),
                    spentCoins = pets.spentCoins + species.price, starterClaimed = true)
            }
            "buy_food" -> {
                val food = PetFood.valueOf(item)
                require(current.coinBalance >= food.price) { "Not enough coins" }
                pets.copy(meals = pets.meals + if (food == PetFood.MEAL) 1 else 0,
                    feasts = pets.feasts + if (food == PetFood.FEAST) 1 else 0,
                    potions = pets.potions + if (food == PetFood.POTION) 1 else 0,
                    spentCoins = pets.spentCoins + food.price)
            }
            "buy_batch" -> {
                val request = org.json.JSONObject(item)
                val speciesCounts = PetSpecies.entries.associateWith { request.getInt(it.name) }
                val foodCounts = PetFood.entries.associateWith { request.getInt(it.name) }
                require(request.length() == speciesCounts.size + foodCounts.size &&
                    (speciesCounts.values + foodCounts.values).all { it in 0..99 } &&
                    (speciesCounts.values + foodCounts.values).sum() > 0) { "Invalid quantity" }
                val price = speciesCounts.entries.sumOf { it.key.price * it.value } +
                    foodCounts.entries.sumOf { it.key.price * it.value }
                require(current.coinBalance >= price) { "Not enough coins" }
                pets.copy(
                    pets = pets.pets + speciesCounts.flatMap { (species, count) ->
                        List(count) { OwnedPet(java.util.UUID.randomUUID().toString(), species, lastDecayDate = today) }
                    },
                    meals = pets.meals + foodCounts.getValue(PetFood.MEAL),
                    feasts = pets.feasts + foodCounts.getValue(PetFood.FEAST),
                    potions = pets.potions + foodCounts.getValue(PetFood.POTION),
                    spentCoins = pets.spentCoins + price,
                    starterClaimed = pets.starterClaimed || speciesCounts.values.any { it > 0 },
                )
            }
            "feed_meal", "feed_feast", "use_potion" -> {
                val food = when (action) {
                    "feed_meal" -> PetFood.MEAL
                    "feed_feast" -> PetFood.FEAST
                    else -> PetFood.POTION
                }
                require(when (food) {
                    PetFood.MEAL -> pets.meals > 0
                    PetFood.FEAST -> pets.feasts > 0
                    PetFood.POTION -> pets.potions > 0
                }) { "Buy this item first" }
                require(pets.pets.any { it.id == item && it.alive }) { "Pet is unavailable" }
                pets.copy(pets = pets.pets.map { if (it.id == item) PetRules.feed(it, food, today) else it },
                    meals = pets.meals - if (food == PetFood.MEAL) 1 else 0,
                    feasts = pets.feasts - if (food == PetFood.FEAST) 1 else 0,
                    potions = pets.potions - if (food == PetFood.POTION) 1 else 0)
            }
            "feed_batch" -> {
                val request = org.json.JSONObject(item)
                val id = request.getString("id")
                val mealCount = request.getInt("MEAL")
                val feastCount = request.getInt("FEAST")
                val potionCount = request.getInt("POTION")
                require(request.length() == 4 && listOf(mealCount, feastCount, potionCount).all { it in 0..99 } &&
                    mealCount + feastCount + potionCount > 0) { "Invalid quantity" }
                require(mealCount <= pets.meals && feastCount <= pets.feasts && potionCount <= pets.potions) {
                    "Buy these items first"
                }
                require(pets.pets.any { it.id == id && it.alive }) { "Pet is unavailable" }
                pets.copy(
                    pets = pets.pets.map { pet -> if (pet.id == id) {
                        var fed = pet
                        repeat(mealCount) { fed = PetRules.feed(fed, PetFood.MEAL, today) }
                        repeat(feastCount) { fed = PetRules.feed(fed, PetFood.FEAST, today) }
                        repeat(potionCount) { fed = PetRules.feed(fed, PetFood.POTION, today) }
                        fed
                    } else pet },
                    meals = pets.meals - mealCount,
                    feasts = pets.feasts - feastCount,
                    potions = pets.potions - potionCount,
                )
            }
            "rename_pet" -> {
                val request = org.json.JSONObject(item)
                val id = request.getString("id")
                val name = PetRules.validName(request.getString("name"))
                require(pets.pets.any { it.id == id && it.alive }) { "Pet is unavailable" }
                pets.copy(pets = pets.pets.map { if (it.id == id) it.copy(name = name) else it })
            }
            else -> error("Unknown pet action")
        }
        publish(current.copy(petState = next))
    }

    override suspend fun save(goal: Goal, now: Instant) = mutex.withLock {
        load()
        saveLoaded(goal, now)
    }

    private suspend fun saveLoaded(goal: Goal, now: Instant) {
        val today = now.atZone(goal.zoneId).toLocalDate()
        val current = materialize(state.value, today)
        // Closed or completed occurrences retain their original schedule and evidence.
        val retained = current.occurrences.filter { occurrence ->
            occurrence.goal.id != goal.id || !now.isBefore(occurrence.closesAt) || current.isCompleted(occurrence.id)
        }
        val next = current.copy(
            categories = if (current.categories.any { it.id == goal.category.id }) current.categories else current.categories + goal.category,
            goals = current.goals.filterNot { it.id == goal.id } + goal,
            occurrences = retained,
            materializedThrough = current.materializedThrough + (goal.id to today.minusDays(1)),
        )
        publish(materialize(next, today))
    }

    override suspend fun setPaused(id: String, paused: Boolean, now: Instant) = mutex.withLock {
        load()
        val goal = state.value.goals.firstOrNull { it.id == id } ?: return@withLock
        saveLoaded(goal.copy(paused = paused), now)
    }

    override suspend fun complete(occurrenceId: String, evidence: CheckInEvidence): CompletionResult = mutex.withLock {
        load()
        val current = state.value
        current.completions.firstOrNull { it.occurrence.id == occurrenceId }?.let {
            return@withLock CompletionResult.Accepted(it, alreadyCompleted = true)
        }
        val occurrence = current.occurrences.firstOrNull { it.id == occurrenceId }
            ?: return@withLock CompletionResult.MissingOccurrence
        val eligibility = CheckInPolicy.evaluate(occurrence, evidence)
        if (!eligibility.accepted) return@withLock CompletionResult.Rejected(eligibility)
        val completion = Completion(occurrence, evidence)
        publish(current.copy(completions = current.completions + completion))
        CompletionResult.Accepted(completion, alreadyCompleted = false)
    }
}
