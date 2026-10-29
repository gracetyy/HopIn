package hk.hku.hopin.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.platform.PhotoFiles
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class AuthAvatarCacheTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun avatarUploadRestoreAndPrivatePhotoCache() = runBlocking {
        val owner = UUID.randomUUID().toString()
        var avatarPath: String? = null
        var uploaded: ByteArray? = null
        var metadataUpdates = 0
        var downloads = 0
        var refreshes = 0
        var removedObjects = 0
        fun user() = JSONObject().put("id", owner).put("user_metadata", JSONObject().apply {
            avatarPath?.let { put("avatar_path", it); put("avatar_bucket", "avatars") }
        })
        fun token() = JSONObject().put("access_token", "fixture-access-token")
            .put("refresh_token", "fixture-refresh-token")
            .put("expires_at", System.currentTimeMillis() / 1000 + 3600).put("user", user())
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            var mediaType = "application/json"
            val responseBytes = when {
                path == "/auth/v1/token" -> {
                    if (request.url.queryParameter("grant_type") == "refresh_token") refreshes++
                    token().toString().toByteArray()
                }
                path == "/rest/v1/profiles" -> "[{\"username\":\"grace\"}]".toByteArray()
                path.startsWith("/storage/v1/object/avatars/") && request.method == "POST" -> {
                    assertEquals("Bearer fixture-access-token", request.header("Authorization"))
                    assertEquals("image/jpeg", request.body?.contentType().toString())
                    avatarPath = path.removePrefix("/storage/v1/object/avatars/")
                    assertTrue(avatarPath!!.startsWith("$owner/"))
                    val buffer = Buffer()
                    request.body!!.writeTo(buffer)
                    uploaded = buffer.readByteArray()
                    assertTrue(uploaded!!.size > 2)
                    assertEquals(0xFF, uploaded!![0].toInt() and 0xFF)
                    assertEquals(0xD8, uploaded!![1].toInt() and 0xFF)
                    val decoded = BitmapFactory.decodeByteArray(uploaded, 0, uploaded!!.size)
                    assertEquals(256, decoded.width)
                    assertEquals(256, decoded.height)
                    decoded.recycle()
                    "{}".toByteArray()
                }
                path == "/auth/v1/user" && request.method == "PUT" -> {
                    val buffer = Buffer()
                    request.body!!.writeTo(buffer)
                    val body = JSONObject(buffer.readUtf8())
                    val data = body.getJSONObject("data")
                    if (data.isNull("avatar_path")) {
                        assertTrue(data.isNull("avatar_bucket"))
                        avatarPath = null
                    } else {
                        assertEquals("avatars", data.getString("avatar_bucket"))
                        assertEquals(avatarPath, data.getString("avatar_path"))
                    }
                    metadataUpdates++
                    user().toString().toByteArray()
                }
                path == "/auth/v1/user" -> user().toString().toByteArray()
                path == "/storage/v1/object/avatars" && request.method == "DELETE" -> {
                    val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                    assertEquals(avatarPath, JSONObject(body).getJSONArray("prefixes").getString(0))
                    removedObjects++
                    "[]".toByteArray()
                }
                path.startsWith("/storage/v1/object/authenticated/avatars/") -> {
                    assertEquals("Bearer fixture-access-token", request.header("Authorization"))
                    assertEquals(avatarPath, path.removePrefix("/storage/v1/object/authenticated/avatars/"))
                    downloads++
                    mediaType = "image/jpeg"
                    checkNotNull(uploaded)
                }
                path == "/auth/v1/logout" -> "{}".toByteArray()
                else -> error("Unexpected fixture request: ${request.method} $path")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(responseBytes.toResponseBody(mediaType.toMediaType())).build()
        }.build()
        val auth = AuthRepository(context, client)
        var restored: AuthRepository? = null
        val photo = File(context.filesDir, "photos/$owner/${UUID.randomUUID()}.jpg")
        try {
            auth.signIn("grace@example.test", "fixture-password")
            assertEquals(owner, (auth.status.value as AuthStatus.SignedIn).userId)
            photo.parentFile!!.mkdirs()
            val bitmap = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888)
            photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", photo)
            assertEquals(photo.canonicalPath, PhotoFiles.localPath(context, uri))
            auth.updateAvatar(uri.toString())
            assertEquals(1, metadataUpdates)
            assertEquals("avatar:$avatarPath", auth.avatar.value)

            val active = AuthRepository(context, client)
            restored = active
            active.restore()
            assertEquals(1, refreshes)
            assertEquals(owner, (active.status.value as AuthStatus.SignedIn).userId)
            assertEquals("avatar:$avatarPath", active.avatar.value)
            active.refreshUsername()
            assertEquals("avatar:$avatarPath", active.avatar.value)
            val storedPath = checkNotNull(avatarPath)
            assertArrayEquals(uploaded, active.readAvatar(storedPath))
            assertEquals(0, downloads)
            File(context.cacheDir, "account-avatars/$storedPath").delete()
            assertArrayEquals(uploaded, active.readAvatar(storedPath))
            assertArrayEquals(uploaded, active.readAvatar(storedPath))
            assertEquals(1, downloads)
            active.deleteAvatar()
            assertEquals(1, removedObjects)
            assertEquals(2, metadataUpdates)
            assertNull(active.avatar.value)
            assertFalse(File(context.cacheDir, "account-avatars/$storedPath").exists())
            val afterDeletion = AuthRepository(context, client)
            afterDeletion.restore()
            assertNull(afterDeletion.avatar.value)
            afterDeletion.signOut()
            active.signOut()
            assertNull(active.avatar.value)
            val cachedAccess = runCatching { active.readAvatar(storedPath) }
            assertTrue(cachedAccess.exceptionOrNull() is IllegalStateException)
            assertEquals(1, downloads)
        } finally {
            restored?.signOut()
            auth.signOut()
            photo.delete()
            photo.parentFile?.delete()
            File(context.cacheDir, "account-avatars/$owner").deleteRecursively()
        }
    }
}
