package hk.hku.hopin.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream

/** A small oriented JPEG stays inside the free worker CPU limit and remains recognizable. */
internal object CheckInPhoto {
    private const val LONG_EDGE = 640
    private const val MAX_BYTES = 32_000

    fun jpeg(path: String): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Photo is unavailable" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= LONG_EDGE) sample *= 2
        val decoded = requireNotNull(BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }))
        val matrix = Matrix().apply {
            when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(270f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
            }
        }
        val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val scale = minOf(1.0, LONG_EDGE.toDouble() / maxOf(oriented.width, oriented.height))
        val output = if (scale < 1) Bitmap.createScaledBitmap(oriented,
            (oriented.width * scale).toInt().coerceAtLeast(1), (oriented.height * scale).toInt().coerceAtLeast(1), true) else oriented
        return try {
            var quality = 60
            var encoded = ByteArray(0)
            while (quality >= 45) {
                encoded = ByteArrayOutputStream().use { bytes ->
                    output.compress(Bitmap.CompressFormat.JPEG, quality, bytes)
                    bytes.toByteArray()
                }
                if (encoded.size <= MAX_BYTES) break
                quality -= 5
            }
            encoded
        }
        finally {
            if (output !== oriented) output.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
        }
    }
}
