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

class HopInApplication : Application() {
    val clock: Clock = Clock.systemDefaultZone()
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val goals: GoalRepository by lazy {
        LocalGoalRepository(JsonSnapshotStore(File(filesDir, "goals.json"))) {
            SampleGoals.create(clock.instant(), clock.zone)
        }
    }
    val reminders: GoalReminders by lazy { GoalReminders(this) }
    val photoVerifier: PhotoVerifier = WorkerPhotoVerifier(BuildConfig.VERIFICATION_URL, BuildConfig.VERIFICATION_KEY)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            goals.refresh(clock.instant(), clock.instant().atZone(clock.zone).toLocalDate())
            goals.snapshot.collect { reminders.sync(it) }
        }
    }
}
