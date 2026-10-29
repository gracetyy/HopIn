package hk.hku.hopin.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.theme.HopInTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeCheckInActionUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 10, 28)
    private val now = day.atTime(12, 0).atZone(zone).toInstant()
    private fun goal(time: LocalTime) = Goal(id = "photo-visit", title = "Library photo visit",
        category = GoalCategory.STUDY, place = Place("Library", 22.283, 114.1371),
        startDate = day, time = time, zoneId = zone, requirePhoto = true)

    @Test fun availablePhotoActionStartsCheckInOnce() {
        val occurrence = goal(LocalTime.NOON).occurrence(day)
        var starts = 0
        var opens = 0
        compose.setContent { HopInTheme {
            HomeScreen(MainState(GoalSnapshot(goals = listOf(occurrence.goal), occurrences = listOf(occurrence)),
                now, loading = false, hasLoaded = true), onGoal = { opens++ }, onAdd = {}, onWorkspace = {},
                onStartCheckIn = { assertEquals(occurrence.id, it.id); starts++ })
        } }
        compose.onNodeWithText(context.getString(R.string.take_photo_check_in)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, starts); assertEquals(0, opens) }
    }

    @Test fun upcomingPhotoActionOpensGoalDetails() {
        val occurrence = goal(LocalTime.of(14, 0)).occurrence(day)
        var starts = 0
        var opens = 0
        compose.setContent { HopInTheme {
            HomeScreen(MainState(GoalSnapshot(goals = listOf(occurrence.goal), occurrences = listOf(occurrence)),
                now, loading = false, hasLoaded = true), onGoal = { assertEquals(occurrence.id, it.id); opens++ },
                onAdd = {}, onWorkspace = {}, onStartCheckIn = { starts++ })
        } }
        compose.onNodeWithText(context.getString(R.string.view_goal)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opens); assertEquals(0, starts) }
    }
}
