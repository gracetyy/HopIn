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

    override suspend fun refresh(now: Instant, through: LocalDate) = mutex.withLock {
        load()
        val next = materialize(state.value, through)
        if (next != state.value) publish(next)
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
