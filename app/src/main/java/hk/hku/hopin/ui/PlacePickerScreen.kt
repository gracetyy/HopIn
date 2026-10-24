package hk.hku.hopin.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.data.PlaceSearch
import hk.hku.hopin.data.PlaceSearchResult
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun PlacePickerScreen(initial: Place?, savedPlaces: List<SavedPlace>, onBack: () -> Unit,
    requestLocation: (() -> Unit) -> Unit, currentLocation: suspend () -> LocationEvidence,
    onSelect: (Place, Boolean) -> Unit, allowCatalogSave: Boolean = true) {
    val fallback = initial ?: savedPlaces.firstOrNull()?.place ?: Place("HKU", 22.2830, 114.1371)
    var latitude by rememberSaveable { mutableDoubleStateOf(fallback.latitude) }
    var longitude by rememberSaveable { mutableDoubleStateOf(fallback.longitude) }
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var radius by rememberSaveable { mutableStateOf((initial?.radiusMeters ?: GoalDefaults.RADIUS_METERS).toString()) }
    var chosen by rememberSaveable { mutableStateOf(initial != null) }
    var query by rememberSaveable { mutableStateOf("") }
    var save by rememberSaveable { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<PlaceSearchResult>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<AppError?>(null) }
    var searchError by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val search = remember { PlaceSearch() }
    val scope = rememberCoroutineScope()
    val mapPlace = Place(name.ifBlank { fallback.name }, latitude, longitude, radius.toIntOrNull()?.takeIf { it > 0 } ?: GoalDefaults.RADIUS_METERS)
    fun choose(place: Place) {
        latitude = place.latitude; longitude = place.longitude; name = place.name
        radius = place.radiusMeters.toString(); chosen = true; results = null; tab = 0
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        PageHeading(stringResource(R.string.map_choose_place), onBack = onBack)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                label = { Text(stringResource(R.string.map_search_hint)) })
            IconButton(onClick = {
                scope.launch {
                    searching = true; searchError = false
                    try { results = search.search(query, mapPlace) }
                    catch (failure: Exception) { if (failure is CancellationException) throw failure; searchError = true }
                    finally { searching = false }
                }
            }, enabled = query.isNotBlank() && !searching) {
                if (searching) CircularProgressIndicator(Modifier.size(22.dp))
                else Icon(Icons.Rounded.Search, stringResource(R.string.map_search))
            }
        }
        if (searchError) Text(stringResource(R.string.map_search_error), color = MaterialTheme.colorScheme.error)
        if (results?.isEmpty() == true) Text(stringResource(R.string.map_no_results), color = MutedPurple)
        results?.takeIf { it.isNotEmpty() }?.let { found ->
            LazyColumn(Modifier.heightIn(max = 180.dp)) {
                items(found) { result -> ListItem(headlineContent = { Text(result.place.name) }, supportingContent = { Text(result.address) },
                    leadingContent = { Icon(Icons.Rounded.Place, null) }, modifier = Modifier.clickable { choose(result.place) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(tab == 0, { tab = 0 }, { Text(stringResource(R.string.map_tab)) })
            FilterChip(tab == 1, { tab = 1 }, { Text(stringResource(R.string.map_saved)) })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                requestLocation {
                    scope.launch {
                        locating = true; error = null
                        try {
                            val fix = currentLocation(); latitude = fix.latitude; longitude = fix.longitude
                            chosen = true; tab = 0
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = if (failure is SecurityException) AppError.PERMISSION else AppError.LOCATION
                        } finally { locating = false }
                    }
                }
            }, enabled = !locating) {
                if (locating) CircularProgressIndicator(Modifier.size(22.dp))
                else Icon(Icons.Rounded.MyLocation, stringResource(R.string.current_location))
            }
        }
        if (tab == 0) {
            Text(stringResource(R.string.map_tap_hint), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
            PlaceMap(mapPlace, Modifier.fillMaxWidth().weight(1f), onMapTap = { lat, lon ->
                latitude = lat; longitude = lon; chosen = true
            })
        } else {
            LazyColumn(Modifier.weight(1f)) {
                if (savedPlaces.isEmpty()) item { Text(stringResource(R.string.map_saved_empty), Modifier.padding(16.dp)) }
                items(savedPlaces, key = { it.id }) { saved -> ListItem(headlineContent = { Text(saved.place.name) },
                    supportingContent = { Text(stringResource(R.string.map_radius_value, saved.place.radiusMeters)) },
                    leadingContent = { Icon(Icons.Rounded.Bookmark, null) }, modifier = Modifier.clickable { choose(saved.place) }) }
            }
        }
        error?.let { Notice(stringResource(it.label()), error = true) }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.place_name)) })
        OutlinedTextField(radius, { radius = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.radius)) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        if (allowCatalogSave) Row(Modifier.fillMaxWidth().clickable { save = !save }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(save, { save = it }); Text(stringResource(R.string.map_save_place))
        }
        PrimaryAction(stringResource(R.string.map_use_place), {
            onSelect(Place(name.trim(), latitude, longitude, radius.toInt()), save)
        }, enabled = chosen && name.isNotBlank() && (radius.toIntOrNull() ?: 0) > 0, icon = Icons.Rounded.Check)
    }
}

@Composable
fun LocationMapScreen(place: Place, locateOnOpen: Boolean, onBack: () -> Unit,
    requestLocation: (() -> Unit) -> Unit, currentLocation: suspend () -> LocationEvidence) {
    var fix by remember { mutableStateOf<LocationEvidence?>(null) }
    var locating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<AppError?>(null) }
    val scope = rememberCoroutineScope()
    val locate: () -> Unit = {
        requestLocation {
            scope.launch {
                locating = true; error = null; fix = null
                try { fix = currentLocation() }
                catch (failure: Exception) { if (failure is CancellationException) throw failure; error = if (failure is SecurityException) AppError.PERMISSION else AppError.LOCATION }
                finally { locating = false }
            }
        }
    }
    LaunchedEffect(Unit) { if (locateOnOpen) locate() }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHeading(place.name, onBack = onBack)
        PlaceMap(place, Modifier.fillMaxWidth().weight(1f), deviceLocation = fix)
        Text(stringResource(R.string.map_radius_value, place.radiusMeters), color = MutedPurple)
        fix?.let { Text(stringResource(R.string.location_distance, place.distanceMeters(it.latitude, it.longitude).toInt(), it.accuracyMeters.toInt())) }
        error?.let { Notice(stringResource(it.label()), error = true) }
        PrimaryAction(stringResource(if (locating) R.string.checking_location else R.string.current_location), locate, enabled = !locating, icon = Icons.Rounded.MyLocation)
    }
}
