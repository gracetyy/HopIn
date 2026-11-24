package hk.hku.hopin.platform

import hk.hku.hopin.domain.LocationEvidence
import java.time.Instant
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CurrentLocationDeadlineTest {
    private fun fix(accuracy: Float) = LocationEvidence(22.283, 114.1371, accuracy, Instant.EPOCH)

    @Test fun unavailableProvidersFinishAtBudgetAndCancelRequests() = runTest {
        var cancelled = false
        val result = awaitLocationEvidence(null, 50, listOf(suspend {
            try { awaitCancellation() } finally { cancelled = true }
        }))
        assertNull(result)
        assertEquals(20_000L, LOCATION_RESPONSE_BUDGET_MS)
        assertEquals(LOCATION_RESPONSE_BUDGET_MS, currentTime)
        assertTrue(cancelled)
    }

    @Test fun slowFixArrivesBeforeBudget() = runTest {
        val precise = fix(12f)
        val result = awaitLocationEvidence(null, 50, listOf(suspend { delay(4_000); precise }))
        assertEquals(precise, result)
        assertEquals(4_000L, currentTime)
    }

    @Test fun elapsedRealtimeAgeWins() {
        assertEquals(30_000L, locationAgeMillis(50_000_000_000L, 20_000_000_000L, 0L, 0L))
    }

    @Test fun missingElapsedRealtimeUsesWallClock() {
        assertEquals(4_000L, locationAgeMillis(60_000_000_000L, 0L, 1_700_000_000_000L, 1_700_000_000_000L - 4_000L))
    }

    @Test fun futureFixIsRejected() {
        assertNull(locationAgeMillis(1_000L, 2_000L, 5_000L, 9_000L))
        assertNull(locationAgeMillis(1_000L, 0L, 5_000L, 9_000L))
    }

    @Test fun accurateProviderWinsAndCancelsSlowerProvider() = runTest {
        var cancelled = false
        val precise = fix(10f)
        val result = awaitLocationEvidence(null, 50, listOf(
            suspend { delay(250); precise },
            suspend { try { awaitCancellation() } finally { cancelled = true } },
        ))
        assertEquals(precise, result)
        assertEquals(250L, currentTime)
        assertTrue(cancelled)
    }

    @Test fun bestAvailableFixSurvivesDeadline() = runTest {
        val cached = fix(200f)
        val improved = fix(75f)
        val result = awaitLocationEvidence(cached, 50, listOf(
            suspend { delay(100); improved },
            suspend { awaitCancellation() },
        ))
        assertEquals(improved, result)
        assertEquals(LOCATION_RESPONSE_BUDGET_MS, currentTime)
    }

    @Test fun accurateCachedFixReturnsImmediately() = runTest {
        val cached = fix(20f)
        var requested = false
        assertEquals(cached, awaitLocationEvidence(cached, 50, listOf(suspend { requested = true; null })))
        assertEquals(0L, currentTime)
        assertFalse(requested)
    }
}
