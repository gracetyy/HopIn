package hk.hku.hopin.data

import hk.hku.hopin.domain.Goal
import hk.hku.hopin.domain.PhotoVerdict
import hk.hku.hopin.domain.PhotoVerifier
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

class WorkerPhotoVerifier(
    private val endpoint: String,
    private val accessKey: String,
) : PhotoVerifier {
    override suspend fun verify(goal: Goal, photoPath: String): PhotoVerdict = withContext(Dispatchers.IO) {
        if (endpoint.isBlank() || accessKey.isBlank()) return@withContext PhotoVerdict.UNAVAILABLE
        var connection: HttpURLConnection? = null
        try {
            val photo = File(photoPath)
            if (!photo.isFile || photo.length() == 0L) return@withContext PhotoVerdict.UNAVAILABLE
            val boundary = "HopIn-${UUID.randomUUID()}"
            val url = URL(endpoint)
            if (url.protocol !in listOf("https", "http")) return@withContext PhotoVerdict.UNAVAILABLE
            val request = url.openConnection() as HttpURLConnection
            connection = request
            request.requestMethod = "POST"
            request.connectTimeout = CONNECT_TIMEOUT_MILLIS
            request.readTimeout = READ_TIMEOUT_MILLIS
            request.instanceFollowRedirects = false
            request.doOutput = true
            request.setChunkedStreamingMode(0)
            request.setRequestProperty("X-Verification-Key", accessKey)
            request.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            val mime = if (photo.extension.equals("png", ignoreCase = true)) "image/png" else "image/jpeg"
            request.outputStream.use { output ->
                output.write(("--$boundary\r\nContent-Disposition: form-data; name=\"goal\"\r\n\r\n" +
                    goal.title + "\r\n--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"image\"; filename=\"capture.${if (mime == "image/png") "png" else "jpg"}\"\r\n" +
                    "Content-Type: $mime\r\n\r\n").toByteArray(Charsets.UTF_8))
                photo.inputStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
                output.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            currentCoroutineContext().ensureActive()
            if (request.responseCode != HttpURLConnection.HTTP_OK) return@withContext PhotoVerdict.UNAVAILABLE
            val body = request.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            currentCoroutineContext().ensureActive()
            when (JSONObject(body).optString("verdict")) {
                "accepted" -> PhotoVerdict.ACCEPTED
                "rejected" -> PhotoVerdict.REJECTED
                else -> PhotoVerdict.UNAVAILABLE
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            PhotoVerdict.UNAVAILABLE
        } catch (_: JSONException) {
            PhotoVerdict.UNAVAILABLE
        } catch (_: IllegalArgumentException) {
            PhotoVerdict.UNAVAILABLE
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 60_000
    }
}
