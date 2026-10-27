package hk.hku.hopin.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.HopInApplication
import hk.hku.hopin.MainActivity
import hk.hku.hopin.R
import hk.hku.hopin.data.*
import hk.hku.hopin.domain.*
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Verifies the Activity's session-scoped ViewModel against a disposable cloud account. */
class CloudActivitySessionTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun sameAccountReloginShowsAnotherClientsChanges() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as HopInApplication
        val account = instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/hopin-activity-account.json").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { input -> JSONObject(input.readText()) }
        }
        app.auth.status.first { it !is AuthStatus.Loading }
        val email = account.getString("email")
        val password = account.getString("password")
        val id = account.getString("id")
        app.auth.signIn(email, password)
        val now = Instant.now()
        val goal = Goal(title = "Activity account original", category = GoalCategory.PERSONAL,
            place = Place("Test location", 0.0, 0.0), startDate = LocalDate.now(ZoneId.systemDefault()),
            time = LocalTime.now(ZoneId.systemDefault()).withNano(0), zoneId = ZoneId.systemDefault())
        val first = app.goalsForUser(id)
        first.save(goal, now)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(30_000) { compose.onAllNodes(hasText(goal.title, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            app.auth.signOut()
            compose.waitUntil(30_000) { compose.onAllNodes(hasText(app.getString(R.string.auth_login_title))).fetchSemanticsNodes().isNotEmpty() }
            val otherClient = AuthRepository(app)
            otherClient.signIn(email, password)
            val repository = CloudGoalRepository(otherClient, id, object : SnapshotStore {
                override suspend fun read(): GoalSnapshot? = null
                override suspend fun write(snapshot: GoalSnapshot) = Unit
            }, app.getSharedPreferences("cloud_activity_test", 0))
            val changed = goal.copy(title = "Activity account updated elsewhere")
            repository.save(changed, Instant.now())
            app.auth.signIn(email, password)
            compose.waitUntil(30_000) { compose.onAllNodes(hasText(changed.title, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertNotSame(first, app.goalsForUser(id))
            app.auth.deleteAccount(app::deleteLocalAccountData)
            compose.waitUntil(30_000) { compose.onAllNodes(hasText(app.getString(R.string.auth_login_title))).fetchSemanticsNodes().isNotEmpty() }
        }
    }
}
