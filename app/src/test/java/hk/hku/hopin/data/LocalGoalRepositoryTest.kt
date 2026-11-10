package hk.hku.hopin.data

import hk.hku.hopin.domain.CheckInEvidence
import hk.hku.hopin.domain.CheckInIssue
import hk.hku.hopin.domain.CompletionResult
import hk.hku.hopin.domain.Completion
import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.GoalCategory
import hk.hku.hopin.domain.GoalDefaults
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.domain.LocationEvidence
import hk.hku.hopin.domain.Occurrence
import hk.hku.hopin.domain.Place
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalGoalRepositoryTest {

    @Test
    fun duplicateCompletionCreditsOneCoin() = runTest {
        val store = InMemorySnapshotStore()
        val repository = repository(store)
        val goal = dailyGoal()
        repository.save(goal, instant("2026-01-01T08:00:00Z"))
        val occurrence = repository.snapshot.value.occurrences.single()
        val evidence = evidenceFor(occurrence)

        val first = repository.complete(occurrence.id, evidence)
        val second = repository.complete(occurrence.id, evidence)

        assertTrue(first is CompletionResult.Accepted)
        assertFalse((first as CompletionResult.Accepted).alreadyCompleted)
        assertTrue(second is CompletionResult.Accepted)
        assertTrue((second as CompletionResult.Accepted).alreadyCompleted)
        assertEquals(1, repository.snapshot.value.completions.size)
        assertEquals(1, repository.snapshot.value.coinBalance)
    }

    @Test
    fun concurrentCompletionsCreateOneCompletionAndOneCoin() = runTest {
        val store = InMemorySnapshotStore()
        val repository = repository(store)
        val goal = dailyGoal()
        repository.save(goal, instant("2026-01-01T08:00:00Z"))
        val occurrence = repository.snapshot.value.occurrences.single()
        val evidence = evidenceFor(occurrence)

        val results = coroutineScope {
            (1..8).map {
                async { repository.complete(occurrence.id, evidence) }
            }.awaitAll()
        }

        val accepted = results.filterIsInstance<CompletionResult.Accepted>()
        assertEquals(8, accepted.size)
        assertEquals(1, accepted.count { !it.alreadyCompleted })
        assertEquals(7, accepted.count { it.alreadyCompleted })
        assertEquals(1, repository.snapshot.value.completions.size)
        assertEquals(1, repository.snapshot.value.coinBalance)
    }

    @Test
    fun failedCompletionWriteLeavesObservableStateUnchanged() = runTest {
        val store = InMemorySnapshotStore()
        val repository = repository(store)
        val goal = dailyGoal()
        repository.save(goal, instant("2026-01-01T08:00:00Z"))
        val occurrence = repository.snapshot.value.occurrences.single()
        val before = repository.snapshot.value
        store.failWrites = true

        val thrown = runCatching {
            repository.complete(occurrence.id, evidenceFor(occurrence))
        }.exceptionOrNull()

        assertTrue(thrown is SnapshotWriteFailure)
        assertEquals(before, repository.snapshot.value)
        assertEquals(before, store.persisted)
    }

    @Test
    fun invalidEvidenceDoesNotCreateRewards() = runTest {
        val store = InMemorySnapshotStore()
        val repository = repository(store)
        val goal = dailyGoal()
        repository.save(goal, instant("2026-01-01T08:00:00Z"))
        val occurrence = repository.snapshot.value.occurrences.single()

        val result = repository.complete(
            occurrence.id,
            CheckInEvidence(capturedAt = occurrence.scheduledAt, location = null),
        )

        assertTrue(result is CompletionResult.Rejected)
        assertTrue(
            (result as CompletionResult.Rejected).eligibility.issues.contains(CheckInIssue.LOCATION_REQUIRED),
        )
        assertTrue(repository.snapshot.value.completions.isEmpty())
        assertEquals(0, repository.snapshot.value.coinBalance)
    }

    @Test
    fun saveEditPreservesCompletedAndClosedOccurrenceHistory() = runTest {
        val store = InMemorySnapshotStore()
        val repository = repository(store)
        val original = dailyGoal()
        repository.save(original, instant("2026-01-01T08:00:00Z"))
        repository.refresh(
            now = instant("2026-01-02T12:00:00Z"),
            through = LocalDate.of(2026, 1, 2),
        )
        val janFirst = repository.snapshot.value.occurrences.single { it.date == LocalDate.of(2026, 1, 1) }
        val janSecond = repository.snapshot.value.occurrences.single { it.date == LocalDate.of(2026, 1, 2) }
        val completedEvidence = evidenceFor(janFirst)
        val completion = repository.complete(janFirst.id, completedEvidence)
        assertTrue(completion is CompletionResult.Accepted)

        val edited = original.copy(title = "Edited focus", time = LocalTime.of(11, 0))
        repository.save(edited, instant("2026-01-03T12:00:00Z"))

        val afterEdit = repository.snapshot.value
        val retainedCompleted = afterEdit.occurrences.single { it.id == janFirst.id }
        val retainedClosed = afterEdit.occurrences.single { it.id == janSecond.id }
        assertEquals(edited, afterEdit.goals.single())
        assertEquals(original.title, retainedCompleted.goal.title)
        assertEquals(original.time, retainedClosed.goal.time)
        assertTrue(afterEdit.isCompleted(janFirst.id))
        assertEquals(completedEvidence, afterEdit.completions.single().evidence)

        repository.refresh(
            now = instant("2026-01-04T12:00:00Z"),
            through = LocalDate.of(2026, 1, 4),
        )
        val futureOccurrence = repository.snapshot.value.occurrences.single {
            it.date == LocalDate.of(2026, 1, 4)
        }
        assertEquals(edited.title, futureOccurrence.goal.title)
        assertEquals(edited.time, futureOccurrence.goal.time)
    }

    @Test
    fun pauseRefreshAndResumeDoesNotCreatePausedDayOccurrences() = runTest {
        val store = InMemorySnapshotStore()
        val repository = repository(store)
        val goal = dailyGoal()
        repository.save(goal, instant("2026-01-01T08:00:00Z"))

        repository.setPaused(goal.id, paused = true, now = instant("2026-01-02T12:00:00Z"))
        repository.refresh(
            now = instant("2026-01-05T12:00:00Z"),
            through = LocalDate.of(2026, 1, 5),
        )
        val pausedDates = repository.snapshot.value.occurrences.map { it.date }.toSet()
        assertEquals(
            setOf(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2)),
            pausedDates,
        )
        assertEquals(LocalDate.of(2026, 1, 5), repository.snapshot.value.materializedThrough[goal.id])

        repository.setPaused(goal.id, paused = false, now = instant("2026-01-05T12:00:00Z"))
        val resumedDates = repository.snapshot.value.occurrences.map { it.date }.toSet()

        assertEquals(
            setOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 5),
            ),
            resumedDates,
        )
        assertEquals(LocalDate.of(2026, 1, 5), repository.snapshot.value.materializedThrough[goal.id])
    }

    @Test
    fun freshRepositoryLoadsPersistedGoalBeforePausing() = runTest {
        val goal = dailyGoal()
        val store = InMemorySnapshotStore(GoalSnapshot(goals = listOf(goal)))
        val repository = repository(store)

        repository.setPaused(
            id = goal.id,
            paused = true,
            now = instant("2026-01-01T08:00:00Z"),
        )

        assertTrue(repository.snapshot.value.goals.single().paused)
        assertTrue(store.persisted!!.goals.single().paused)
    }

    @Test
    fun reloadedRepositoryRetainsCompletionHistory() = runTest {
        val store = InMemorySnapshotStore()
        val originalRepository = repository(store)
        val goal = dailyGoal()
        originalRepository.save(goal, instant("2026-01-01T08:00:00Z"))
        val occurrence = originalRepository.snapshot.value.occurrences.single()
        val evidence = evidenceFor(occurrence)
        val result = originalRepository.complete(occurrence.id, evidence)
        assertTrue(result is CompletionResult.Accepted)

        val reloadedRepository = repository(store)
        reloadedRepository.refresh(
            now = instant("2026-01-02T12:00:00Z"),
            through = LocalDate.of(2026, 1, 2),
        )

        val reloaded = reloadedRepository.snapshot.value
        assertTrue(reloaded.isCompleted(occurrence.id))
        assertEquals(1, reloaded.coinBalance)
        assertEquals(evidence, reloaded.completions.single().evidence)
        assertTrue(reloaded.occurrences.any { it.id == occurrence.id })
    }

    @Test
    fun petPurchasesSpendEarnedCoinsAndSurviveReload() = runTest {
        val store = InMemorySnapshotStore()
        val goal = dailyGoal()
        val completions = (1..12).map { day ->
            val occurrence = goal.occurrence(LocalDate.of(2026, 1, day))
            Completion(occurrence, evidenceFor(occurrence))
        }
        val original = LocalGoalRepository(store) { GoalSnapshot(completions = completions) }
        original.refresh(instant("2026-01-12T12:00:00Z"), LocalDate.of(2026, 1, 12))
        original.petAction("buy_pet", "CAT")
        original.petAction("buy_pet", "DOG")
        assertEquals(2, original.snapshot.value.petState.pets.size)
        assertEquals(1, original.snapshot.value.coinBalance)
        original.petAction("buy_food", "MEAL")
        assertEquals(0, original.snapshot.value.coinBalance)
        assertEquals(1, original.snapshot.value.petState.meals)

        val reloaded = repository(store)
        reloaded.refresh(instant("2026-01-12T12:00:00Z"), LocalDate.of(2026, 1, 12))
        assertEquals(2, reloaded.snapshot.value.petState.pets.size)
        assertEquals(1, reloaded.snapshot.value.petState.meals)
        assertEquals(0, reloaded.snapshot.value.coinBalance)
        assertTrue(runCatching { reloaded.petAction("buy_food", "MEAL") }.isFailure)
    }

    @Test
    fun starterChoiceIsFreeAndCannotBeClaimedAgainAfterDeath() = runTest {
        val store = InMemorySnapshotStore()
        val original = repository(store)
        original.petAction("claim_starter", "RABBIT")
        val starter = original.snapshot.value.petState.pets.single()
        assertEquals(0, original.snapshot.value.petState.spentCoins)
        assertTrue(original.snapshot.value.petState.starterClaimed)
        assertEquals("RABBIT", starter.species.name)
        assertTrue(runCatching { original.petAction("claim_starter", "CAT") }.isFailure)

        val afterDeath = starter.lastDecayDate.plusDays(5)
        original.refresh(afterDeath.atStartOfDay(ZoneOffset.UTC).toInstant(), afterDeath)
        assertFalse(original.snapshot.value.petState.pets.single().alive)
        assertTrue(runCatching { original.petAction("claim_starter", "CAT") }.isFailure)

        val reloaded = repository(store)
        reloaded.refresh(afterDeath.atStartOfDay(ZoneOffset.UTC).toInstant(), afterDeath)
        assertTrue(reloaded.snapshot.value.petState.starterClaimed)
        assertFalse(reloaded.snapshot.value.petState.pets.single().alive)
    }

    @Test
    fun feastAndPotionPurchasesPersistAndPotionOnlyAddsXp() = runTest {
        val store = InMemorySnapshotStore()
        val goal = dailyGoal()
        val completions = (1..3).map { day ->
            val occurrence = goal.occurrence(LocalDate.of(2026, 1, day))
            Completion(occurrence, evidenceFor(occurrence))
        }
        val original = LocalGoalRepository(store) { GoalSnapshot(completions = completions) }
        val today = LocalDate.now(ZoneOffset.UTC)
        original.refresh(today.atStartOfDay(ZoneOffset.UTC).toInstant(), today)
        original.petAction("claim_starter", "CAT")
        original.petAction("buy_food", "FEAST")
        original.petAction("buy_food", "POTION")
        assertEquals(0, original.snapshot.value.coinBalance)

        val reloaded = repository(store)
        reloaded.refresh(today.atStartOfDay(ZoneOffset.UTC).toInstant(), today)
        assertEquals(1, reloaded.snapshot.value.petState.feasts)
        assertEquals(1, reloaded.snapshot.value.petState.potions)
        val pet = reloaded.snapshot.value.petState.pets.single()
        reloaded.petAction("use_potion", pet.id)
        val after = reloaded.snapshot.value.petState
        assertEquals(0, after.potions)
        assertEquals(1, after.feasts)
        assertEquals(100, after.pets.single().hunger)
        assertEquals(2, after.pets.single().level)
        assertEquals(2, after.pets.single().experience)
    }

    private fun repository(store: InMemorySnapshotStore): LocalGoalRepository =
        LocalGoalRepository(store) { GoalSnapshot() }

    private fun dailyGoal(
        id: String = "goal-1",
        startDate: LocalDate = LocalDate.of(2026, 1, 1),
        title: String = "Focus",
        time: LocalTime = LocalTime.of(9, 0),
        minutesBefore: Int = 30,
        minutesAfter: Int = 60,
        paused: Boolean = false,
    ): Goal = Goal(
        id = id,
        title = title,
        category = GoalCategory.STUDY,
        place = Place("Library", 0.0, 0.0, radiusMeters = GoalDefaults.RADIUS_METERS),
        startDate = startDate,
        time = time,
        zoneId = ZoneOffset.UTC,
        weekdays = DayOfWeek.values().toSet(),
        minutesBefore = minutesBefore,
        minutesAfter = minutesAfter,
        paused = paused,
    )

    private fun evidenceFor(occurrence: Occurrence): CheckInEvidence = CheckInEvidence(
        capturedAt = occurrence.scheduledAt,
        location = LocationEvidence(
            latitude = occurrence.goal.place.latitude,
            longitude = occurrence.goal.place.longitude,
            accuracyMeters = 1.0f,
            measuredAt = occurrence.scheduledAt,
        ),
    )

    private fun instant(value: String): Instant = Instant.parse(value)
}

private class InMemorySnapshotStore(
    var persisted: GoalSnapshot? = null,
) : SnapshotStore {
    var failWrites: Boolean = false

    override suspend fun read(): GoalSnapshot? = persisted

    override suspend fun write(snapshot: GoalSnapshot) {
        if (failWrites) throw SnapshotWriteFailure()
        persisted = snapshot
    }
}

private class SnapshotWriteFailure : IllegalStateException("snapshot write failed")
