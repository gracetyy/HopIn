package hk.hku.hopin.data

import hk.hku.hopin.domain.Place
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Explicit user searches against Photon's public OpenStreetMap geocoder. */
data class PlaceSearchResult(val place: Place, val address: String)

class PlaceSearch {
    private val cache = mutableMapOf<String, List<PlaceSearchResult>>()
    suspend fun search(query: String, near: Place): List<PlaceSearchResult> = withContext(Dispatchers.IO) {
        val key = "${query.trim()}:${near.latitude}:${near.longitude}"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val connection = URI("https://photon.komoot.io/api/?q=$encoded&lat=${near.latitude}&lon=${near.longitude}&lang=en").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000; connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", "HopIn/0.1 (HKU COMP3330 Android course project)")
            check(connection.responseCode == 200) { "Place search is unavailable" }
            val features = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getJSONArray("features")
            val results = (0 until features.length()).mapNotNull { index ->
                val feature = features.getJSONObject(index)
                val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
                val properties = feature.getJSONObject("properties")
                val address = listOf("housenumber", "street", "district", "city", "country")
                    .map { properties.optString(it).trim() }.filter { it.isNotBlank() }.distinct().joinToString(", ")
                val title = properties.optString("name").trim().ifBlank { address }
                if (title.isBlank()) null else PlaceSearchResult(Place(title, coordinates.getDouble(1), coordinates.getDouble(0)), address)
            }.distinctBy { "${it.place.latitude},${it.place.longitude}" }
            synchronized(cache) { cache[key] = results }
            results
        } finally { connection.disconnect() }
    }
}
