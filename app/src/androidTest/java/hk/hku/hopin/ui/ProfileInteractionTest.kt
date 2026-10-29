package hk.hku.hopin.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.ui.theme.HopInTheme
import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProfileInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = context.getString(id)

    @Test fun editedUsernameCanBeKeptOrDiscarded() {
        compose.setContent { HopInTheme {
            ProfileScreen(GoalSnapshot(), Instant.now(), {}, {}, {}, {}, {}, "grace", {}, {}, {})
        } }
        compose.onNodeWithText("grace").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("grace_hku")
        compose.onNodeWithText(text(R.string.catalog_cancel)).performClick()
        compose.onNodeWithText(text(R.string.profile_keep_editing)).performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("grace_hku")
        compose.onNodeWithText(text(R.string.catalog_cancel)).performClick()
        compose.onNodeWithText(text(R.string.profile_discard)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("grace").assertIsDisplayed()
    }

    @Test fun signOutRequiresConfirmation() {
        var signedOut = false
        compose.setContent { HopInTheme {
            ProfileScreen(GoalSnapshot(), Instant.now(), {}, {}, {}, {}, {}, "grace", {}, { signedOut = true }, {})
        } }
        compose.onNodeWithText(text(R.string.catalog_account)).performScrollTo().performClick()
        compose.onNode(hasText("grace") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.auth_sign_out)).performClick()
        compose.runOnIdle { assertFalse(signedOut) }
        compose.onNodeWithText(text(R.string.catalog_cancel)).performClick()
        compose.runOnIdle { assertFalse(signedOut) }
        compose.onNodeWithText(text(R.string.auth_sign_out)).performClick()
        compose.onAllNodesWithText(text(R.string.auth_sign_out)).onLast().performClick()
        compose.runOnIdle { assertTrue(signedOut) }
    }
}
