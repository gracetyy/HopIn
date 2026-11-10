package hk.hku.hopin.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import hk.hku.hopin.data.LocalGoalRepository
import hk.hku.hopin.data.SnapshotStore
import hk.hku.hopin.domain.CheckInIssue
import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.GoalCategory
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.domain.LocationEvidence
import hk.hku.hopin.domain.LocationSource
import hk.hku.hopin.domain.Occurrence
import hk.hku.hopin.domain.PhotoVerdict
import hk.hku.hopin.domain.PhotoVerifier
import hk.hku.hopin.domain.Place
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private val capturedAt = Instant.parse("2026-01-01T09:30:00Z")
    private val clock = Clock.fixed(capturedAt, ZoneOffset.UTC)
    private lateinit var dispatcher: TestDispatcher
    private lateinit var viewModels: ViewModelStore
    private var nextViewModelKey = 0

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        viewModels = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun initialRefreshAndCancelledVerificationRetainEvidenceForSuccessfulSubmit() = runViewModelTest {
        val goal = goal(requirePhoto = true, requireAi = true)
        val repository = repository(goal)
        val verifier = RecordingPhotoVerifier(listOf(PhotoVerdict.ACCEPTED)).apply { block = true }
        val viewModel = createViewModel(repository, verifier)

        runCurrent()

        assertFalse(viewModel.state.value.loading)
        assertNull(viewModel.state.value.error)
        assertEquals(listOf(goal), viewModel.state.value.snapshot.goals)
        assertEquals(1, viewModel.state.value.snapshot.occurrences.size)
        val occurrence = occurrence(viewModel)
        assertEquals(goal.id, occurrence.goal.id)

        locate(viewModel, occurrence)
        viewModel.photoCaptured(occurrence.id, "photo.jpg")
        val capturedEvidence = viewModel.checkIn.value.evidence
        assertNotNull(capturedEvidence)

        viewModel.submit()
        runCurrent()
        assertEquals(CheckInPhase.VERIFYING, viewModel.checkIn.value.phase)

        viewModel.cancelCheckIn()
        runCurrent()

        assertEquals(CheckInPhase.READY, viewModel.checkIn.value.phase)
        assertEquals(capturedEvidence, viewModel.checkIn.value.evidence)
        assertNull(viewModel.checkIn.value.error)

        verifier.block = false
        viewModel.submit()
        runCurrent()

        assertEquals(CheckInPhase.SUCCESS, viewModel.checkIn.value.phase)
        assertEquals(PhotoVerdict.ACCEPTED, viewModel.checkIn.value.evidence?.photoVerdict)
        assertEquals(1, repository.snapshot.value.coinBalance)
    }

    @Test
    fun cameraFailureRetainsLocationEvidenceAndRetryCompletes() = runViewModelTest {
        val goal = goal(requirePhoto = true)
        val repository = repository(goal)
        val viewModel = createViewModel(repository, RecordingPhotoVerifier())
        runCurrent()
        val occurrence = occurrence(viewModel)

        locate(viewModel, occurrence)
        val locationEvidence = viewModel.checkIn.value.evidence
        assertNotNull(locationEvidence)

        viewModel.failCheckIn(AppError.CAMERA)

        assertEquals(CheckInPhase.READY, viewModel.checkIn.value.phase)
        assertEquals(AppError.CAMERA, viewModel.checkIn.value.error)
        assertEquals(locationEvidence, viewModel.checkIn.value.evidence)

        viewModel.photoCaptured(occurrence.id, "retry-photo.jpg")
        viewModel.submit()
        runCurrent()

        assertEquals(CheckInPhase.SUCCESS, viewModel.checkIn.value.phase)
        assertEquals("retry-photo.jpg", viewModel.checkIn.value.evidence?.photoPath)
        assertEquals(1, repository.snapshot.value.coinBalance)
    }

    @Test
    fun unavailableAiCanRetrySamePhotoAndDuplicateCompletionLeavesCoinBalanceUnchanged() = runViewModelTest {
        val goal = goal(requirePhoto = true, requireAi = true)
        val repository = repository(goal)
        val verifier = RecordingPhotoVerifier(
            listOf(PhotoVerdict.UNAVAILABLE, PhotoVerdict.ACCEPTED, PhotoVerdict.ACCEPTED),
        )
        val viewModel = createViewModel(repository, verifier)
        runCurrent()
        val occurrence = occurrence(viewModel)

        locate(viewModel, occurrence)
        viewModel.photoCaptured(occurrence.id, "same-photo.jpg")
        viewModel.submit()
        runCurrent()

        assertEquals(CheckInPhase.READY, viewModel.checkIn.value.phase)
        assertTrue(viewModel.checkIn.value.eligibility!!.issues.contains(CheckInIssue.AI_UNAVAILABLE))
        assertEquals(0, repository.snapshot.value.coinBalance)

        viewModel.submit()
        runCurrent()

        assertEquals(CheckInPhase.SUCCESS, viewModel.checkIn.value.phase)
        assertEquals(listOf("same-photo.jpg", "same-photo.jpg"), verifier.paths)
        assertEquals(PhotoVerdict.ACCEPTED, repository.snapshot.value.completions.single().evidence.photoVerdict)
        assertEquals(1, repository.snapshot.value.coinBalance)

        val second = createViewModel(repository, verifier)
        runCurrent()
        val reloadedOccurrence = second.state.value.snapshot.occurrences.single()
        locate(second, reloadedOccurrence)
        second.photoCaptured(reloadedOccurrence.id, "same-photo.jpg")
        second.submit()
        runCurrent()

        assertEquals(CheckInPhase.SUCCESS, second.checkIn.value.phase)
        assertTrue(second.checkIn.value.duplicate)
        assertEquals(listOf("same-photo.jpg", "same-photo.jpg", "same-photo.jpg"), verifier.paths)
        assertEquals(1, repository.snapshot.value.completions.size)
        assertEquals(1, repository.snapshot.value.coinBalance)
    }

    @Test
    fun checkInLocationUsesAccuracyLimitAndPickerUsesGeneralAccuracy() = runViewModelTest {
        val requested = mutableListOf<Int>()
        val target = goal().let { it.copy(place = it.place.copy(radiusMeters = 20)) }
        val viewModel = createViewModel(repository(target), RecordingPhotoVerifier(), LocationSource { accuracy ->
            requested += accuracy
            locationEvidence()
        })
        runCurrent()
        locate(viewModel, occurrence(viewModel))
        viewModel.currentLocation()
        assertEquals(listOf(hk.hku.hopin.domain.CheckInPolicy.ACCURACY_LIMIT_METERS, hk.hku.hopin.domain.GoalDefaults.RADIUS_METERS), requested)
    }

    @Test
    fun openingProjectedOccurrenceWaitsForPersistenceAndPublishesBeforeNavigation() = runViewModelTest {
        val goal = goal()
        val gate = CompletableDeferred<Unit>()
        var waitForWrite = false
        val store = object : SnapshotStore {
            var persisted = GoalSnapshot(goals = listOf(goal))
            override suspend fun read() = persisted
            override suspend fun write(snapshot: GoalSnapshot) {
                if (waitForWrite) gate.await()
                persisted = snapshot
            }
        }
        val repository = LocalGoalRepository(store) { GoalSnapshot() }
        val viewModel = createViewModel(repository, RecordingPhotoVerifier())
        runCurrent()
        val id = "${goal.id}:${goal.startDate.plusDays(2)}"
        waitForWrite = true
        var opened = false
        viewModel.openOccurrence(id) {
            assertTrue(viewModel.state.value.snapshot.occurrences.any { it.id == id })
            opened = true
        }
        runCurrent()
        assertFalse(opened)
        assertTrue(viewModel.state.value.openingOccurrence)
        gate.complete(Unit)
        runCurrent()
        assertTrue(opened)
        assertFalse(viewModel.state.value.openingOccurrence)
    }

    @Test
    fun openingWriteFailureStaysOnOriginAndExposesLoadError() = runViewModelTest {
        val goal = goal()
        var failWrites = false
        val store = object : SnapshotStore {
            var persisted = GoalSnapshot(goals = listOf(goal))
            override suspend fun read() = persisted
            override suspend fun write(snapshot: GoalSnapshot) {
                if (failWrites) error("Storage unavailable")
                persisted = snapshot
            }
        }
        val viewModel = createViewModel(LocalGoalRepository(store) { GoalSnapshot() }, RecordingPhotoVerifier())
        runCurrent()
        failWrites = true
        var opened = false
        viewModel.openOccurrence("${goal.id}:${goal.startDate.plusDays(2)}") { opened = true }
        runCurrent()
        assertFalse(opened)
        assertEquals(AppError.LOAD, viewModel.state.value.error)
        assertFalse(viewModel.state.value.openingOccurrence)
    }

    private fun createViewModel(
        repository: LocalGoalRepository,
        verifier: PhotoVerifier,
        locationSource: LocationSource = LocationSource { locationEvidence() },
    ): MainViewModel {
        val viewModel = MainViewModel(
            repository = repository,
            locationSource = locationSource,
            verifier = verifier,
            clock = clock,
            savedState = SavedStateHandle(),
        )
        viewModels.put("main-${nextViewModelKey++}", viewModel)
        return viewModel
    }

    private fun TestScope.locate(viewModel: MainViewModel, occurrence: Occurrence) {
        viewModel.selectCheckIn(occurrence.id)
        viewModel.locate(occurrence.id)
        runCurrent()
        assertEquals(CheckInPhase.READY, viewModel.checkIn.value.phase)
        assertNotNull(viewModel.checkIn.value.evidence)
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            block(this)
        } finally {
            viewModels.clear()
        }
    }

    private fun occurrence(viewModel: MainViewModel): Occurrence =
        viewModel.state.value.snapshot.occurrences.single()

    private fun repository(goal: Goal): LocalGoalRepository =
        LocalGoalRepository(InMemorySnapshotStore(GoalSnapshot(goals = listOf(goal)))) { GoalSnapshot() }

    private fun goal(
        id: String = "goal-1",
        requirePhoto: Boolean = false,
        requireAi: Boolean = false,
    ): Goal = Goal(
        id = id,
        title = "Focus",
        category = GoalCategory.STUDY,
        place = Place("Library", 0.0, 0.0),
        startDate = LocalDate.of(2026, 1, 1),
        time = LocalTime.of(9, 0),
        zoneId = ZoneOffset.UTC,
        weekdays = DayOfWeek.values().toSet(),
        requirePhoto = requirePhoto,
        requireAi = requireAi,
    )

    private fun locationEvidence() = LocationEvidence(
        latitude = 0.0,
        longitude = 0.0,
        accuracyMeters = 1.0f,
        measuredAt = capturedAt,
    )
}

private class InMemorySnapshotStore(
    var persisted: GoalSnapshot? = null,
) : SnapshotStore {
    override suspend fun read(): GoalSnapshot? = persisted

    override suspend fun write(snapshot: GoalSnapshot) {
        persisted = snapshot
    }
}

private class RecordingPhotoVerifier(
    verdicts: List<PhotoVerdict> = emptyList(),
) : PhotoVerifier {
    private val responses = verdicts.toMutableList()
    private val gate = CompletableDeferred<Unit>()
    val paths = mutableListOf<String>()
    var block = false

    override suspend fun verify(goal: Goal, photoPath: String): PhotoVerdict {
        paths += photoPath
        if (block) gate.await()
        return responses.removeAt(0)
    }
}
