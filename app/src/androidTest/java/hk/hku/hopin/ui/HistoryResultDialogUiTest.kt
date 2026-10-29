package hk.hku.hopin.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.dateLabel
import hk.hku.hopin.ui.components.timeLabel
import hk.hku.hopin.ui.theme.HopInTheme
import java.io.File
import java.time.*
import org.junit.Rule
import org.junit.Test

class HistoryResultDialogUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = Instant.parse("2026-10-28T08:00:00Z")
    private fun text(id: Int) = context.getString(id)
    private fun occurrence() = Goal(id = "library", title = "Read at the library",
        category = GoalCategory.STUDY, place = Place("Main Library", 22.283, 114.137),
        startDate = LocalDate.of(2026, 10, 26), time = LocalTime.NOON,
        zoneId = ZoneOffset.UTC, requirePhoto = true).occurrence(LocalDate.of(2026, 10, 26))

    @Test fun completedPhotoResultShowsDetailsAndClosesFromCloseButton() {
        val occurrence = occurrence()
        val photo = File.createTempFile("history-result-", ".jpg", context.cacheDir)
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        var expectedDate = ""
        try {
            val snapshot = GoalSnapshot(completions = listOf(Completion(occurrence,
                CheckInEvidence(occurrence.scheduledAt, null, photoPath = photo.path))))
            compose.setContent { HopInTheme {
                var open by remember { mutableStateOf(true) }
                expectedDate = dateLabel(occurrence.date) + " · " + timeLabel(occurrence.scheduledAt, occurrence.goal.zoneId)
                if (open) HistoryResultDialog(occurrence, MainState(snapshot, now, loading = false)) { open = false }
            } }
            compose.onNodeWithText(text(R.string.checkin_visual_result)).assertIsDisplayed()
            compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(text(R.string.photo_ready)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription(text(R.string.photo_ready)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.success_title)).assertIsDisplayed()
            compose.onNodeWithText(occurrence.goal.title).assertIsDisplayed()
            compose.onNodeWithText(expectedDate).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Main Library").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(text(R.string.photo_required)).assertIsDisplayed()
            compose.onNodeWithContentDescription(text(R.string.checkin_visual_actions)).assertDoesNotExist()
            compose.onNodeWithContentDescription(text(R.string.close)).performScrollTo().performClick()
            compose.onNodeWithText(text(R.string.checkin_visual_result)).assertDoesNotExist()
        } finally { photo.delete() }
    }

    @Test fun missedResultShowsClosedWindowAndClosesFromBack() {
        val occurrence = occurrence()
        compose.setContent { HopInTheme {
            var open by remember { mutableStateOf(true) }
            if (open) HistoryResultDialog(occurrence, MainState(GoalSnapshot(occurrences = listOf(occurrence)), now, loading = false)) { open = false }
        } }
        compose.onNodeWithText(text(R.string.issue_closed)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.success_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.success_description)).assertDoesNotExist()
        compose.onNodeWithText("Main Library").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.checkin_visual_actions)).assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text(R.string.checkin_visual_result)).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText(text(R.string.checkin_visual_result)).assertDoesNotExist()
    }
}
