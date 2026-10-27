package hk.hku.hopin.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import hk.hku.hopin.BuildConfig
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

sealed interface AuthStatus {
    data object Loading : AuthStatus
    data object SignedOut : AuthStatus
    data object RestoreFailed : AuthStatus
    data class SignedIn(val userId: String, val sessionId: String = java.util.UUID.randomUUID().toString()) : AuthStatus
}

open class AuthException(message: String) : Exception(message)
private class AuthHttpException(val invalidRefresh: Boolean, message: String) : AuthException(message)
class UsernameTakenException : Exception()
class SamePasswordException : Exception()

class AuthRepository(context: Context, private val client: OkHttpClient = OkHttpClient()) {
    private val url = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    private val store = EncryptedSessionStore(context)
    private val mutableStatus = MutableStateFlow<AuthStatus>(AuthStatus.Loading)
    val status = mutableStatus.asStateFlow()
    private val mutableUsername = MutableStateFlow<String?>(null)
    val username = mutableUsername.asStateFlow()
    private var session: JSONObject? = null
    private var recoveryToken: String? = null
    private val refreshMutex = kotlinx.coroutines.sync.Mutex()

    val configured: Boolean get() = url.startsWith("https://") && key.startsWith("sb_publishable_")

    suspend fun restore() {
        mutableStatus.value = AuthStatus.Loading
        if (!configured) {
            mutableStatus.value = AuthStatus.SignedOut
            return
        }
        try {
            val saved = store.read() ?: run {
                mutableStatus.value = AuthStatus.SignedOut
                return
            }
            // A refresh also validates that the account and refresh token still exist.
            acceptSession(request("/auth/v1/token?grant_type=refresh_token", JSONObject()
                .put("refresh_token", saved.getString("refresh_token"))))
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AuthHttpException && error.invalidRefresh) {
                store.clear()
                session = null
                mutableUsername.value = null
                mutableStatus.value = AuthStatus.SignedOut
            } else {
                mutableStatus.value = AuthStatus.RestoreFailed
            }
        }
    }

    suspend fun signUp(username: String, email: String, password: String) {
        requireConfigured()
        if (!Regex("^[a-z][a-z0-9_]{2,19}$").matches(username.trim().lowercase())) {
            throw AuthException("Choose a valid username.")
        }
        val body = JSONObject().put("email", email.trim()).put("password", password)
            .put("data", JSONObject().put("username", username.trim().lowercase()))
        try {
            val result = request("/auth/v1/signup", body)
            if (result.optJSONObject("session") != null) {
                throw AuthException("Enable Confirm email in Supabase so signup sends a verification code.")
            }
        } catch (error: AuthException) {
            if (error.message?.contains("database error", ignoreCase = true) == true) {
                throw AuthException("That username may already be taken. Choose another one, or try another email.")
            }
            throw error
        }
    }

    suspend fun verify(email: String, code: String) {
        val result = request("/auth/v1/verify", JSONObject().put("email", email.trim())
            .put("token", code.trim()).put("type", "email"))
        val candidate = result.optString("access_token")
        val userId = result.optJSONObject("user")?.optString("id").orEmpty()
        if (candidate.isBlank() || userId.isBlank()) throw AuthException("Could not complete verification. Please try again.")
        try {
            acceptSession(result)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (session != null) mutableStatus.value = AuthStatus.RestoreFailed
            throw error
        }
    }

    suspend fun resend(email: String) {
        request("/auth/v1/resend", JSONObject().put("email", email.trim()).put("type", "signup"))
    }

    suspend fun sendPasswordReset(email: String) {
        recoveryToken = null
        request("/auth/v1/recover", JSONObject().put("email", email.trim()))
    }

    suspend fun verifyRecovery(email: String, code: String) {
        recoveryToken = null
        val result = request("/auth/v1/verify", JSONObject().put("email", email.trim())
            .put("token", code.trim()).put("type", "recovery"))
        recoveryToken = result.optString("access_token").takeIf { it.isNotBlank() }
            ?: throw AuthException("Could not verify the reset code. Request a new code and try again.")
    }

    suspend fun resetPassword(newPassword: String) {
        val token = recoveryToken ?: throw AuthException("Verify your email code before resetting the password.")
        if (newPassword.length < 8) throw AuthException("Use a password with at least 8 characters.")
        call("/auth/v1/user", "PUT", JSONObject().put("password", newPassword).toString(), token)
        recoveryToken = null
        try { request("/auth/v1/logout", JSONObject(), token) }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { /* The temporary recovery session is not stored on this device. */ }
    }

    fun cancelPasswordReset() { recoveryToken = null }

    suspend fun signIn(identifier: String, password: String) {
        requireConfigured()
        val name = identifier.trim()
        val result = if ('@' in name) {
            request("/auth/v1/token?grant_type=password", JSONObject()
                .put("email", name).put("password", password))
        } else {
            request("/functions/v1/username-login", JSONObject()
                .put("username", name.lowercase()).put("password", password))
        }
        val userId = result.optJSONObject("user")?.optString("id").orEmpty()
        if (userId.isBlank()) throw AuthException("Sign-in failed. Please try again.")
        try { acceptSession(result) }
        catch (error: Exception) {
            if (error is CancellationException) throw error
            if (session != null) mutableStatus.value = AuthStatus.RestoreFailed
            throw error
        }
    }

    suspend fun updateUsername(value: String) {
        val normalized = value.trim().lowercase()
        if (!Regex("^[a-z][a-z0-9_]{2,19}$").matches(normalized)) {
            throw AuthException("Choose a valid username.")
        }
        val userId = (mutableStatus.value as? AuthStatus.SignedIn)?.userId
            ?: throw AuthException("Sign in again to change your username.")
        val token = freshAccessToken()
        val response = call("/rest/v1/profiles?id=eq.$userId&select=username", "PATCH",
            JSONObject().put("username", normalized).toString(), token, "return=representation")
        val rows = response.optJSONArray("rows")
        if (rows?.length() != 1) throw AuthException("Could not update your username. Please try again.")
        mutableUsername.value = rows.getJSONObject(0).getString("username")
    }

    suspend fun refreshUsername() {
        val userId = (mutableStatus.value as? AuthStatus.SignedIn)?.userId ?: return
        mutableUsername.value = profileUsername(userId, freshAccessToken())
    }

    fun requireAccount(userId: String) {
        check((status.value as? AuthStatus.SignedIn)?.userId == userId) { "Account session changed" }
    }

    suspend fun accessTokenFor(userId: String): String {
        requireAccount(userId)
        val token = freshAccessToken()
        requireAccount(userId)
        return token
    }

    suspend fun readPhoto(path: String): ByteArray = withContext(Dispatchers.IO) {
        val owner = path.substringBefore('/')
        val token = accessTokenFor(owner)
        require(path.matches(Regex("[a-f0-9-]+/[a-f0-9-]+\\.jpg")))
        val request = Request.Builder().url("$url/storage/v1/object/authenticated/checkin-photos/$path")
            .header("apikey", key).header("Authorization", "Bearer $token").build()
        client.newCall(request).execute().use {
            if (!it.isSuccessful) throw java.io.IOException("Photo retrieval failed (${it.code})")
            val bytes = it.body?.bytes() ?: throw java.io.IOException("Photo unavailable")
            requireAccount(owner)
            bytes
        }
    }

    private suspend fun freshAccessToken(): String = refreshMutex.withLock {
        val current = session ?: throw AuthException("Sign in again to change your username.")
        if (current.optLong("expires_at") <= System.currentTimeMillis() / 1000 + 30) {
            val refreshed = try {
                request("/auth/v1/token?grant_type=refresh_token", JSONObject()
                    .put("refresh_token", current.getString("refresh_token")))
            } catch (error: AuthHttpException) {
                if (error.invalidRefresh && session === current) {
                    store.clear()
                    session = null
                    mutableUsername.value = null
                    mutableStatus.value = AuthStatus.SignedOut
                }
                throw error
            }
            if (session !== current) throw AuthException("Account session changed")
            acceptSession(refreshed, refreshing = true)
        }
        session?.optString("access_token").orEmpty()
    }

    suspend fun signOut() {
        val token = session?.optString("access_token").orEmpty()
        try {
            if (token.isNotBlank()) request("/auth/v1/logout", JSONObject(), token)
        } finally {
            session = null
            recoveryToken = null
            store.clear()
            mutableUsername.value = null
            mutableStatus.value = AuthStatus.SignedOut
        }
    }

    suspend fun deleteAccount(onDeleted: suspend (String) -> Unit) {
        val userId = (mutableStatus.value as? AuthStatus.SignedIn)?.userId
            ?: throw AuthException("Sign in again to delete your account.")
        val token = freshAccessToken()
        val response = request("/functions/v1/delete-account", JSONObject(), token)
        if (!response.optBoolean("deleted")) throw AuthException("Could not confirm account deletion. Please try again.")
        try {
            onDeleted(userId)
        } finally {
            session = null
            recoveryToken = null
            store.clear()
            mutableUsername.value = null
            mutableStatus.value = AuthStatus.SignedOut
        }
    }

    private suspend fun profileUsername(userId: String, token: String): String {
        val response = get("/rest/v1/profiles?select=username&id=eq.$userId&limit=1", token)
        val rows = response.optJSONArray("rows")
        if (rows?.length() != 1) {
            throw AuthException("Account setup is incomplete. Run the profile trigger SQL, then contact support.")
        }
        return rows.getJSONObject(0).getString("username")
    }

    private suspend fun acceptSession(value: JSONObject, refreshing: Boolean = false) {
        val userId = value.optJSONObject("user")?.optString("id").orEmpty()
        if (userId.isBlank() || value.optString("refresh_token").isBlank()) {
            throw AuthException("Session could not be saved.")
        }
        if (value.optLong("expires_at") == 0L) {
            value.put("expires_at", System.currentTimeMillis() / 1000 + value.optLong("expires_in", 3600))
        }
        store.write(value)
        session = value
        val currentUsername = profileUsername(userId, value.getString("access_token"))
        if (session !== value) throw AuthException("Account session changed")
        recoveryToken = null
        mutableUsername.value = currentUsername
        if (!refreshing) mutableStatus.value = AuthStatus.SignedIn(userId)
    }

    private fun requireConfigured() {
        if (!configured) throw AuthException("Supabase is not configured in local.properties.")
    }

    private suspend fun request(path: String, body: JSONObject, token: String? = null): JSONObject =
        call(path, "POST", body.toString(), token)

    private suspend fun get(path: String, token: String): JSONObject = call(path, "GET", null, token)

    private suspend fun call(path: String, method: String, body: String?, token: String?, prefer: String? = null): JSONObject = withContext(Dispatchers.IO) {
        requireConfigured()
        val request = Request.Builder().url(url + path)
            .header("apikey", key)
            .header("Accept", "application/json")
            .method(method, body?.toRequestBody("application/json".toMediaType()))
            .apply {
                if (token != null) header("Authorization", "Bearer $token")
                if (prefer != null) header("Prefer", prefer)
            }.build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val error = runCatching { JSONObject(raw) }.getOrNull()
                if (path.startsWith("/rest/v1/profiles") && error?.optString("code") == "23505") {
                    throw UsernameTakenException()
                }
                if (error?.optString("code") == "same_password") throw SamePasswordException()
                val message = error?.optString("msg")?.takeIf { it.isNotBlank() }
                    ?: error?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: error?.optString("error_description")?.takeIf { it.isNotBlank() }
                    ?: "Request failed (${response.code})."
                throw AuthHttpException(path.startsWith("/auth/v1/token?grant_type=refresh_token") && response.code in listOf(400, 401, 403), message)
            }
            if (raw.startsWith("[")) JSONObject().put("rows", org.json.JSONArray(raw))
            else if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }
}

private class EncryptedSessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("hopin_auth", Context.MODE_PRIVATE)
    private val alias = "hopin_auth_session"

    fun write(value: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val bytes = cipher.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString("session", Base64.encodeToString(cipher.iv + bytes, Base64.NO_WRAP)).apply()
    }

    fun read(): JSONObject? {
        val encoded = prefs.getString("session", null) ?: return null
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
    }

    fun clear() { prefs.edit().remove("session").apply() }

    private fun secretKey(): java.security.Key {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        keystore.getKey(alias, null)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }
}
