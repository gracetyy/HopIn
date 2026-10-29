package hk.hku.hopin.data

import hk.hku.hopin.domain.*
import java.time.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CatalogRepositoryTest {
    private val now = Instant.parse("2026-01-02T08:00:00Z")
    private val goal = Goal("goal", "Study", GoalCategory.STUDY, Place("Library", 22.3, 114.1),
        LocalDate.parse("2026-01-01"), LocalTime.of(9, 0), ZoneOffset.UTC, DayOfWeek.entries.toSet())
    private class Store(var saved: GoalSnapshot? = null, var fail: Boolean = false) : SnapshotStore {
        override suspend fun read() = saved
        override suspend fun write(snapshot: GoalSnapshot) { check(!fail); saved = snapshot }
    }
    private fun repository(store: Store) = LocalGoalRepository(store) { GoalSnapshot() }

    @Test fun goalAndNewCategoryPersistTogether() = runTest {
        val store = Store()
        val repo = repository(store)
        val category = GoalCategory("reading", "Reading", "study", 0xFF426C9D)
        repo.save(goal.copy(category = category), now)
        assertTrue(category in repo.snapshot.value.categories)
        assertEquals(category, repo.snapshot.value.goals.single().category)
        val restored = repository(store)
        restored.refresh(now, LocalDate.parse("2026-01-02"))
        assertTrue(category in restored.snapshot.value.categories)
        assertEquals(category, restored.snapshot.value.goals.single().category)
    }

    @Test fun failedGoalSaveLeavesCategoryDraftUncommitted() = runTest {
        val store = Store(fail = true)
        val repo = repository(store)
        val category = GoalCategory("reading", "Reading")
        assertTrue(runCatching { repo.save(goal.copy(category = category), now) }.isFailure)
        assertFalse(category in repo.snapshot.value.categories)
        assertTrue(repo.snapshot.value.goals.isEmpty())
    }

    @Test fun catalogsAndNameSurviveRepositoryReload() = runTest {
        val store = Store()
        val repo = repository(store)
        val category = GoalCategory("travel", "Travel", "place")
        val place = SavedPlace("campus", Place("Campus", 22.3, 114.1))
        repo.saveCategory(category, now)
        repo.saveSavedPlace(place)
        repo.setDisplayName(" Grace ")
        val restored = repository(store)
        restored.refresh(now, LocalDate.parse("2026-01-02"))
        assertTrue(category in restored.snapshot.value.categories)
        assertEquals(listOf(place), restored.snapshot.value.savedPlaces)
        assertEquals("Grace", restored.snapshot.value.displayName)
    }

    @Test fun deletionReassignsActiveGoalsAndPreservesClosedAndCompletedOccurrences() = runTest {
        val closed = goal.occurrence(LocalDate.parse("2026-01-01"))
        val open = goal.occurrence(LocalDate.parse("2026-01-02"))
        val completed = goal.occurrence(LocalDate.parse("2026-01-03"))
        val completion = Completion(completed, CheckInEvidence(completed.scheduledAt, null))
        val store = Store(GoalSnapshot(goals = listOf(goal), occurrences = listOf(closed, open, completed), completions = listOf(completion)))
        val repo = repository(store)
        repo.deleteCategory(GoalCategory.STUDY.id, GoalCategory.WORK.id, now)
        assertEquals(GoalCategory.WORK, repo.snapshot.value.goals.single().category)
        assertEquals(GoalCategory.WORK, repo.snapshot.value.occurrences.first { it.id == open.id }.goal.category)
        assertEquals(closed, repo.snapshot.value.occurrences.first { it.id == closed.id })
        assertEquals(completed, repo.snapshot.value.occurrences.first { it.id == completed.id })
        assertEquals(listOf(completion), repo.snapshot.value.completions)
    }

    @Test fun categoryInUseNeedsReplacementAndFinalCategoryIsRetained() = runTest {
        val store = Store(GoalSnapshot(goals = listOf(goal)))
        val repo = repository(store)
        assertTrue(runCatching { repo.deleteCategory(GoalCategory.STUDY.id, null, now) }.isFailure)
        assertEquals(4, repo.snapshot.value.categories.size)
        val finalRepo = repository(Store(GoalSnapshot(categories = listOf(GoalCategory.STUDY))))
        assertTrue(runCatching { finalRepo.deleteCategory(GoalCategory.STUDY.id, null, now) }.isFailure)
        assertEquals(listOf(GoalCategory.STUDY), finalRepo.snapshot.value.categories)
    }

    @Test fun categoryRenameUpdatesActiveOccurrenceAndKeepsHistory() = runTest {
        val closed = goal.occurrence(LocalDate.parse("2026-01-01"))
        val open = goal.occurrence(LocalDate.parse("2026-01-02"))
        val repo = repository(Store(GoalSnapshot(goals = listOf(goal), occurrences = listOf(closed, open))))
        val renamed = GoalCategory.STUDY.copy(name = "Learning", iconKey = "heart")
        repo.saveCategory(renamed, now)
        assertEquals(renamed, repo.snapshot.value.goals.single().category)
        assertEquals(renamed, repo.snapshot.value.occurrences.first { it.id == open.id }.goal.category)
        assertEquals(closed, repo.snapshot.value.occurrences.first { it.id == closed.id })
    }

    @Test fun savedPlaceEditsKeepExistingGoalLocation() = runTest {
        val saved = SavedPlace("library", goal.place)
        val repo = repository(Store(GoalSnapshot(goals = listOf(goal), savedPlaces = listOf(saved))))
        repo.saveSavedPlace(saved.copy(place = Place("New library", 22.4, 114.2)))
        assertEquals(goal.place, repo.snapshot.value.goals.single().place)
        assertEquals("library", repo.snapshot.value.savedPlaces.single().id)
        repo.deleteSavedPlace("library")
        assertTrue(repo.snapshot.value.savedPlaces.isEmpty())
        assertEquals(goal.place, repo.snapshot.value.goals.single().place)
    }

    @Test fun failedCatalogWriteKeepsPublishedState() = runTest {
        val store = Store(GoalSnapshot())
        val repo = repository(store)
        repo.refresh(now, LocalDate.parse("2026-01-02"))
        val before = repo.snapshot.value
        store.fail = true
        assertTrue(runCatching { repo.saveCategory(GoalCategory("travel", "Travel"), now) }.isFailure)
        assertEquals(before, repo.snapshot.value)
    }
}
