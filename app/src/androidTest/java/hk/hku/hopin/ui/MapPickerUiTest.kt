package hk.hku.hopin.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.Place
import hk.hku.hopin.ui.components.MapPreview
import hk.hku.hopin.ui.theme.HopInTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.cos

class MapPickerUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val initial = Place("HKU library", 22.2830, 114.1371, 50)
    private fun text(id: Int) = context.getString(id)

    private fun picker(onSelect: (Place, Boolean) -> Unit) {
        compose.setContent { HopInTheme {
            PlacePickerScreen(initial, emptyList(), {}, { action -> action() },
                { error("This fixture selects directly on the map") }, onSelect)
        } }
    }

    private fun waitForMap(): MapLibreMap {
        compose.waitUntil(60_000) {
            compose.onAllNodes(hasTestTag("place-map-native") and hasStateDescription(text(R.string.map_ready)))
                .fetchSemanticsNodes().isNotEmpty()
        }
        val result = AtomicReference<MapLibreMap?>()
        compose.runOnIdle {
            nativeMapView().getMapAsync { result.set(it) }
        }
        compose.waitUntil(10_000) { result.get() != null }
        return checkNotNull(result.get())
    }

    private fun nativeMapView(): MapView {
        fun find(view: View): MapView? {
            if (view is MapView) return view
            if (view is ViewGroup) for (index in 0 until view.childCount) {
                find(view.getChildAt(index))?.let { return it }
            }
            return null
        }
        return checkNotNull(find(compose.activity.window.decorView))
    }

    private fun injectTouch(action: Int, downTime: Long, point: Offset) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            assertTrue("Touch event must reach the device", InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true))
        } finally { event.recycle() }
    }

    @Test fun optionalNameAndTypedRadiusAreSaved() {
        var selected: Place? = null
        var saved = true
        picker { place, save -> selected = place; saved = save }
        compose.onNodeWithTag("place-name").performTextClearance()
        compose.onNodeWithTag("place-radius").performTextReplacement("125")
        compose.onNodeWithTag("place-radius").performImeAction()
        compose.onNodeWithText(text(R.string.map_use_place)).performClick()
        compose.runOnIdle {
            assertEquals(initial.latitude, checkNotNull(selected).latitude, 0.0)
            assertEquals(initial.longitude, checkNotNull(selected).longitude, 0.0)
            assertEquals(125, checkNotNull(selected).radiusMeters)
            assertTrue(checkNotNull(selected).name.isNotBlank())
            assertFalse(saved)
        }
    }

    @Test fun longPressMovesPinAndRadiusHandleChangesSelection() {
        var selected: Place? = null
        picker { place, _ -> selected = place }
        val native = waitForMap()
        var origin = Offset.Zero
        var press = Offset.Zero
        compose.runOnIdle {
            val view = nativeMapView()
            val position = IntArray(2)
            view.getLocationOnScreen(position)
            origin = Offset(position[0].toFloat(), position[1].toFloat())
            press = origin + Offset(view.width * .25f, view.height * .25f)
        }
        val pressStarted = SystemClock.uptimeMillis()
        injectTouch(MotionEvent.ACTION_DOWN, pressStarted, press)
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 100L)
        injectTouch(MotionEvent.ACTION_UP, pressStarted, press)
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.map_use_place)).performClick()
        compose.runOnIdle { assertTrue(checkNotNull(selected).distanceMeters(initial.latitude, initial.longitude) > 5) }
        val moved = checkNotNull(selected)
        compose.waitUntil(10_000) {
            var settled = false
            compose.runOnIdle {
                native.cameraPosition.target?.let { settled = moved.distanceMeters(it.latitude, it.longitude) < 1 }
            }
            settled
        }
        var edge = Offset.Zero
        var center = Offset.Zero
        compose.runOnIdle {
            val edgeLongitude = moved.longitude + moved.radiusMeters / (111_320.0 * cos(Math.toRadians(moved.latitude)))
            val projectedEdge = native.projection.toScreenLocation(LatLng(moved.latitude, edgeLongitude))
            val projectedCenter = native.projection.toScreenLocation(LatLng(moved.latitude, moved.longitude))
            edge = Offset(projectedEdge.x, projectedEdge.y)
            center = Offset(projectedCenter.x, projectedCenter.y)
        }
        val dragStart = origin + edge
        val dragEnd = origin + center + (edge - center) * 1.5f
        val dragStarted = SystemClock.uptimeMillis()
        injectTouch(MotionEvent.ACTION_DOWN, dragStarted, dragStart)
        for (step in 1..10) {
            SystemClock.sleep(20L)
            injectTouch(MotionEvent.ACTION_MOVE, dragStarted, dragStart + (dragEnd - dragStart) * (step / 10f))
        }
        injectTouch(MotionEvent.ACTION_UP, dragStarted, dragEnd)
        compose.waitForIdle()
        val radiusText = compose.onNodeWithTag("place-radius").fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertTrue(radiusText.toInt() > moved.radiusMeters)
        compose.onNodeWithText(text(R.string.map_use_place)).performClick()
        compose.runOnIdle {
            assertEquals(moved.latitude, checkNotNull(selected).latitude, 0.0)
            assertEquals(moved.longitude, checkNotNull(selected).longitude, 0.0)
            assertTrue(checkNotNull(selected).radiusMeters > moved.radiusMeters)
        }
    }

    @Test fun editedPlaceConfirmsToolbarAndDialogDismissal() {
        var closed = 0
        var dismiss: (() -> Unit)? = null
        compose.setContent { HopInTheme {
            PlacePickerScreen(initial, emptyList(), { closed++ }, {},
                { error("This fixture edits the name") }, { _, _ -> },
                onDismissReady = { dismiss = it })
        } }
        compose.onNodeWithTag("place-name").performTextReplacement("Study room")
        compose.onNodeWithContentDescription(text(R.string.back)).performClick()
        compose.onNodeWithText(text(R.string.editor_discard_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.editor_keep_editing)).performClick()
        compose.runOnIdle { assertEquals(0, closed); checkNotNull(dismiss).invoke() }
        compose.onNodeWithText(text(R.string.editor_discard_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.editor_discard)).performClick()
        compose.runOnIdle { assertEquals(1, closed) }
    }

    @Test fun savedTabRetainsNativeMap() {
        picker { _, _ -> }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("place-map-native").fetchSemanticsNodes().isNotEmpty() }
        lateinit var original: MapView
        compose.runOnIdle { original = nativeMapView() }
        compose.onNodeWithText(text(R.string.map_saved)).performClick()
        compose.runOnIdle { assertSame(original, nativeMapView()) }
        compose.onNodeWithText(text(R.string.map_tab)).performClick()
        compose.onNodeWithTag("place-map-native").assertIsDisplayed()
        compose.runOnIdle { assertSame(original, nativeMapView()) }
    }

    @Test fun savedPreviewOpensPlace() {
        var opened = 0
        compose.setContent { HopInTheme {
            MapPreview(initial, Modifier.fillMaxWidth().height(180.dp).testTag("saved-preview"),
                onOpen = { opened++ }, showLocate = false)
        } }
        compose.onNodeWithContentDescription(text(R.string.current_location)).assertDoesNotExist()
        compose.onNodeWithTag("saved-preview").performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun previewRevisitUsesBitmapAndDisposesNativeMap() {
        var shown by mutableStateOf(true)
        compose.setContent { HopInTheme {
            if (shown) MapPreview(initial, Modifier.fillMaxWidth().height(180.dp), onOpen = {})
        } }
        compose.waitUntil(60_000) { compose.onAllNodesWithTag("place-map-cached").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("place-map-native").assertDoesNotExist()
        compose.runOnIdle { shown = false }
        compose.waitForIdle()
        compose.runOnIdle { shown = true }
        compose.onNodeWithTag("place-map-cached").assertIsDisplayed()
        compose.onNodeWithTag("place-map-native").assertDoesNotExist()
    }
}
