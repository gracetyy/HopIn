package hk.hku.hopin.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.ui.theme.HopInTheme
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GoalScheduleUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun scheduleFieldOpensTimeAndWindowControls() {
        compose.setContent { HopInTheme {
            GoalEditorScreen(null, MainState(loading = false), {}, {}, {}, { it() },
                { error("Location is selected separately") }, {})
        } }
        compose.onNodeWithText(context.getString(R.string.editor_schedule)).performScrollTo().performClick()
        compose.onNodeWithTag("schedule-time-input").assertIsDisplayed()
        compose.onNodeWithTag("window-summary").assertExists()
        compose.onNodeWithTag("window-before-selector").assertExists()
        compose.onNodeWithTag("window-before-minutes").assertDoesNotExist()
        compose.onNodeWithTag("window-after-selector").assertExists()
    }

    @Test fun durationControlsUpdateWindowAndKeepBothSidesIndependent() {
        var before by mutableStateOf("15")
        var after by mutableStateOf("30")
        compose.setContent { HopInTheme {
            Surface {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GoalScheduleEditor(LocalDate.of(2026, 10, 28), LocalTime.NOON, before, after,
                        {}, { before = it }, { after = it })
                }
            }
        } }
        val original = compose.onNodeWithTag("window-summary").fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString()
        compose.onNodeWithTag("window-before-selector").performScrollTo().performClick()
        compose.onNodeWithTag("window-before-30").performClick()
        compose.onNodeWithTag("window-before-selector").assertTextContains(context.getString(R.string.schedule_minutes, 30))
        compose.runOnIdle { assertEquals("30", before); assertEquals("30", after) }
        val changed = compose.onNodeWithTag("window-summary").fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString()
        assertNotEquals(original, changed)
        compose.onNodeWithTag("window-after-selector").performScrollTo().performClick()
        compose.onNodeWithTag("window-after-custom").performClick()
        compose.onNodeWithTag("window-after-minutes").performTextReplacement("125")
        compose.runOnIdle { assertEquals("30", before); assertEquals("125", after) }
    }

    @Test fun crossDayWindowIncludesBothDates() {
        compose.setContent { HopInTheme {
            GoalScheduleEditor(LocalDate.of(2026, 10, 28), LocalTime.MIDNIGHT, "30", "1500", {}, {}, {})
        } }
        val summary = compose.onNodeWithTag("window-summary").fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString()
        assertTrue(summary.contains("27"))
        assertTrue(summary.contains("29"))
        compose.onNodeWithTag("window-after-minutes").assertExists()
    }

    @Test fun cancellingChangedScheduleOffersDiscardAndRestoresWindow() {
        compose.setContent { HopInTheme {
            GoalEditorScreen(null, MainState(loading = false), {}, {}, {}, { it() },
                { error("Location is selected separately") }, {})
        } }
        compose.onNodeWithText(context.getString(R.string.editor_schedule)).performScrollTo().performClick()
        compose.onNodeWithTag("window-before-selector").performScrollTo().performClick()
        compose.onNodeWithTag("window-before-15").performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.editor_discard_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.editor_discard)).performClick()
        compose.onNodeWithText(context.getString(R.string.editor_schedule)).performScrollTo().performClick()
        compose.onNodeWithTag("window-before-selector").performScrollTo().assertTextContains(context.getString(R.string.schedule_minutes, 30))
    }

    @Test fun categoryDraftRemainsSelectedWhenAnotherSelectionIsDiscarded() {
        compose.setContent { HopInTheme {
            GoalEditorScreen(null, MainState(loading = false), {}, {}, {}, { it() },
                { error("Location is selected separately") }, {})
        } }
        compose.onNodeWithText(context.getString(R.string.category)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_add_category)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_name)).performTextInput("Reading")
        compose.onNodeWithText(context.getString(R.string.editor_done)).performClick()
        compose.onNodeWithText("Reading").assertExists()
        compose.onNodeWithText(context.getString(R.string.category)).performClick()
        compose.onNodeWithText(context.getString(R.string.fitness)).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.editor_discard)).performClick()
        compose.onNodeWithText("Reading").assertExists()
    }

    @Test fun leavingChangedGoalOffersKeepEditing() {
        var exits = 0
        compose.setContent { HopInTheme {
            GoalEditorScreen(null, MainState(loading = false), { exits++ }, {}, {}, { it() },
                { error("Location is selected separately") }, {})
        } }
        compose.onNodeWithContentDescription(context.getString(R.string.goal_name)).performTextInput("Read")
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.onNodeWithText(context.getString(R.string.editor_keep_editing)).performClick()
        compose.runOnIdle { assertEquals(0, exits) }
        compose.onNodeWithText("Read").assertExists()
    }

    @Test fun popupSurfaceRolesAreWhite() {
        var surfaces = emptyList<Color>()
        compose.setContent { HopInTheme {
            val colors = MaterialTheme.colorScheme
            SideEffect { surfaces = listOf(colors.surface, colors.surfaceContainerLowest,
                colors.surfaceContainerLow, colors.surfaceContainer, colors.surfaceContainerHigh,
                colors.surfaceContainerHighest, colors.surfaceBright, colors.surfaceDim) }
        } }
        compose.runOnIdle { assertTrue(surfaces.isNotEmpty()); assertTrue(surfaces.all { it == Color.White }) }
    }
}
