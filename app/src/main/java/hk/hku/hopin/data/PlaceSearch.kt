package hk.hku.hopin.data

import hk.hku.hopin.domain.Place
import java.util.Locale
import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PlaceSearchResult(val place: Place, val address: String)

/** Photon suggestions, cached for repeated queries and cancelled with their screen request. */
class PlaceSearch {
    private val client = OkHttpClient()
    private val cache = mutableMapOf<String, List<PlaceSearchResult>>()

    suspend fun search(query: String, near: Place): List<PlaceSearchResult> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        val key = "${text.lowercase(Locale.ROOT)}:${near.latitude}:${near.longitude}"
        synchronized(cache) { cache[key] }?.let { return it }
        val url = "https://photon.komoot.io/api/".toHttpUrl().newBuilder()
            .addQueryParameter("q", text)
            .addQueryParameter("lat", near.latitude.toString())
            .addQueryParameter("lon", near.longitude.toString())
            .addQueryParameter("lang", "en").build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(Request.Builder().url(url)
                .header("User-Agent", "HopIn/0.1 (HKU COMP3330 Android course project)").build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, failure: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(failure)
                }
                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            check(it.isSuccessful) { "Place search is unavailable" }
                            val features = JSONObject(it.body?.string().orEmpty()).getJSONArray("features")
                            (0 until features.length()).mapNotNull { index ->
                                val feature = features.getJSONObject(index)
                                val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
                                val properties = feature.getJSONObject("properties")
                                val address = listOf("housenumber", "street", "district", "city", "country")
                                    .map { field -> properties.optString(field).trim() }.filter { value -> value.isNotBlank() }
                                    .distinct().joinToString(", ")
                                val title = properties.optString("name").trim().ifBlank { address }
                                if (title.isBlank()) null else PlaceSearchResult(
                                    Place(title, coordinates.getDouble(1), coordinates.getDouble(0)), address)
                            }.distinctBy { place -> "${place.place.latitude},${place.place.longitude}" }
                        }
                    }
                    if (continuation.isActive) result.fold(
                        onSuccess = { places -> synchronized(cache) { cache[key] = places }; continuation.resume(places) },
                        onFailure = { continuation.resumeWithException(it) })
                }
            })
        }
    }
}
