package hk.hku.hopin.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.util.LruCache
import android.view.MotionEvent
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import hk.hku.hopin.R
import hk.hku.hopin.domain.LocationEvidence
import hk.hku.hopin.domain.Place
import hk.hku.hopin.ui.theme.*
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import org.maplibre.geojson.FeatureCollection
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.MultiLineString
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import kotlin.math.*

private val mapSnapshots = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

@Composable
fun MapPreview(place: Place, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null,
    onLocate: (() -> Unit)? = null, deviceLocation: LocationEvidence? = null, showLocate: Boolean = true) {
    val actions = LocalAppActions.current
    val uriHandler = LocalUriHandler.current
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(SoftPurple)) {
        PlaceMap(place, Modifier.matchParentSize(), deviceLocation = deviceLocation, interactive = false)
        Box(Modifier.matchParentSize().clickable(onClickLabel = stringResource(R.string.location_preview)) {
            if (onOpen != null) onOpen() else actions.onMap(place, false)
        })
        Row(Modifier.align(Alignment.BottomStart).background(Color.White.copy(alpha = .9f)).padding(horizontal = 3.dp)) {
            listOf("© OpenFreeMap" to "https://openfreemap.org/", "© OpenMapTiles" to "https://openmaptiles.org/",
                "© OpenStreetMap" to "https://www.openstreetmap.org/copyright").forEach { (label, url) ->
                Text(label, fontSize = 8.sp, color = Plum, modifier = Modifier.clickable { uriHandler.openUri(url) }.padding(2.dp))
            }
        }
        if (showLocate) FilledIconButton(onClick = { if (onLocate != null) onLocate() else actions.onMap(place, true) },
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(40.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Plum)) {
            Icon(Icons.Rounded.MyLocation, stringResource(R.string.current_location))
        }
    }
}

/** Sized snapshots let preview cards reopen directly from memory. */
@Composable
fun PlaceMap(place: Place, modifier: Modifier = Modifier, deviceLocation: LocationEvidence? = null,
    interactive: Boolean = true, onMapLongPress: ((Double, Double) -> Unit)? = null,
    onRadiusChange: ((Int) -> Unit)? = null) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val owner = LocalLifecycleOwner.current
    Box(modifier.background(SoftPurple).onSizeChanged { size = it }) {
        if (size.width > 0 && size.height > 0) {
            val snapshotId = "${place.latitude}:${place.longitude}:${place.radiusMeters}:$interactive:${deviceLocation?.latitude}:${deviceLocation?.longitude}:${size.width}:${size.height}"
            var cached by remember(snapshotId) { mutableStateOf(mapSnapshots.get(snapshotId)) }
            if (!interactive && cached != null) {
                Image(cached!!.asImageBitmap(), null, Modifier.matchParentSize().testTag("place-map-cached"), contentScale = ContentScale.FillBounds)
            } else {
                key(owner) {
                    NativePlaceMap(place, Modifier.matchParentSize(), deviceLocation, interactive, onMapLongPress,
                        onRadiusChange, snapshotId, cached) { bitmap ->
                        mapSnapshots.put(snapshotId, bitmap)
                        if (!interactive) cached = bitmap
                    }
                }
            }
        }

    }
}

private class RadiusMapView(context: Context) : MapView(context) {
    var radiusGesture: ((MotionEvent) -> Boolean)? = null
    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        if (radiusGesture?.invoke(event) == true) true else super.dispatchTouchEvent(event)
}

