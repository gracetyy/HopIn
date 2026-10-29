package hk.hku.hopin.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.data.LocalGoalRepository
import hk.hku.hopin.data.SnapshotStore
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.theme.HopInTheme
import java.time.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UXFlowsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = Instant.parse("2026-10-28T08:00:00Z")
    private fun text(id: Int) = context.getString(id)
    private fun goal(id: String, day: Int) = Goal(id = id, title = id,
        category = GoalCategory.STUDY, place = Place("Library", 22.283, 114.137),
        startDate = LocalDate.of(2026, 10, day), time = LocalTime.NOON, zoneId = ZoneOffset.UTC)

    @Test fun accountActionsBelongToAccountManagement() {
        var signedOut = false
        compose.setContent { HopInTheme {
            ProfileScreen(GoalSnapshot(), now, {}, {}, {}, {}, {}, "grace", {}, { signedOut = true }, {})
        } }
        compose.onNodeWithText(text(R.string.auth_sign_out)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.auth_delete_account)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.catalog_account)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.catalog_account_info)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.auth_delete_account)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.auth_sign_out)).performClick()
        compose.onAllNodesWithText(text(R.string.auth_sign_out)).onLast().performClick()
        compose.runOnIdle { assertEquals(true, signedOut) }
    }

    @Test fun languageRowsSelectTheWholeOption() {
        var chosen = ""
        compose.setContent { HopInTheme {
            var selected by remember { mutableStateOf("") }
            LanguageSettingsContent(selected) { selected = it; chosen = it }
        } }
        compose.onNode(hasText(text(R.string.system_language)) and isSelectable()).assertIsSelected()
        compose.onNodeWithText(text(R.string.traditional_chinese)).performClick()
        compose.onNode(hasText(text(R.string.traditional_chinese)) and isSelectable()).assertIsSelected()
        compose.onNode(hasText(text(R.string.system_language)) and isSelectable()).assertIsNotSelected()
        compose.runOnIdle { assertEquals("zh-Hant", chosen) }
    }

    @Test fun historyFiltersRecordedAndMissedOccurrences() {
        val verified = goal("Verified library visit", 26).occurrence(LocalDate.of(2026, 10, 26))
        val missed = goal("Missed library visit", 27).occurrence(LocalDate.of(2026, 10, 27))
        val snapshot = GoalSnapshot(occurrences = listOf(missed), completions = listOf(
            Completion(verified, CheckInEvidence(verified.scheduledAt, null))))
        compose.setContent { HopInTheme { HistoryScreen(MainState(snapshot, now, loading = false)) {} } }
        compose.onNodeWithText(verified.goal.title).assertIsDisplayed()
        compose.onNodeWithText(missed.goal.title).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.verified)).performClick()
        compose.onNodeWithText(verified.goal.title).assertIsDisplayed()
        compose.onNodeWithText(missed.goal.title).assertDoesNotExist()
        compose.onNode(hasText(text(R.string.missed)) and hasClickAction()).performClick()
        compose.onNodeWithText(missed.goal.title).assertIsDisplayed()
        compose.onNodeWithText(verified.goal.title).assertDoesNotExist()
    }

    @Test fun completedOccurrenceActionsOfferItsMap() {
        val occurrence = goal("Completed library visit", 26).occurrence(LocalDate.of(2026, 10, 26))
        val snapshot = GoalSnapshot(occurrences = listOf(occurrence), completions = listOf(
            Completion(occurrence, CheckInEvidence(occurrence.scheduledAt, null))))
        compose.setContent { HopInTheme {
            CheckInScreen(occurrence, MainState(snapshot, now, loading = false), CheckInState(occurrence.id),
                {}, {}, {}, {}, {}, {}, {}, {})
        } }
        compose.onNodeWithContentDescription(text(R.string.checkin_visual_actions)).performClick()
        compose.onNodeWithText(text(R.string.open_map)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.edit_goal)).assertDoesNotExist()
    }

    @Test fun editorDraftSurvivesDiscardingCategoryChanges() {
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val repository = LocalGoalRepository(object : SnapshotStore {
            private var snapshot: GoalSnapshot? = GoalSnapshot()
            override suspend fun read() = snapshot
            override suspend fun write(snapshot: GoalSnapshot) { this.snapshot = snapshot }
        }) { GoalSnapshot() }
        val model = MainViewModel(repository, LocationSource { error("Location is outside this navigation fixture") },
            object : PhotoVerifier { override suspend fun verify(goal: Goal, photoPath: String) = PhotoVerdict.UNAVAILABLE },
            clock, SavedStateHandle())
        compose.setContent { HopInTheme { HopInApp(model, null, {}, {}, {}) } }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text(R.string.goals)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(text(R.string.goals)) and hasClickAction()).performClick()
        compose.onNodeWithContentDescription(text(R.string.new_goal)).performClick()
        compose.onNodeWithContentDescription(text(R.string.goal_name)).performTextInput("Read chapter three")
        compose.onNodeWithText(text(R.string.category)).performClick()
        compose.onNodeWithText(text(R.string.catalog_add_category)).performClick()
        compose.onNodeWithText(text(R.string.catalog_name)).performTextInput("Reading")
        compose.onNodeWithText(text(R.string.catalog_cancel)).performClick()
        compose.onNodeWithText(text(R.string.editor_keep_editing)).performClick()
        compose.onNodeWithText("Reading").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.catalog_cancel)).performClick()
        compose.onNodeWithText(text(R.string.editor_discard)).performClick()
        compose.onNodeWithContentDescription(text(R.string.goal_name)).assertTextContains("Read chapter three")
    }
}
