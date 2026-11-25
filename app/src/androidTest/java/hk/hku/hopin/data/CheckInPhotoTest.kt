package hk.hku.hopin.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class CheckInPhotoTest {
    @Test fun compressedProofAppliesCameraOrientationAndRetainsReadableSize() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "checkin-photo-${UUID.randomUUID()}.jpg")
        val source = Bitmap.createBitmap(3200, 2400, Bitmap.Config.ARGB_8888)
        try {
            Canvas(source).apply {
                drawColor(Color.RED)
                drawRect(1600f, 0f, 3200f, 2400f, Paint().apply { color = Color.BLUE })
            }
            file.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 100, it) }
            source.recycle()
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val originalBytes = file.length()
            val bytes = CheckInPhoto.jpeg(file.path)
            assertTrue(bytes.size < originalBytes)
            assertEquals(0xFF, bytes[0].toInt() and 0xFF)
            assertEquals(0xD8, bytes[1].toInt() and 0xFF)
            val result = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            try {
                assertEquals(480, result.width)
                assertEquals(640, result.height)
                assertTrue(bytes.size <= 32_000)
                val upper = result.getPixel(result.width / 2, result.height / 4)
                val lower = result.getPixel(result.width / 2, result.height * 3 / 4)
                assertTrue(Color.red(upper) > Color.blue(upper))
                assertTrue(Color.blue(lower) > Color.red(lower))
            } finally { result.recycle() }
        } finally {
            if (!source.isRecycled) source.recycle()
            file.delete()
        }
    }
}