@Composable
private fun NativePlaceMap(place: Place, modifier: Modifier, deviceLocation: LocationEvidence?,
    interactive: Boolean, onMapLongPress: ((Double, Double) -> Unit)?, onRadiusChange: ((Int) -> Unit)?,
    snapshotKey: String, cachedSnapshot: Bitmap?, onSnapshot: (Bitmap) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val tap by rememberUpdatedState(onMapLongPress)
    val resize by rememberUpdatedState(onRadiusChange)
    val selected by rememberUpdatedState(place)
    val currentSnapshotKey by rememberUpdatedState(snapshotKey)
    val saveSnapshot by rememberUpdatedState(onSnapshot)
    var snapshot by remember { mutableStateOf(cachedSnapshot) }
    var transitionSnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var destinationCamera by remember { mutableStateOf<CameraPosition?>(null) }
    var departureCamera by remember { mutableStateOf<CameraPosition?>(null) }
    var expectedCamera by remember { mutableStateOf<CameraPosition?>(null) }
    var cameraSettled by remember { mutableStateOf(false) }
    var snapshotNeeded by remember { mutableStateOf(true) }
    var rendered by remember { mutableStateOf(false) }
    var cameraApplied by remember { mutableStateOf(false) }
    var pinLatitude by remember { mutableDoubleStateOf(place.latitude) }
    var pinLongitude by remember { mutableDoubleStateOf(place.longitude) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val view = remember {
        MapLibre.getInstance(context)
        RadiusMapView(context).apply { onCreate(null) }
    }
    DisposableEffect(view, owner) {
        var started = false
        var resumed = false
        fun start() { if (!started) { view.onStart(); started = true } }
        fun resume() { start(); if (!resumed) { view.onResume(); resumed = true } }
        fun pause() { if (resumed) { view.onPause(); resumed = false } }
        fun stop() { pause(); if (started) { view.onStop(); started = false } }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_RESUME -> resume()
                Lifecycle.Event.ON_PAUSE -> pause()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resume()
        onDispose { owner.lifecycle.removeObserver(observer); stop(); view.onDestroy() }
    }
    DisposableEffect(view) {
        val failureListener = MapView.OnDidFailLoadingMapListener { failed = true }
        val frameListener = MapView.OnDidFinishRenderingFrameListener { fully, _, _ ->
            val native = map
            val expected = expectedCamera
            if (fully && ready && cameraApplied && cameraSettled && native != null &&
                (expected == null || sameCamera(native.cameraPosition, expected))) {
                val destination = destinationCamera
                if (destination != null) {
                    cameraSettled = false
                    departureCamera?.let { native.moveCamera(CameraUpdateFactory.newCameraPosition(it)) }
                    destinationCamera = null
                    transitionSnapshot = null
                    native.animateCamera(CameraUpdateFactory.newCameraPosition(destination), 450)
                } else if (snapshotNeeded) {
                    rendered = true
                    snapshotNeeded = false
                    val key = currentSnapshotKey
                    val capturedCamera = native.cameraPosition
                    native.snapshot { bitmap ->
                        if (key == currentSnapshotKey && cameraSettled && destinationCamera == null &&
                            sameCamera(native.cameraPosition, capturedCamera)) {
                            snapshot = bitmap; saveSnapshot(bitmap)
                        }
                    }
                }
            }
        }
        view.addOnDidFailLoadingMapListener(failureListener)
        view.addOnDidFinishRenderingFrameListener(frameListener)
        onDispose {
            view.removeOnDidFailLoadingMapListener(failureListener)
            view.removeOnDidFinishRenderingFrameListener(frameListener)
        }
    }
    LaunchedEffect(view, reload) {
        ready = false; failed = false; cameraApplied = false; cameraSettled = false; snapshotNeeded = true
        view.getMapAsync { native ->
            val initialize = map == null
            map = native
            native.uiSettings.apply {
                setAllGesturesEnabled(interactive)
                isCompassEnabled = interactive
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = true
                setAttributionMargins(4, 0, 0, 4)
            }
            if (initialize) {
                native.addOnMapLongClickListener { point -> tap?.invoke(point.latitude, point.longitude); tap != null }
                native.addOnCameraMoveStartedListener { cameraSettled = false }
                native.addOnCameraIdleListener {
                    cameraSettled = expectedCamera?.let { sameCamera(native.cameraPosition, it) } ?: true
                    if (cameraSettled) { snapshotNeeded = true; native.triggerRepaint() }
                }
                var draggingRadius = false
                view.radiusGesture = radiusTouch@ { event ->
                    val current = selected
                    val edge = native.projection.toScreenLocation(radiusEdge(current))
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            draggingRadius = resize != null && hypot(event.x - edge.x, event.y - edge.y) < 28 * context.resources.displayMetrics.density
                            if (draggingRadius) view.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_MOVE -> if (draggingRadius) {
                            val point = native.projection.fromScreenLocation(PointF(event.x, event.y))
                            resize?.invoke(current.distanceMeters(point.latitude, point.longitude).roundToInt().coerceAtLeast(1))
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (draggingRadius) {
                            draggingRadius = false
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                            view.performClick()
                            return@radiusTouch true
                        }
                    }
                    draggingRadius
                }
            }
            native.setStyle("https://tiles.openfreemap.org/styles/liberty") { style ->
                style.layers.filterIsInstance<FillExtrusionLayer>().forEach { it.setProperties(visibility(Property.NONE)) }
                style.addSource(GeoJsonSource("radius-arrow", FeatureCollection.fromFeatures(emptyArray())))
                style.addSource(GeoJsonSource("radius-handle", FeatureCollection.fromFeatures(emptyArray())))
                style.addSource(GeoJsonSource("goal-area", FeatureCollection.fromFeatures(emptyArray())))
                style.addSource(GeoJsonSource("goal-point", FeatureCollection.fromFeatures(emptyArray())))
                style.addSource(GeoJsonSource("device-point", FeatureCollection.fromFeatures(emptyArray())))
                style.addLayer(FillLayer("goal-radius", "goal-area").withProperties(fillColor("#ffc23a"), fillOpacity(.25f)))
                style.addLayer(CircleLayer("goal-pin", "goal-point").withProperties(circleColor("#e4a018"), circleRadius(9f), circleStrokeColor("#ffffff"), circleStrokeWidth(3f)))
                style.addLayer(CircleLayer("device-pin", "device-point").withProperties(circleColor("#4279dd"), circleRadius(8f), circleStrokeColor("#ffffff"), circleStrokeWidth(3f)))
                if (resize != null) {
                    style.addLayer(LineLayer("radius-direction", "radius-arrow").withProperties(lineColor("#e4a018"), lineWidth(2f)))
                    style.addLayer(CircleLayer("radius-grip", "radius-handle").withProperties(circleColor("#ffc23a"), circleRadius(5f)))
                }
                ready = true; failed = false
            }
        }
    }
    LaunchedEffect(map, ready, place.latitude, place.longitude) {
        if (!ready) return@LaunchedEffect
        val fromLatitude = pinLatitude
        val fromLongitude = pinLongitude
        animate(0f, 1f, animationSpec = tween(450)) { fraction, _ ->
            pinLatitude = fromLatitude + (place.latitude - fromLatitude) * fraction
            pinLongitude = fromLongitude + (place.longitude - fromLongitude) * fraction
        }
        snapshotNeeded = true
        map?.triggerRepaint()
    }
    LaunchedEffect(snapshotKey) { snapshotNeeded = true; map?.triggerRepaint() }
    LaunchedEffect(map, ready, pinLatitude, pinLongitude, place.radiusMeters, deviceLocation) {
        val native = map ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val style = native.style ?: return@LaunchedEffect
        val edge = radiusEdge(place.copy(latitude = pinLatitude, longitude = pinLongitude))
        style.getSourceAs<GeoJsonSource>("radius-handle")?.setGeoJson(Point.fromLngLat(edge.longitude, edge.latitude))
        val center = Point.fromLngLat(pinLongitude, pinLatitude)
        val end = Point.fromLngLat(edge.longitude, edge.latitude)
        val dx = (edge.longitude - pinLongitude) * .12
        val dy = dx * cos(Math.toRadians(pinLatitude))
        style.getSourceAs<GeoJsonSource>("radius-arrow")?.setGeoJson(MultiLineString.fromLngLats(listOf(
            listOf(center, end),
            listOf(Point.fromLngLat(pinLongitude + dx, pinLatitude + dy), center, Point.fromLngLat(pinLongitude + dx, pinLatitude - dy)),
            listOf(Point.fromLngLat(edge.longitude - dx, edge.latitude + dy), end, Point.fromLngLat(edge.longitude - dx, edge.latitude - dy)))))
        val radius = place.radiusMeters / 6_371_000.0
        val lat = Math.toRadians(pinLatitude)
        val lon = Math.toRadians(pinLongitude)
        val ring = (0..64).map { step ->
            val bearing = step * 2 * PI / 64
            val y = asin(sin(lat) * cos(radius) + cos(lat) * sin(radius) * cos(bearing))
            val x = lon + atan2(sin(bearing) * sin(radius) * cos(lat), cos(radius) - sin(lat) * sin(y))
            LatLng(Math.toDegrees(y), Math.toDegrees(x))
        }
        style.getSourceAs<GeoJsonSource>("goal-area")?.setGeoJson(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.longitude, it.latitude) })))
        style.getSourceAs<GeoJsonSource>("goal-point")?.setGeoJson(Point.fromLngLat(pinLongitude, pinLatitude))
        style.getSourceAs<GeoJsonSource>("device-point")?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        if (deviceLocation != null) style.getSourceAs<GeoJsonSource>("device-point")?.setGeoJson(
            Point.fromLngLat(deviceLocation.longitude, deviceLocation.latitude))
    }
    LaunchedEffect(map, ready, place.latitude, place.longitude, deviceLocation) {
        val native = map ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val target = LatLng(place.latitude, place.longitude)
        expectedCamera = if (deviceLocation == null) CameraPosition.Builder().target(target).tilt(0.0)
            .zoom(((if (interactive) 17.0 else 15.0) - log2(place.radiusMeters / 50.0)).coerceIn(10.0, 18.0)).build() else null
        cameraSettled = false
        val update = if (deviceLocation != null && place.distanceMeters(deviceLocation.latitude, deviceLocation.longitude) > 10) {
            CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().include(target)
                .include(LatLng(deviceLocation.latitude, deviceLocation.longitude)).build(), 64)
        } else CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(target).tilt(0.0)
            .zoom(((if (interactive) 17.0 else 15.0) - log2(place.radiusMeters / 50.0)).coerceIn(10.0, 18.0)).build())
        if (interactive && rendered && snapshot != null && deviceLocation == null &&
            (destinationCamera != null || !native.projection.visibleRegion.latLngBounds.contains(target))) {
            if (transitionSnapshot == null) departureCamera = native.cameraPosition
            transitionSnapshot = snapshot
            destinationCamera = expectedCamera
            native.moveCamera(update)
        } else {
            destinationCamera = null
            transitionSnapshot = null
            if (interactive) native.animateCamera(update, 450) else native.moveCamera(update)
        }
        cameraApplied = true
    }
    Box(modifier.background(SoftPurple)) {
        val mapState = stringResource(if (rendered) R.string.map_ready else R.string.map_loading)
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().testTag("place-map-native")
            .semantics { stateDescription = mapState })
        transitionSnapshot?.let { bitmap ->
            Image(bitmap.asImageBitmap(), null, Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }, contentScale = ContentScale.FillBounds)
        }
        if (!rendered) snapshot?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        if (!rendered && snapshot == null) MapLoadingPlaceholder(Modifier.matchParentSize(), showLabel = !failed)
        if (failed) Surface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp), color = Color.White) {
            TextButton(onClick = { reload++ }) { Text(stringResource(R.string.map_retry)) }
        }
    }
}

