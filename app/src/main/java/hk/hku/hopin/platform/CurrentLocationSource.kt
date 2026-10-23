package hk.hku.hopin.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import hk.hku.hopin.domain.LocationEvidence
import hk.hku.hopin.domain.LocationSource
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

class CurrentLocationSource(context: Context) : LocationSource {
    private val context = context.applicationContext

    /** Caller requests foreground location permission before starting this operation. */
    override suspend fun current(): LocationEvidence {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) throw SecurityException("Location permission is required")
        val manager = context.getSystemService(LocationManager::class.java)
            ?: throw IOException("Location service is unavailable")
        val enabled = manager.getProviders(true)
        val providers = buildList {
            if (fine && LocationManager.GPS_PROVIDER in enabled) add(LocationManager.GPS_PROVIDER)
            if (LocationManager.NETWORK_PROVIDER in enabled) add(LocationManager.NETWORK_PROVIDER)
        }
        if (providers.isEmpty()) throw IOException("Enable device location to check in")
        for (provider in providers) {
            val evidence = request(manager, provider)
            if (evidence != null) return evidence
        }
        throw IOException("A current location could not be obtained. Try again outdoors or near a window")
    }

    private suspend fun request(manager: LocationManager, provider: String): LocationEvidence? =
        suspendCancellableCoroutine { continuation ->
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager, provider, cancellation, ContextCompat.getMainExecutor(context),
                ) { location ->
                    if (continuation.isActive) continuation.resume(location?.let {
                        LocationEvidence(
                            latitude = it.latitude,
                            longitude = it.longitude,
                            accuracyMeters = if (it.hasAccuracy()) it.accuracy else Float.POSITIVE_INFINITY,
                            measuredAt = Instant.ofEpochMilli(it.time),
                        )
                    })
                }
            } catch (error: SecurityException) {
                if (continuation.isActive) continuation.resumeWithException(error)
            } catch (error: IllegalArgumentException) {
                if (continuation.isActive) continuation.resumeWithException(
                    IOException("Location provider is unavailable", error),
                )
            }
        }
}
