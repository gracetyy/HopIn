package hk.hku.hopin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import kotlin.math.*

@Composable
fun MapPreview(place: Place, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null,
    onLocate: (() -> Unit)? = null, deviceLocation: LocationEvidence? = null) {
    val actions = LocalAppActions.current
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(SoftPurple)) {
        PlaceMap(place, Modifier.matchParentSize(), deviceLocation = deviceLocation, interactive = false)
        Box(Modifier.matchParentSize().clickable(onClickLabel = stringResource(R.string.location_preview)) {
            if (onOpen != null) onOpen() else actions.onMap(place, false)
        })
        FilledIconButton(onClick = { if (onLocate != null) onLocate() else actions.onMap(place, true) },
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(40.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Plum)) {
            Icon(Icons.Rounded.MyLocation, stringResource(R.string.current_location))
        }
    }
}

/** A lifecycle-owned native map. Coordinates and radius always come from the selected place. */
@Composable
fun PlaceMap(place: Place, modifier: Modifier = Modifier, deviceLocation: LocationEvidence? = null,
    interactive: Boolean = true, onMapTap: ((Double, Double) -> Unit)? = null) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val tap by rememberUpdatedState(onMapTap)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val view = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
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
    LaunchedEffect(view, reload) {
        ready = false; failed = false
        view.addOnDidFailLoadingMapListener { failed = true }
        view.getMapAsync { native ->
            map = native
            native.uiSettings.apply {
                setAllGesturesEnabled(interactive)
                isCompassEnabled = interactive
                isLogoEnabled = false
                isAttributionEnabled = true
                setAttributionMargins(4, 0, 0, 4)
            }
            native.addOnMapClickListener { point -> tap?.invoke(point.latitude, point.longitude); tap != null }
            native.setStyle("https://tiles.openfreemap.org/styles/liberty") { style ->
                style.addSource(GeoJsonSource("goal-area", FeatureCollection.fromFeatures(emptyArray())))
                style.addSource(GeoJsonSource("goal-point", FeatureCollection.fromFeatures(emptyArray())))
                style.addSource(GeoJsonSource("device-point", FeatureCollection.fromFeatures(emptyArray())))
                style.addLayer(FillLayer("goal-radius", "goal-area").withProperties(fillColor("#ffc23a"), fillOpacity(.25f)))
                style.addLayer(CircleLayer("goal-pin", "goal-point").withProperties(circleColor("#e4a018"), circleRadius(9f), circleStrokeColor("#ffffff"), circleStrokeWidth(3f)))
                style.addLayer(CircleLayer("device-pin", "device-point").withProperties(circleColor("#4279dd"), circleRadius(8f), circleStrokeColor("#ffffff"), circleStrokeWidth(3f)))
                ready = true; failed = false
            }
        }
    }
    LaunchedEffect(map, ready, place, deviceLocation) {
        val native = map ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val style = native.style ?: return@LaunchedEffect
        val target = LatLng(place.latitude, place.longitude)
        val radius = place.radiusMeters / 6_371_000.0
        val lat = Math.toRadians(place.latitude)
        val lon = Math.toRadians(place.longitude)
        val ring = (0..64).map { step ->
            val bearing = step * 2 * PI / 64
            val y = asin(sin(lat) * cos(radius) + cos(lat) * sin(radius) * cos(bearing))
            val x = lon + atan2(sin(bearing) * sin(radius) * cos(lat), cos(radius) - sin(lat) * sin(y))
            LatLng(Math.toDegrees(y), Math.toDegrees(x))
        }
        style.getSourceAs<GeoJsonSource>("goal-area")?.setGeoJson(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.longitude, it.latitude) })))
        style.getSourceAs<GeoJsonSource>("goal-point")?.setGeoJson(Point.fromLngLat(place.longitude, place.latitude))
        style.getSourceAs<GeoJsonSource>("device-point")?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        if (deviceLocation != null) {
            val device = LatLng(deviceLocation.latitude, deviceLocation.longitude)
            style.getSourceAs<GeoJsonSource>("device-point")?.setGeoJson(Point.fromLngLat(device.longitude, device.latitude))
            if (place.distanceMeters(device.latitude, device.longitude) > 10) {
                native.moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().include(target).include(device).build(), 64))
            } else native.cameraPosition = CameraPosition.Builder().target(target).zoom(16.0).build()
        } else native.cameraPosition = CameraPosition.Builder().target(target).zoom(((if (interactive) 17.0 else 15.0) - log2(place.radiusMeters / 50.0)).coerceIn(10.0, 18.0)).build()
    }
    Box(modifier) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (!ready && !failed) CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), color = MutedPurple, strokeWidth = 2.dp)
        if (failed) Surface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp), color = Color.White) {
            TextButton(onClick = { reload++ }) { Text(stringResource(R.string.map_retry)) }
        }
    }
}