@Composable
private fun MapLoadingPlaceholder(modifier: Modifier, showLabel: Boolean) {
    Box(modifier.background(SoftPurple), contentAlignment = Alignment.Center) {
        if (showLabel) Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(28.dp), color = MutedPurple, strokeWidth = 3.dp)
            Text(stringResource(R.string.map_loading), style = MaterialTheme.typography.bodySmall, color = MutedPurple)
        }
    }
}

private fun radiusEdge(place: Place): LatLng {
    val angular = place.radiusMeters / 6_371_000.0
    val lat = Math.toRadians(place.latitude)
    val lon = Math.toRadians(place.longitude)
    val edgeLat = asin(sin(lat) * cos(angular))
    val edgeLon = lon + atan2(sin(angular) * cos(lat), cos(angular) - sin(lat) * sin(edgeLat))
    return LatLng(Math.toDegrees(edgeLat), Math.toDegrees(edgeLon))
}

private fun sameCamera(actual: CameraPosition, expected: CameraPosition): Boolean {
    val actualTarget = actual.target ?: return false
    val expectedTarget = expected.target ?: return false
    return abs(actualTarget.latitude - expectedTarget.latitude) < .0000001 &&
        abs(actualTarget.longitude - expectedTarget.longitude) < .0000001 && abs(actual.zoom - expected.zoom) < .001
}
