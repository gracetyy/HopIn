package hk.hku.hopin.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import hk.hku.hopin.data.LocalGoalRepository
import hk.hku.hopin.data.SnapshotStore
import hk.hku.hopin.domain.*
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelRefreshRegressionTest {
    private val now = Instant.parse("2026-10-28T09:30:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val goal = Goal(id = "library-visit", title = "Library visit", category = GoalCategory.STUDY,
        place = Place("Library", 22.283, 114.1371), startDate = LocalDate.of(2026, 10, 28),
        time = LocalTime.of(9, 30), zoneId = ZoneOffset.UTC, requirePhoto = false)
    private lateinit var dispatcher: TestDispatcher
    private lateinit var models: ViewModelStore

    @Before fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        models = ViewModelStore()
    }
    @After fun tearDown() { models.clear(); Dispatchers.resetMain() }
    private fun model(repository: GoalRepository): MainViewModel = MainViewModel(repository,
        LocationSource { LocationEvidence(goal.place.latitude, goal.place.longitude, 1f, now) },
        object : PhotoVerifier { override suspend fun verify(goal: Goal, photoPath: String) = PhotoVerdict.ACCEPTED },
        clock, SavedStateHandle()).also { models.put("main", it) }
    private fun check(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try { block() } finally { models.clear() }
    }

    @Test fun transientRefreshRetainsSnapshotUntilRetryRecovers() = check {
        val repository = RefreshRepository(localRepository())
        val viewModel = model(repository)
        runCurrent()
        val loaded = viewModel.state.value.snapshot
        repository.failuresRemaining = 2
        val baseline = repository.refreshCalls
        viewModel.refresh(goal.startDate.plusDays(1))
        runCurrent()
        assertEquals(loaded, viewModel.state.value.snapshot)
        assertNull(viewModel.state.value.error)
        assertTrue(viewModel.state.value.hasLoaded)
        advanceTimeBy(1_000); runCurrent()
        assertNull(viewModel.state.value.error)
        assertEquals(loaded, viewModel.state.value.snapshot)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(baseline + 3, repository.refreshCalls)
        assertNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.loading)
        assertTrue(viewModel.state.value.hasLoaded)
    }

    @Test fun persistentRefreshReportsLoadOnlyAfterBudgetExpires() = check {
        val repository = RefreshRepository(localRepository())
        val viewModel = model(repository)
        runCurrent()
        val loaded = viewModel.state.value.snapshot
        repository.failuresRemaining = Int.MAX_VALUE
        viewModel.refresh()
        runCurrent()
        advanceTimeBy(9_999); runCurrent()
        assertNull(viewModel.state.value.error)
        assertEquals(loaded, viewModel.state.value.snapshot)
        advanceTimeBy(1); runCurrent()
        assertEquals(AppError.LOAD, viewModel.state.value.error)
        assertEquals(loaded, viewModel.state.value.snapshot)
        assertFalse(viewModel.state.value.loading)
    }

    @Test fun cachedOccurrenceNavigatesImmediatelyDuringNetworkFailure() = check {
        val repository = RefreshRepository(localRepository())
        val viewModel = model(repository)
        runCurrent()
        val occurrence = viewModel.state.value.snapshot.occurrences.single()
        repository.failuresRemaining = Int.MAX_VALUE
        val calls = repository.refreshCalls
        var opened = false
        viewModel.openOccurrence(occurrence.id) { opened = true }
        assertTrue(opened)
        assertEquals(calls, repository.refreshCalls)
        assertFalse(viewModel.state.value.openingOccurrence)
        runCurrent()
        assertEquals(calls, repository.refreshCalls)
        assertNull(viewModel.state.value.error)
    }

    @Test fun locatingNonPhotoGoalCompletesInOneAction() = check {
        val repository = RefreshRepository(localRepository())
        val viewModel = model(repository)
        runCurrent()
        val occurrence = viewModel.state.value.snapshot.occurrences.single()
        viewModel.locate(occurrence.id, completeWhenReady = true)
        runCurrent()
        assertEquals(CheckInPhase.SUCCESS, viewModel.checkIn.value.phase)
        assertEquals(occurrence.id, repository.snapshot.value.completions.single().occurrence.id)
        assertEquals(1, repository.snapshot.value.coinBalance)
        assertNull(viewModel.checkIn.value.error)
    }

    @Test fun photoCaptureSkipsResumeRefreshAndSubmittedPhotoCompletes() = check {
        val photoGoal = goal.copy(requirePhoto = true, requireAi = true)
        val repository = RefreshRepository(localRepository(photoGoal))
        val viewModel = model(repository)
        runCurrent()
        val occurrence = viewModel.state.value.snapshot.occurrences.single()
        viewModel.locate(occurrence.id)
        runCurrent()
        assertEquals(CheckInPhase.READY, viewModel.checkIn.value.phase)
        val located = viewModel.checkIn.value.evidence
        val calls = repository.refreshCalls
        viewModel.photoCaptureStarted(occurrence.id)
        assertEquals(CheckInPhase.CAPTURING, viewModel.checkIn.value.phase)
        assertEquals(located, viewModel.checkIn.value.evidence)
        repository.failuresRemaining = Int.MAX_VALUE
        viewModel.refresh()
        runCurrent()
        assertEquals(calls, repository.refreshCalls)
        assertNull(viewModel.state.value.error)
        viewModel.photoCaptured(occurrence.id, "library-check-in.jpg")
        viewModel.submit()
        runCurrent()
        assertEquals(CheckInPhase.SUCCESS, viewModel.checkIn.value.phase)
        val completion = repository.snapshot.value.completions.single()
        assertEquals("library-check-in.jpg", completion.evidence.photoPath)
        assertEquals(PhotoVerdict.ACCEPTED, completion.evidence.photoVerdict)
        assertEquals(1, repository.snapshot.value.coinBalance)
    }

    @Test fun overlappingRefreshUsesLatestTargetWithinActiveRetry() = check {
        val repository = RefreshRepository(localRepository())
        val viewModel = model(repository)
        runCurrent()
        val baseline = repository.refreshCalls
        repository.failuresRemaining = 1
        viewModel.refresh(goal.startDate.plusDays(1))
        runCurrent()
        viewModel.refresh(goal.startDate.plusDays(2))
        runCurrent()
        assertEquals(baseline + 1, repository.refreshCalls)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(baseline + 2, repository.refreshCalls)
        assertEquals(goal.startDate.plusDays(2), repository.targets.last())
        assertNull(viewModel.state.value.error)
    }

    @Test fun clearingModelCancelsRefreshWithoutLoadFailure() = check {
        val local = localRepository()
        var cancelled = false
        val repository = object : GoalRepository by local {
            override suspend fun refresh(now: Instant, through: LocalDate) {
                try { awaitCancellation() } finally { cancelled = true }
            }
        }
        val viewModel = model(repository)
        runCurrent()
        models.clear()
        runCurrent()
        assertTrue(cancelled)
        assertNull(viewModel.state.value.error)
    }

    private fun localRepository(target: Goal = goal): LocalGoalRepository = LocalGoalRepository(object : SnapshotStore {
        var saved: GoalSnapshot? = GoalSnapshot(goals = listOf(target))
        override suspend fun read() = saved
        override suspend fun write(snapshot: GoalSnapshot) { saved = snapshot }
    }) { GoalSnapshot() }

    private class RefreshRepository(private val local: GoalRepository) : GoalRepository by local {
        var failuresRemaining = 0
        var refreshCalls = 0
        val targets = mutableListOf<LocalDate>()
        override suspend fun refresh(now: Instant, through: LocalDate) {
            refreshCalls++
            targets += through
            if (failuresRemaining > 0) { failuresRemaining--; throw IOException("Network temporarily unavailable") }
            local.refresh(now, through)
        }
    }
}
