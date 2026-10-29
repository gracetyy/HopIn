package hk.hku.hopin.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.theme.HopInTheme
import java.time.*
import org.junit.Rule
import org.junit.Test

class CheckInWindowUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val goal = Goal(id = "photo-window", title = "Photo goal", category = GoalCategory.STUDY,
        place = Place("Library", 0.0, 0.0), startDate = LocalDate.of(2026, 10, 24), time = LocalTime.NOON,
        zoneId = ZoneOffset.UTC, minutesBefore = 0, minutesAfter = 1, requirePhoto = true)
    private val occurrence = goal.occurrence(goal.startDate)
    private val capturedAt = occurrence.closesAt.minusSeconds(1)
    private val evidence = CheckInEvidence(capturedAt, LocationEvidence(0.0, 0.0, 1f, capturedAt), "window-photo.jpg")

    private fun show(phase: CheckInPhase, photo: Boolean = true) {
        val snapshot = GoalSnapshot(goals = listOf(goal), occurrences = listOf(occurrence))
        compose.setContent {
            HopInTheme {
                CheckInScreen(occurrence, MainState(snapshot, occurrence.closesAt.plusSeconds(1), loading = false),
                    CheckInState(occurrence.id, phase, if (photo) evidence else null), {}, {}, {}, {}, {}, {}, {}, {})
            }
        }
    }

    @Test fun capturedPhotoCanSubmitAfterWindowCloses() {
        show(CheckInPhase.READY)
        compose.onNodeWithText(context.getString(R.string.retry_photo_check_in)).assertIsEnabled()
        compose.onNodeWithText(context.getString(R.string.issue_closed)).assertDoesNotExist()
    }

    @Test fun verificationKeepsCancelAvailableAfterWindowCloses() {
        show(CheckInPhase.VERIFYING)
        compose.onNodeWithText(context.getString(R.string.cancel)).assertIsEnabled()
        compose.onNodeWithText(context.getString(R.string.view_history)).assertDoesNotExist()
    }

    @Test fun closedWindowWithNoPhotoShowsHistory() {
        show(CheckInPhase.IDLE, photo = false)
        compose.onNodeWithText(context.getString(R.string.view_history)).assertIsEnabled()
        compose.onNodeWithText(context.getString(R.string.checkin_action)).assertDoesNotExist()
    }
}

