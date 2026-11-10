package hk.hku.hopin.domain

import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.StateFlow

data class Completion(val occurrence: Occurrence, val evidence: CheckInEvidence, val coins: Int = 1)
data class GoalSnapshot(
    val goals: List<Goal> = emptyList(),
    val categories: List<GoalCategory> = GoalCategory.entries,
    val savedPlaces: List<SavedPlace> = emptyList(),
    val displayName: String = "HopBunny",
    val occurrences: List<Occurrence> = emptyList(),
    val completions: List<Completion> = emptyList(),
    val materializedThrough: Map<String, LocalDate> = emptyMap(),
    val petState: PetState = PetState(),
) {
    val coinBalance: Int get() = (completions.sumOf { it.coins } - petState.spentCoins).coerceAtLeast(0)

    fun occurrencesOn(date: LocalDate): List<Occurrence> = occurrences.filter { it.date == date }
        .sortedBy { it.scheduledAt }

    fun isCompleted(id: String): Boolean = completions.any { it.occurrence.id == id }
}

sealed interface CompletionResult {
    data class Accepted(val completion: Completion, val alreadyCompleted: Boolean) : CompletionResult
    data class Rejected(val eligibility: Eligibility) : CompletionResult
    data object MissingOccurrence : CompletionResult
}

interface GoalRepository {
    val snapshot: StateFlow<GoalSnapshot>
    suspend fun loadPetProgress(): PetProgress?
    suspend fun savePetProgress(progress: PetProgress)
    suspend fun saveCategory(category: GoalCategory, now: Instant = Instant.now())
    suspend fun deleteCategory(id: String, replacementId: String?, now: Instant)
    suspend fun saveSavedPlace(savedPlace: SavedPlace)
    suspend fun deleteSavedPlace(id: String)
    suspend fun setDisplayName(name: String)
    suspend fun refresh(now: Instant, through: LocalDate)
    suspend fun save(goal: Goal, now: Instant)
    suspend fun setPaused(id: String, paused: Boolean, now: Instant)
    suspend fun complete(occurrenceId: String, evidence: CheckInEvidence): CompletionResult
    suspend fun petAction(action: String, item: String) { error("Pet shop is unavailable") }
}

/** Provider implementations return an assessment; completion remains a repository operation. */
interface PhotoVerifier {
    suspend fun verify(goal: Goal, photoPath: String): PhotoVerdict
}

fun interface LocationSource {
    suspend fun current(requiredAccuracyMeters: Int): LocationEvidence
}
