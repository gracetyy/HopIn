package hk.hku.hopin.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.activity.ComponentActivity
import hk.hku.hopin.data.LocalGoalRepository
import hk.hku.hopin.data.SnapshotStore
import hk.hku.hopin.data.SampleGoals
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.theme.HopInTheme
import androidx.lifecycle.SavedStateHandle
import java.time.Clock
import org.junit.Before
import hk.hku.hopin.R
import org.junit.Rule
import org.junit.Test

class TopLevelNavigationUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun showAccountWorkspaceFixture() {
        val clock = Clock.systemDefaultZone()
        val repository = LocalGoalRepository(object : SnapshotStore {
            private var value: GoalSnapshot? = null
            override suspend fun read() = value
            override suspend fun write(snapshot: GoalSnapshot) { value = snapshot }
        }) { SampleGoals.create(clock.instant(), clock.zone) }
        val model = MainViewModel(repository, LocationSource { error("Location is outside this navigation test") },
            object : PhotoVerifier { override suspend fun verify(goal: Goal, photoPath: String) = PhotoVerdict.UNAVAILABLE }, clock, SavedStateHandle())
        compose.setContent { HopInTheme { HopInApp(model, null, {}, {}, {}) } }
    }

    @Test fun scrolledProfileOpensRequestedHomeAndGoalsRoots() {
        try {
            compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(hasText(context.getString(R.string.goals_today), substring = true)).fetchSemanticsNodes().isNotEmpty() }
        } catch (failure: Exception) {
            throw AssertionError(compose.onRoot(useUnmergedTree = true).printToString(), failure)
        }
        compose.onNodeWithText(context.getString(R.string.goals_today), substring = true, useUnmergedTree = true).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.profile)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_account)).performScrollTo()
        compose.onNode(hasText(context.getString(R.string.home)) and hasClickAction()).performClick()
        compose.onNodeWithText(context.getString(R.string.growing_together)).assertIsDisplayed()

        compose.onNodeWithContentDescription(context.getString(R.string.profile)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_account)).performScrollTo()
        compose.onNode(hasText(context.getString(R.string.goals)) and hasClickAction()).performClick()
        compose.onNodeWithText(context.getString(R.string.plan_day)).assertIsDisplayed()
    }
}


