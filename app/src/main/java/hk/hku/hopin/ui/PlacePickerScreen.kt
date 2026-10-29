package hk.hku.hopin.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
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
import kotlinx.coroutines.delay
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

@Composable
fun PlacePickerScreen(initial: Place?, savedPlaces: List<SavedPlace>, onBack: () -> Unit,
    requestLocation: (() -> Unit) -> Unit, currentLocation: suspend () -> LocationEvidence,
    onSelect: (Place, Boolean) -> Unit, allowCatalogSave: Boolean = true,
    onDismissReady: ((() -> Unit) -> Unit)? = null) {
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
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val dirty = latitude != fallback.latitude || longitude != fallback.longitude ||
        name != initial?.name.orEmpty() || radius != (initial?.radiusMeters ?: GoalDefaults.RADIUS_METERS).toString() ||
        chosen != (initial != null) || save || query.isNotBlank()
    val close: () -> Unit = { if (dirty) confirmDiscard = true else onBack() }
    SideEffect { onDismissReady?.invoke(close) }
    BackHandler(onBack = close)
    val search = remember { PlaceSearch() }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val mapPlace = Place(name.ifBlank { fallback.name }, latitude, longitude, radius.toIntOrNull()?.takeIf { it > 0 } ?: GoalDefaults.RADIUS_METERS)
    LaunchedEffect(query) {
        results = null; searchError = false
        if (query.isBlank()) { searching = false; return@LaunchedEffect }
        searching = true
        delay(300)
        try { results = search.search(query, mapPlace) }
        catch (failure: Exception) { if (failure is CancellationException) throw failure; searchError = true }
        finally { searching = false }
    }
    fun choose(place: Place) {
        latitude = place.latitude; longitude = place.longitude; name = place.name
        radius = place.radiusMeters.toString(); chosen = true; query = ""; results = null; tab = 0; keyboard?.hide()
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.map_choose_place), style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("place-search"), singleLine = true,
            label = { Text(stringResource(R.string.map_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (searching) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.map_clear_search)) }
            }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }))
        if (searchError) Text(stringResource(R.string.map_search_error), color = MaterialTheme.colorScheme.error)
        if (results?.isEmpty() == true) Text(stringResource(R.string.map_no_results), color = MutedPurple)
        results?.takeIf { it.isNotEmpty() }?.let { found ->
            LazyColumn(Modifier.heightIn(max = 180.dp).testTag("place-suggestions")) {
                items(found) { result -> ListItem(headlineContent = { Text(result.place.name) }, supportingContent = { Text(result.address) },
                    leadingContent = { Icon(Icons.Rounded.Place, null) }, modifier = Modifier.clickable { choose(result.place) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(tab == 0, { tab = 0 }, { Text(stringResource(R.string.map_tab)) },
                colors = FilterChipDefaults.filterChipColors(containerColor = Color.White, selectedContainerColor = Golden, selectedLabelColor = Plum))
            FilterChip(tab == 1, { tab = 1 }, { Text(stringResource(R.string.map_saved)) },
                colors = FilterChipDefaults.filterChipColors(containerColor = Color.White, selectedContainerColor = Golden, selectedLabelColor = Plum))
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                requestLocation {
                    scope.launch {
                        locating = true; error = null
                        try {
                            val fix = currentLocation(); latitude = fix.latitude; longitude = fix.longitude
                            chosen = true; tab = 0; name = ""; query = ""; keyboard?.hide()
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
        Box(Modifier.fillMaxWidth().weight(1f)) {
            // Keep the native map and camera alive while browsing saved places.
            Column(Modifier.fillMaxSize()) {
                Text(stringResource(R.string.map_tap_hint), Modifier.padding(bottom = 8.dp), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
                PlaceMap(mapPlace, Modifier.fillMaxWidth().weight(1f), onMapLongPress = { lat, lon ->
                    latitude = lat; longitude = lon; chosen = true; name = ""; query = ""; keyboard?.hide()
                }, onRadiusChange = { radius = it.toString() })
            }
            if (tab == 1) Surface(Modifier.matchParentSize(), color = MaterialTheme.colorScheme.background) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (savedPlaces.isEmpty()) item { Text(stringResource(R.string.map_saved_empty), Modifier.padding(16.dp)) }
                    items(savedPlaces, key = { it.id }) { saved -> ListItem(headlineContent = { Text(saved.place.name) },
                        supportingContent = { Text(stringResource(R.string.map_radius_value, saved.place.radiusMeters)) },
                        leadingContent = { Icon(Icons.Rounded.Bookmark, null) }, modifier = Modifier.clickable { choose(saved.place) }) }
                }
            }
        }
        error?.let { Notice(stringResource(it.label()), error = true) }
        if (query.isBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.weight(2f).testTag("place-name"), singleLine = true,
                    label = { Text(stringResource(R.string.map_optional_name)) })
                OutlinedTextField(radius, { radius = it }, Modifier.weight(1f).testTag("place-radius"), singleLine = true,
                    label = { Text(stringResource(R.string.map_radius_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }))
            }
            if (allowCatalogSave) Row(Modifier.fillMaxWidth().clickable { save = !save }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(save, { save = it }); Text(stringResource(R.string.map_save_place))
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryAction(stringResource(R.string.map_use_place), {
            onSelect(Place(name.trim().ifBlank { "%.5f, %.5f".format(java.util.Locale.ROOT, latitude, longitude) }, latitude, longitude, radius.toInt()), save)
        }, enabled = chosen && (radius.toIntOrNull() ?: 0) > 0, icon = Icons.Rounded.Check)
    }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false },
        title = { Text(stringResource(R.string.editor_discard_title)) },
        text = { Text(stringResource(R.string.editor_discard_message)) },
        confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }) { Text(stringResource(R.string.editor_discard)) } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.editor_keep_editing)) } })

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
