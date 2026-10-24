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
import hk.hku.hopin.MainActivity
import hk.hku.hopin.R
import org.junit.Rule
import org.junit.Test

class TopLevelNavigationUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun scrolledProfileOpensRequestedHomeAndGoalsRoots() {
        try {
            compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(hasText(context.getString(R.string.goals_today), substring = true)).fetchSemanticsNodes().isNotEmpty() }
        } catch (failure: Exception) {
            throw AssertionError(compose.onRoot(useUnmergedTree = true).printToString(), failure)
        }
        compose.onNodeWithText(context.getString(R.string.goals_today), substring = true, useUnmergedTree = true).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.profile)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_local)).performScrollTo()
        compose.onNode(hasText(context.getString(R.string.home)) and hasClickAction()).performClick()
        compose.onNodeWithText(context.getString(R.string.growing_together)).assertIsDisplayed()

        compose.onNodeWithContentDescription(context.getString(R.string.profile)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_local)).performScrollTo()
        compose.onNode(hasText(context.getString(R.string.goals)) and hasClickAction()).performClick()
        compose.onNodeWithText(context.getString(R.string.plan_day)).assertIsDisplayed()
    }
}


