package hk.hku.hopin.ui

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.Place
import hk.hku.hopin.ui.theme.HopInTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.maps.MapView
import java.util.concurrent.atomic.AtomicInteger

class MapSearchStabilityUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun nativeMap(): MapView {
        fun find(view: View): MapView? {
            if (view is MapView) return view
            if (view is ViewGroup) for (index in 0 until view.childCount) find(view.getChildAt(index))?.let { return it }
            return null
        }
        return checkNotNull(find(compose.activity.window.decorView))
    }

    @Test fun searchFocusTypingResultsAndSelectionRetainNativeMap() {
        compose.setContent { HopInTheme {
            PlacePickerScreen(Place("HKU", 22.283, 114.1371), emptyList(), {}, {},
                { error("Search does not request device location") }, { _, _ -> })
        } }
        val ready = context.getString(R.string.map_ready)
        compose.waitUntil(60_000) {
            compose.onAllNodes(hasTestTag("place-map-native") and hasStateDescription(ready)).fetchSemanticsNodes().isNotEmpty()
        }
        lateinit var original: MapView
        var originalHeight = 0
        val loads = AtomicInteger()
        val listener = MapView.OnWillStartLoadingMapListener { loads.incrementAndGet() }
        compose.runOnIdle {
            original = nativeMap()
            originalHeight = original.height
            original.addOnWillStartLoadingMapListener(listener)
        }
        compose.onNodeWithTag("place-search").performClick()
        compose.onNodeWithTag("place-search").performTextInput("H")
        compose.runOnIdle { assertSame(original, nativeMap()) }
        compose.onNodeWithTag("place-search").performTextReplacement("Hong Kong University")
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("place-suggestions").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle {
            assertSame(original, nativeMap())
            assertTrue("Suggestion and keyboard layout should resize the map", original.height != originalHeight)
            assertEquals("Search layout must retain the loaded style", 0, loads.get())
        }
        compose.onNodeWithTag("place-map-native").assert(hasStateDescription(ready))
        compose.onNodeWithTag("place-suggestions").onChildren().onFirst().performClick()
        compose.runOnIdle {
            assertSame(original, nativeMap())
            assertEquals(0, loads.get())
            original.removeOnWillStartLoadingMapListener(listener)
        }
        compose.onNodeWithTag("place-map-native").assert(hasStateDescription(ready))
    }
}
