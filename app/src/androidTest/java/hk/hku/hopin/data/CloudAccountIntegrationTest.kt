package hk.hku.hopin.data

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.domain.*
import java.io.File
import java.time.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

/** Uses disposable accounts supplied through the task-owned emulator's shell file. */
class CloudAccountIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun credentials() = instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/hopin-cloud-test.json").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { input -> JSONArray(input.readText()) }
    }
    private fun repository(auth: AuthRepository, id: String) = CloudGoalRepository(auth, id, object : SnapshotStore {
        override suspend fun read(): GoalSnapshot? = null
        override suspend fun write(snapshot: GoalSnapshot) = Unit
    }, context.getSharedPreferences("cloud_instrumentation", 0))

    @Test fun accountRestorePhotoAndConcurrentCompletion() = runBlocking {
        val account = credentials().getJSONObject(0)
        val auth = AuthRepository(context)
        auth.signIn(account.getString("email"), account.getString("password"))
        val firstSession = (auth.status.value as AuthStatus.SignedIn).sessionId
        val id = account.getString("id")
        val first = repository(auth, id)
        val now = Instant.now()
        val date = LocalDate.now(ZoneOffset.UTC)
        first.refresh(now, date)
        val goal = Goal(title = "Android photo account test", category = GoalCategory.STUDY,
            place = Place("Test location", 22.283, 114.1371), startDate = date,
            time = LocalTime.now(ZoneOffset.UTC).withNano(0), zoneId = ZoneId.of("UTC"), requirePhoto = true)
        first.save(goal, now)
        val occurrence = first.snapshot.value.occurrences.first { it.goal.id == goal.id }
        val photo = File(context.filesDir, "cloud-instrumentation.jpg")
        photo.outputStream().use { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val evidence = CheckInEvidence(Instant.now(), LocationEvidence(22.283, 114.1371, 1f, now), photo.path)
        val second = repository(auth, id)
        second.refresh(now, date)
        val results = coroutineScope {
            listOf(async { first.complete(occurrence.id, evidence) }, async { second.complete(occurrence.id, evidence) }).awaitAll()
        }
        assertEquals(1, results.filterIsInstance<CompletionResult.Accepted>().count { !it.alreadyCompleted })
        val restored = AuthRepository(context)
        restored.restore()
        assertTrue(restored.status.value is AuthStatus.SignedIn)
        val clean = repository(restored, id)
        clean.refresh(Instant.now(), date)
        val completion = clean.snapshot.value.completions.single { it.occurrence.id == occurrence.id }
        assertEquals(1, completion.coins)
        assertTrue(completion.evidence.photoPath!!.startsWith("cloud:$id/"))
        assertTrue(restored.readPhoto(completion.evidence.photoPath!!.removePrefix("cloud:")).isNotEmpty())

        val failingClient = OkHttpClient.Builder().addInterceptor { throw java.io.IOException("Simulated offline restore") }.build()
        val offline = AuthRepository(context, failingClient)
        offline.restore()
        assertEquals(AuthStatus.RestoreFailed, offline.status.value)
        val recovered = AuthRepository(context)
        recovered.restore()
        assertTrue(recovered.status.value is AuthStatus.SignedIn)
        recovered.signOut()
        recovered.signIn(account.getString("email"), account.getString("password"))
        assertNotEquals(firstSession, (recovered.status.value as AuthStatus.SignedIn).sessionId)
        val again = repository(recovered, id)
        again.refresh(Instant.now(), date)
        assertTrue(again.snapshot.value.isCompleted(occurrence.id))
        val other = credentials().getJSONObject(1)
        recovered.signOut()
        recovered.signIn(other.getString("email"), other.getString("password"))
        val switched = repository(recovered, other.getString("id"))
        switched.refresh(Instant.now(), date)
        assertTrue(switched.snapshot.value.goals.none { it.id == goal.id })
        photo.delete()
        recovered.signOut()
    }
}
