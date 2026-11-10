package hk.hku.hopin.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import hk.hku.hopin.domain.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException

enum class AppError { LOAD, PET_LOAD, SAVE, LOCATION, PERMISSION, CAMERA, MISSING }
enum class CheckInPhase { IDLE, LOCATING, READY, CAPTURING, VERIFYING, SAVING, SUCCESS }
data class MainState(
    val snapshot: GoalSnapshot = GoalSnapshot(),
    val now: Instant = Instant.now(),
    val loading: Boolean = true,
    val hasLoaded: Boolean = false,
    val petProgressLoaded: Boolean = false,
    val error: AppError? = null,
    val saving: Boolean = false,
    val openingOccurrence: Boolean = false,
    val legacy: GoalSnapshot? = null,
    val petData: petData = petData(snapshot.coinBalance)
)
data class CheckInState(
    val occurrenceId: String = "",
    val phase: CheckInPhase = CheckInPhase.IDLE,
    val evidence: CheckInEvidence? = null,
    val eligibility: Eligibility? = null,
    val error: AppError? = null,
    val duplicate: Boolean = false,
)

class MainViewModel(
    private val repository: GoalRepository,
    private val locationSource: LocationSource,
    private val verifier: PhotoVerifier,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val mutableState = MutableStateFlow(MainState(now = clock.instant()))
    val state = mutableState.asStateFlow()
    private val mutableCheckIn = MutableStateFlow(CheckInState())
    val checkIn = mutableCheckIn.asStateFlow()
    private var checkJob: Job? = null
    private var refreshJob: Job? = null
    private var refreshThrough = LocalDate.now(clock)

    init {
        viewModelScope.launch {
            repository.snapshot.collect {
                val current = mutableState.value
                current.petData.c.coinGain = it.coinBalance
                mutableState.value = current.copy(snapshot = it)
            }
        }
        loadPetProgress()
        refresh()
        if (repository is hk.hku.hopin.data.CloudGoalRepository) viewModelScope.launch {
            repository.legacy.collect { mutableState.value = mutableState.value.copy(legacy = it) }
        }
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                val now = clock.instant()
                val previousDate = mutableState.value.now.atZone(clock.zone).toLocalDate()
                mutableState.value = mutableState.value.copy(now = now)
                if (now.atZone(clock.zone).toLocalDate() != previousDate) refresh()
            }
        }
    }

    fun loadPetProgress() {
        viewModelScope.launch {
            try {
                val progress = repository.loadPetProgress()
                val current = mutableState.value
                val pets = current.petData
                pets.c.coinGain = current.snapshot.coinBalance
                progress?.let(pets::restore)
                mutableState.value = current.copy(petData = pets, petProgressLoaded = true,
                    error = current.error.takeUnless { it == AppError.PET_LOAD })
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = mutableState.value.copy(error = AppError.PET_LOAD)
            }
        }
    }

    fun savePetProgress() {
        if (!state.value.petProgressLoaded) return
        val progress = state.value.petData.progress()
        viewModelScope.launch {
            try {
                repository.savePetProgress(progress)
                mutableState.value = mutableState.value.copy(error = mutableState.value.error.takeUnless { it == AppError.SAVE })
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = mutableState.value.copy(error = AppError.SAVE)
            }
        }
    }

    fun refresh(through: LocalDate = LocalDate.now(clock)) {
        if (checkIn.value.phase in setOf(CheckInPhase.LOCATING, CheckInPhase.CAPTURING, CheckInPhase.VERIFYING, CheckInPhase.SAVING)) return
        refreshThrough = maxOf(refreshThrough, through)
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            try {
                withTimeout(10_000) {
                    while (true) {
                        val target = refreshThrough
                        try {
                            repository.refresh(clock.instant(), target)
                            if (!refreshThrough.isAfter(target)) break
                        } catch (error: java.io.IOException) { delay(1_000) }
                    }
                }
                mutableState.value = mutableState.value.copy(loading = false, hasLoaded = true,
                    error = mutableState.value.error.takeUnless { it == AppError.LOAD })
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                mutableState.value = mutableState.value.copy(loading = false, error = AppError.LOAD)
            }
        }
    }

    fun openOccurrence(id: String, onOpened: () -> Unit) {
        if (state.value.openingOccurrence) return
        if (state.value.snapshot.occurrences.any { it.id == id }) { onOpened(); return }
        val date = runCatching { LocalDate.parse(id.substringAfterLast(':')) }.getOrNull()
            ?: return run { mutableState.value = state.value.copy(error = AppError.MISSING) }
        mutableState.value = state.value.copy(openingOccurrence = true)
        viewModelScope.launch {
            try {
                repository.refresh(clock.instant(), date)
                val snapshot = repository.snapshot.value
                if (snapshot.occurrences.none { it.id == id }) {
                    mutableState.value = mutableState.value.copy(error = AppError.MISSING)
                } else {
                    mutableState.value = mutableState.value.copy(snapshot = snapshot, error = null)
                    onOpened()
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = mutableState.value.copy(error = AppError.LOAD)
            } finally {
                mutableState.value = mutableState.value.copy(openingOccurrence = false)
            }
        }
    }

    fun save(goal: Goal, onSaved: () -> Unit) {
        if (state.value.saving) return
        mutableState.value = state.value.copy(saving = true)
        viewModelScope.launch {
            try {
                repository.save(goal, clock.instant())
                mutableState.value = mutableState.value.copy(error = null, saving = false)
                onSaved()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = mutableState.value.copy(error = AppError.SAVE, saving = false)
            }
        }
    }

    private fun updateCatalog(action: suspend () -> Unit, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            try { action(); clearError(); onSaved() }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = mutableState.value.copy(error = AppError.SAVE)
            }
        }
    }
    fun saveCategory(category: GoalCategory) = updateCatalog({ repository.saveCategory(category, clock.instant()) })
    fun deleteCategory(id: String, replacement: String?) = updateCatalog({ repository.deleteCategory(id, replacement, clock.instant()) })
    fun savePlace(place: SavedPlace, onSaved: () -> Unit = {}) = updateCatalog({ repository.saveSavedPlace(place) }, onSaved)
    fun deletePlace(id: String) = updateCatalog({ repository.deleteSavedPlace(id) })
    fun setDisplayName(name: String) = updateCatalog({ repository.setDisplayName(name) })

    fun pause(goal: Goal) = updateCatalog({ repository.setPaused(goal.id, !goal.paused, clock.instant()) })
    fun importLegacy(ids: Set<String>) = updateCatalog({ (repository as hk.hku.hopin.data.CloudGoalRepository).importLegacy(ids) })
    fun keepLegacyOnDevice() { (repository as? hk.hku.hopin.data.CloudGoalRepository)?.keepLegacyOnDevice() }
    fun clearError() { mutableState.value = mutableState.value.copy(error = null) }

    suspend fun currentLocation(): LocationEvidence = locationSource.current(GoalDefaults.RADIUS_METERS)

    fun selectCheckIn(id: String) {
        if (mutableCheckIn.value.occurrenceId == id) return
        checkJob?.cancel()
        val evidence = if (savedState.get<String>("checkId") == id) restoreEvidence() else null
        mutableCheckIn.value = CheckInState(id, if (evidence == null) CheckInPhase.IDLE else CheckInPhase.READY, evidence)
    }

    fun locate(id: String, completeWhenReady: Boolean = false) {
        val requiredAccuracy = state.value.snapshot.occurrences.firstOrNull { it.id == id }?.goal?.place?.radiusMeters
            ?: return failCheckIn(AppError.MISSING)
        checkJob?.cancel()
        mutableCheckIn.value = CheckInState(id, CheckInPhase.LOCATING)
        checkJob = viewModelScope.launch {
            try {
                val location = locationSource.current(requiredAccuracy)
                val evidence = CheckInEvidence(clock.instant(), location)
                rememberEvidence(id, evidence)
                mutableCheckIn.value = CheckInState(id, CheckInPhase.READY, evidence)
                if (completeWhenReady) submit()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failCheckIn(if (error is SecurityException) AppError.PERMISSION else AppError.LOCATION)
            }
        }
    }

    fun photoCaptured(id: String, path: String) {
        selectCheckIn(id)
        val evidence = mutableCheckIn.value.evidence ?: restoreEvidence()
        if (evidence == null) { failCheckIn(AppError.LOCATION); return }
        val captured = evidence.copy(capturedAt = clock.instant(), photoPath = path, photoVerdict = PhotoVerdict.PENDING)
        rememberEvidence(id, captured)
        mutableCheckIn.value = CheckInState(id, CheckInPhase.READY, captured)
    }

    fun photoCaptureStarted(id: String) {
        if (mutableCheckIn.value.occurrenceId == id && mutableCheckIn.value.evidence?.location != null)
            mutableCheckIn.value = mutableCheckIn.value.copy(phase = CheckInPhase.CAPTURING)
    }

    fun failCheckIn(error: AppError) {
        val current = mutableCheckIn.value
        mutableCheckIn.value = current.copy(phase = if (current.evidence == null) CheckInPhase.IDLE else CheckInPhase.READY, error = error)
    }

    fun cancelCheckIn() {
        checkJob?.cancel()
        val current = mutableCheckIn.value
        mutableCheckIn.value = current.copy(phase = if (current.evidence == null) CheckInPhase.IDLE else CheckInPhase.READY)
    }

    fun submit() {
        val initial = mutableCheckIn.value
        if (initial.phase != CheckInPhase.READY) return
        val occurrence = state.value.snapshot.occurrences.firstOrNull { it.id == initial.occurrenceId }
            ?: return failCheckIn(AppError.MISSING)
        var evidence = initial.evidence ?: return failCheckIn(AppError.LOCATION)
        // Goals without photos check the time at submission; photos retain their capture instant.
        if (!occurrence.goal.requirePhoto) evidence = evidence.copy(capturedAt = clock.instant())
        mutableCheckIn.value = initial.copy(phase = CheckInPhase.SAVING, error = null, eligibility = null)
        checkJob = viewModelScope.launch {
            try {
                if (repository !is hk.hku.hopin.data.CloudGoalRepository && occurrence.goal.requireAi && evidence.photoPath != null) {
                    val preliminary = CheckInPolicy.evaluate(occurrence, evidence)
                    if (preliminary.issues.any { it !in setOf(CheckInIssue.AI_PENDING, CheckInIssue.AI_REJECTED, CheckInIssue.AI_UNAVAILABLE) }) {
                        mutableCheckIn.value = initial.copy(eligibility = preliminary)
                        return@launch
                    }
                    mutableCheckIn.value = initial.copy(phase = CheckInPhase.VERIFYING, error = null)
                    evidence = evidence.copy(photoVerdict = verifier.verify(occurrence.goal, evidence.photoPath!!))
                }
                mutableCheckIn.value = initial.copy(phase = CheckInPhase.SAVING, evidence = evidence, error = null)
                when (val result = repository.complete(occurrence.id, evidence)) {
                    is CompletionResult.Accepted -> {
                        savedState.remove<String>("checkId")
                        mutableCheckIn.value = initial.copy(phase = CheckInPhase.SUCCESS, evidence = result.completion.evidence,
                            eligibility = null, error = null, duplicate = result.alreadyCompleted)
                    }
                    is CompletionResult.Rejected -> mutableCheckIn.value = initial.copy(evidence = evidence, eligibility = result.eligibility)
                    CompletionResult.MissingOccurrence -> failCheckIn(AppError.MISSING)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failCheckIn(AppError.SAVE)
            }
        }
    }

    private fun rememberEvidence(id: String, evidence: CheckInEvidence) {
        savedState["checkId"] = id
        savedState["capturedAt"] = evidence.capturedAt.toString()
        savedState["photo"] = evidence.photoPath
        evidence.location?.let {
            savedState["lat"] = it.latitude; savedState["lon"] = it.longitude
            savedState["accuracy"] = it.accuracyMeters; savedState["measuredAt"] = it.measuredAt.toString()
        }
    }

    private fun restoreEvidence(): CheckInEvidence? {
        val captured = savedState.get<String>("capturedAt") ?: return null
        val measured = savedState.get<String>("measuredAt") ?: return null
        return CheckInEvidence(Instant.parse(captured), LocationEvidence(
            savedState.get<Double>("lat") ?: return null, savedState.get<Double>("lon") ?: return null,
            savedState.get<Float>("accuracy") ?: return null, Instant.parse(measured)), savedState["photo"], PhotoVerdict.PENDING)
    }
}
