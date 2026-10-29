package hk.hku.hopin.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import hk.hku.hopin.domain.LocationEvidence
import hk.hku.hopin.domain.LocationSource
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class CurrentLocationSource(context: Context) : LocationSource {
    private val context = context.applicationContext

    override suspend fun current(requiredAccuracyMeters: Int): LocationEvidence = coroutineScope {
        require(requiredAccuracyMeters > 0)
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) throw SecurityException("Location permission is required")
        val manager = context.getSystemService(LocationManager::class.java)
            ?: throw IOException("Location service is unavailable")
        val enabled = manager.getProviders(true)
        val providers = buildList {
            if (fine && LocationManager.GPS_PROVIDER in enabled) add(LocationManager.GPS_PROVIDER)
            if (LocationManager.NETWORK_PROVIDER in enabled) add(LocationManager.NETWORK_PROVIDER)
        }
        if (providers.isEmpty()) throw IOException("Enable device location to check in")
        val cached = providers.mapNotNull { manager.getLastKnownLocation(it) }.filter(::fresh)
            .minByOrNull(::accuracy)
        awaitLocationEvidence(cached?.let(::evidence), requiredAccuracyMeters, providers.map { provider ->
            suspend { request(manager, provider)?.takeIf(::fresh)?.let(::evidence) }
        }) ?: throw IOException("A current location could not be obtained. Try again outdoors or near a window")
    }

    private fun fresh(location: Location): Boolean {
        val age = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        return age in 0..30_000_000_000L
    }

    private fun accuracy(location: Location) = if (location.hasAccuracy() && location.accuracy.isFinite() && location.accuracy >= 0) location.accuracy else Float.POSITIVE_INFINITY

    private fun evidence(location: Location) = LocationEvidence(
        location.latitude, location.longitude,
        if (location.hasAccuracy()) location.accuracy else Float.POSITIVE_INFINITY,
        Instant.now().minusNanos((SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos).coerceAtLeast(0)),
    )

    private suspend fun request(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, cancellation, ContextCompat.getMainExecutor(context)) {
                    if (continuation.isActive) continuation.resume(it)
                }
            } catch (_: IllegalArgumentException) {
                if (continuation.isActive) continuation.resume(null)
            } catch (_: SecurityException) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
}



/** Race enabled providers and keep the best usable fix within the location response budget. */
internal suspend fun awaitLocationEvidence(
    cached: LocationEvidence?,
    requiredAccuracyMeters: Int,
    requests: List<suspend () -> LocationEvidence?>,
): LocationEvidence? = coroutineScope {
    fun accurate(fix: LocationEvidence) = fix.accuracyMeters.isFinite() &&
        fix.accuracyMeters >= 0 && fix.accuracyMeters <= requiredAccuracyMeters
    if (cached != null && accurate(cached)) return@coroutineScope cached
    val results = Channel<LocationEvidence?>(Channel.UNLIMITED)
    val jobs = requests.map { request -> launch { results.send(request()) } }
    var best = cached
    try {
        withTimeoutOrNull(3_000) {
            repeat(requests.size) {
                val fix = results.receive()
                if (fix != null && (best == null || fix.accuracyMeters < best!!.accuracyMeters)) best = fix
                if (fix != null && accurate(fix)) return@withTimeoutOrNull
            }
        }
    } finally {
        jobs.forEach { it.cancel() }
        results.close()
    }
    best
}
