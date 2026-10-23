package hk.hku.hopin

import android.app.Application
import hk.hku.hopin.data.*
import hk.hku.hopin.domain.GoalRepository
import hk.hku.hopin.domain.PhotoVerifier
import java.io.File
import java.time.Clock

class HopInApplication : Application() {
    val clock: Clock = Clock.systemDefaultZone()
    val goals: GoalRepository by lazy {
        LocalGoalRepository(JsonSnapshotStore(File(filesDir, "goals.json"))) {
            SampleGoals.create(clock.instant(), clock.zone)
        }
    }
    val photoVerifier: PhotoVerifier = WorkerPhotoVerifier(BuildConfig.VERIFICATION_URL, BuildConfig.VERIFICATION_KEY)
}
