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

    @Test fun unavailableProvidersFinishInThreeSecondsAndCancelRequests() = runTest {
        var cancelled = false
        val result = awaitLocationEvidence(null, 50, listOf(suspend {
            try { awaitCancellation() } finally { cancelled = true }
        }))
        assertNull(result)
        assertEquals(3_000L, currentTime)
        assertTrue(cancelled)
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
        assertEquals(3_000L, currentTime)
    }

    @Test fun accurateCachedFixReturnsImmediately() = runTest {
        val cached = fix(20f)
        var requested = false
        assertEquals(cached, awaitLocationEvidence(cached, 50, listOf(suspend { requested = true; null })))
        assertEquals(0L, currentTime)
        assertFalse(requested)
    }
}
