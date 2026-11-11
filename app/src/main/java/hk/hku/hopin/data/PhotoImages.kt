package hk.hku.hopin.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Immutable photo paths share decoded images across navigation and list reuse. */
internal object PhotoImages {
    private val images = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val loading = Mutex()
    fun cached(path: String?, width: Int): Bitmap? = path?.let { images.get("$width:$it") }

    suspend fun load(path: String, width: Int, auth: AuthRepository): Bitmap? = withContext(Dispatchers.IO) {
        loading.withLock {
            cached(path, width)?.let { return@withLock it }
            val bytes = when {
                path.startsWith("cloud:") -> auth.readPhoto(path.removePrefix("cloud:"))
                path.startsWith("shared:") -> auth.readSharedPhoto(path.removePrefix("shared:"))
                path.startsWith("avatar:") -> auth.readAvatar(path.removePrefix("avatar:"))
                else -> null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (bytes == null) BitmapFactory.decodeFile(path, bounds) else BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= width) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = if (bytes == null) BitmapFactory.decodeFile(path, options) else BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            bitmap?.also { images.put("$width:$path", it) }
        }
    }
    fun clear() = images.evictAll()
}

