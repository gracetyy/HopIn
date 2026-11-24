package hk.hku.hopin.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import hk.hku.hopin.domain.LocationEvidence
import hk.hku.hopin.domain.LocationSource
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.comparisons.compareBy
import kotlin.coroutines.resume

internal const val LOCATION_RESPONSE_BUDGET_MS = 20_000L
internal const val PREFERRED_FIX_AGE_MILLIS = 30_000L
internal const val FALLBACK_FIX_AGE_MILLIS = 5 * 60_000L

/** Elapsed-realtime age when the fix has one. Otherwise the wall-clock age. */
internal fun locationAgeMillis(nowElapsedNanos: Long, fixElapsedNanos: Long, nowWallMillis: Long, fixWallMillis: Long): Long? {
    if (fixElapsedNanos > 0L) {
        val ageNanos = nowElapsedNanos - fixElapsedNanos
        if (ageNanos < 0L) return null
        return ageNanos / 1_000_000L
    }
    if (fixWallMillis <= 0L) return null
    val ageMillis = nowWallMillis - fixWallMillis
    if (ageMillis < 0L) return null
    return ageMillis
}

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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in enabled) add(LocationManager.FUSED_PROVIDER)
            if (fine && LocationManager.GPS_PROVIDER in enabled) add(LocationManager.GPS_PROVIDER)
            if (LocationManager.NETWORK_PROVIDER in enabled) add(LocationManager.NETWORK_PROVIDER)
        }
        if (providers.isEmpty()) throw IOException("Enable device location to check in")
        val lastKnown = providers.mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            }
        }
        val cached = lastKnown.filter(::fresh).minByOrNull(::accuracy)
        val fallback = lastKnown.filter(::recent).minWithOrNull(compareBy<Location>({ ageMillis(it) ?: Long.MAX_VALUE }, ::accuracy))
        awaitLocationEvidence(cached?.let(::evidence), requiredAccuracyMeters, providers.map { provider ->
            suspend { request(manager, provider)?.takeIf(::fresh)?.let(::evidence) }
        }) ?: fallback?.let(::evidence)
            ?: throw IOException("A current location could not be obtained. Try again outdoors or near a window")
    }

    private fun ageMillis(location: Location) = locationAgeMillis(
        SystemClock.elapsedRealtimeNanos(), location.elapsedRealtimeNanos, System.currentTimeMillis(), location.time,
    )

    private fun fresh(location: Location) = ageMillis(location)?.let { it <= PREFERRED_FIX_AGE_MILLIS } == true

    private fun recent(location: Location) = ageMillis(location)?.let { it <= FALLBACK_FIX_AGE_MILLIS } == true

    private fun accuracy(location: Location) = if (location.hasAccuracy() && location.accuracy.isFinite() && location.accuracy >= 0) location.accuracy else Float.POSITIVE_INFINITY

    private fun evidence(location: Location) = LocationEvidence(
        location.latitude, location.longitude, accuracy(location), Instant.now().minusMillis(ageMillis(location) ?: 0L),
    )

    private suspend fun request(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val listener = object : LocationListenerCompat {
                override fun onLocationChanged(location: Location) {
                    if (!fresh(location)) return
                    runCatching { LocationManagerCompat.removeUpdates(manager, this) }
                    if (continuation.isActive) continuation.resume(location)
                }
            }
            continuation.invokeOnCancellation { runCatching { LocationManagerCompat.removeUpdates(manager, listener) } }
            try {
                LocationManagerCompat.requestLocationUpdates(
                    manager, provider,
                    LocationRequestCompat.Builder(0L)
                        .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
                        .setDurationMillis(LOCATION_RESPONSE_BUDGET_MS)
                        .build(),
                    ContextCompat.getMainExecutor(context), listener,
                )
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
        withTimeoutOrNull(LOCATION_RESPONSE_BUDGET_MS) {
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
