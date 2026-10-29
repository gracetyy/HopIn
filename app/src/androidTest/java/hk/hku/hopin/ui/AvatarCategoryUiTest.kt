package hk.hku.hopin.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.canhub.cropper.CropImageView
import hk.hku.hopin.R
import hk.hku.hopin.domain.GoalCategory
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.ui.components.categoryIcons
import hk.hku.hopin.ui.components.categoryIcon
import hk.hku.hopin.ui.theme.HopInTheme
import java.io.File
import java.time.Instant
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AvatarCategoryUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = context.getString(id)
    private fun image(): File {
        val file = File(context.cacheDir, "avatar-test-${UUID.randomUUID()}.jpg")
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bitmap).apply {
            drawColor(android.graphics.Color.RED)
            drawRect(0f, 0f, 300f, 600f, android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        return file
    }

    @Test fun categorySearchSelectsFromSharedMaterialCatalog() {
        assertTrue(categoryIcons.size >= 50)
        assertEquals(categoryIcons.size, categoryIcons.map { it.key }.distinct().size)
        categoryIcons.forEach { assertSame(it.image, categoryIcon(it.key)) }
        var saved: GoalCategory? = null
        compose.setContent { HopInTheme { CategoriesScreen(GoalSnapshot(), {}, { saved = it }, { _, _ -> }) } }
        compose.onNodeWithText(text(R.string.catalog_add_category)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.catalog_name)).performTextInput("Swim practice")
        compose.onNodeWithText(text(R.string.category_search_icons)).performTextInput("swim")
        compose.onNodeWithText(text(R.string.category_icon_swimming)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(text(R.string.category_icon_fitness)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.catalog_save)).performClick()
        compose.runOnIdle { assertEquals("swimming", saved?.iconKey); assertEquals("Swim practice", saved?.name) }
    }

    @Test fun currentPhotoOpensViewerWithSeparateEditAndDeleteActions() {
        val file = image()
        var deleted = false
        try {
            compose.setContent { HopInTheme {
                var avatar by remember { mutableStateOf<String?>(file.path) }
                ProfileScreen(GoalSnapshot(), Instant.now(), {}, {}, {}, {}, {}, "grace", {}, {}, {},
                    avatarPath = avatar, onSaveAvatar = {}, onDeleteAvatar = { deleted = true; avatar = null })
            } }
            compose.onNodeWithContentDescription(text(R.string.profile_view_photo)).performClick()
            compose.onNodeWithContentDescription(text(R.string.profile_edit_photo)).assertIsDisplayed()
            compose.onNodeWithContentDescription(text(R.string.profile_delete_photo)).performClick()
            compose.waitUntil { deleted }
            compose.onNodeWithContentDescription(text(R.string.profile_view_photo)).assertDoesNotExist()
            compose.onNodeWithContentDescription(text(R.string.profile_edit_photo)).assertIsDisplayed()
        } finally { file.delete() }
    }

    @Test fun adjustedSquareCropProducesSmallJpeg() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val file = image()
        var cropped: File? = null
        try {
            compose.setContent { HopInTheme {
                AvatarCropDialog(Uri.fromFile(file), {}, { cropped = it })
            } }
            compose.waitUntil(10_000) {
                !compose.onNodeWithText(text(R.string.profile_use_photo)).fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
            }
            fun findCrop(view: View): CropImageView? {
                if (view is CropImageView) return view
                if (view is ViewGroup) for (i in 0 until view.childCount) findCrop(view.getChildAt(i))?.let { return it }
                return null
            }
            repeat(4) { compose.onNodeWithText(text(R.string.profile_rotate_photo)).performClick() }
            compose.onNodeWithText(text(R.string.profile_reset_crop)).performClick()
            compose.onNodeWithText(text(R.string.catalog_cancel)).performClick()
            compose.onNodeWithText(text(R.string.profile_keep_editing)).performClick()
            compose.runOnIdle {
                val crop = checkNotNull(android.view.inspector.WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull { findCrop(it) })
                assertEquals(CropImageView.CropShape.OVAL, crop.cropShape)
                assertEquals(0, crop.rotatedDegrees)
                crop.cropRect = Rect(10, 100, 210, 300)
            }
            compose.onNodeWithText(text(R.string.profile_use_photo)).performClick()
            compose.waitUntil(10_000) { cropped != null }
            val result = BitmapFactory.decodeFile(checkNotNull(cropped).path)
            assertEquals(256, result.width)
            assertEquals(256, result.height)
            val pixel = result.getPixel(128, 128)
            assertTrue(android.graphics.Color.blue(pixel) > android.graphics.Color.red(pixel))
            result.recycle()
        } finally { file.delete(); cropped?.delete() }
    }
}
