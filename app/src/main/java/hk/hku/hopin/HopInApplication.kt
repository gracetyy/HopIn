package hk.hku.hopin

import android.app.Application
import hk.hku.hopin.data.*
import hk.hku.hopin.domain.GoalRepository
import hk.hku.hopin.domain.PhotoVerifier
import hk.hku.hopin.platform.GoalReminders
import java.io.File
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.AuthStatus

class HopInApplication : Application() {
    val clock: Clock = Clock.systemDefaultZone()
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val auth: AuthRepository by lazy { AuthRepository(this) }
    private var activeUserId: String? = null
    private var activeGoals: GoalRepository? = null
    private var reminderJob: Job? = null
    val goals: GoalRepository get() = activeGoals ?: error("No signed-in user")

    fun goalsForUser(userId: String): GoalRepository {
        if (activeUserId != userId || activeGoals == null) {
            reminderJob?.cancel()
            val preferences = getSharedPreferences("active_account", MODE_PRIVATE)
            if (preferences.getString("user_id", null) != userId) reminders.clear()
            preferences.edit().putString("user_id", userId).apply()
            activeUserId = userId
            activeGoals = CloudGoalRepository(auth, userId, JsonSnapshotStore(File(filesDir, "goals-$userId.json")), getSharedPreferences("cloud_import", MODE_PRIVATE))
            val repository = goals
            reminderJob = applicationScope.launch {
                if (repository is CloudGoalRepository) {
                    kotlinx.coroutines.flow.combine(repository.snapshot, repository.loaded) { snapshot, loaded -> snapshot to loaded }
                        .collect { (snapshot, loaded) -> if (loaded) reminders.sync(snapshot) }
                } else repository.snapshot.collect { reminders.sync(it) }
            }
        }
        return goals
    }

    fun clearUser() {
        hk.hku.hopin.data.PhotoImages.clear()
        reminderJob?.cancel()
        reminderJob = null
        activeUserId = null
        activeGoals = null
        reminders.clear()
        getSharedPreferences("active_account", MODE_PRIVATE).edit().remove("user_id").apply()
    }

    suspend fun deleteLocalAccountData(userId: String) {
        val photoPaths = if (activeUserId == userId) activeGoals?.snapshot?.value?.completions
            ?.mapNotNull { it.evidence.photoPath }.orEmpty() else emptyList()
        reminderJob?.cancelAndJoin()
        clearUser()
        withContext(Dispatchers.IO) {
            val goalFile = File(filesDir, "goals-$userId.json")
            listOf(goalFile, File(goalFile.path + ".new"), File(goalFile.path + ".bak"))
                .forEach { if (it.exists() && !it.delete()) throw java.io.IOException("Could not delete local goals") }
            val ownedPhotos = File(filesDir, "photos/$userId")
            if (ownedPhotos.exists() && !ownedPhotos.deleteRecursively()) throw java.io.IOException("Could not delete account photos")
            getSharedPreferences("cloud_import", MODE_PRIVATE).edit()
                .remove(userId).remove("${userId}_pet_progress").apply()
            val photoDirectory = File(filesDir, "photos").canonicalFile
            photoPaths.forEach { path ->
                val photo = File(path).canonicalFile
                if (photo.parentFile == photoDirectory && photo.isFile && !photo.delete()) {
                    throw java.io.IOException("Could not delete a local check-in photo")
                }
            }
        }
    }
    val reminders: GoalReminders by lazy { GoalReminders(this) }
    val photoVerifier: PhotoVerifier = WorkerPhotoVerifier(BuildConfig.VERIFICATION_URL, BuildConfig.VERIFICATION_KEY)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            auth.status.collect { status ->
                when (status) {
                    is AuthStatus.SignedIn -> goalsForUser(status.userId)
                    AuthStatus.SignedOut -> clearUser()
                    AuthStatus.Loading, AuthStatus.RestoreFailed -> Unit
                }
            }
        }
        applicationScope.launch { auth.restore() }
    }
}
