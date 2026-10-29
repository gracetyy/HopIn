package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.util.UUID

@Composable
fun CategoriesScreen(snapshot: GoalSnapshot, onBack: () -> Unit, onSave: (GoalCategory) -> Unit, onDelete: (String, String?) -> Unit) {
    var editing by remember { mutableStateOf<GoalCategory?>(null) }
    var deleting by remember { mutableStateOf<GoalCategory?>(null) }
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("star") }
    var color by remember { mutableLongStateOf(0xFF806091) }
    var iconSearch by remember { mutableStateOf("") }
    var discardCategory by remember { mutableStateOf(false) }
    fun closeCategory() {
        val category = editing ?: return
        val original = snapshot.categories.firstOrNull { it.id == category.id }
        if (name != (original?.name ?: "") || icon != (original?.iconKey ?: "star") || color != (original?.colorHex ?: 0xFF806091)) discardCategory = true
        else editing = null
    }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeading(stringResource(R.string.catalog_categories), onBack = onBack)
        snapshot.categories.forEach { category ->
            HopCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(category.icon(), null, tint = category.tint())
                    Text(category.displayName(), Modifier.weight(1f).padding(horizontal = 12.dp))
                    IconButton(onClick = { editing = category; iconSearch = ""; name = category.name; icon = category.iconKey; color = category.colorHex }) { Icon(Icons.Rounded.Edit, stringResource(R.string.catalog_edit), tint = MutedPurple) }
                    IconButton(onClick = { deleting = category }, enabled = snapshot.categories.size > 1) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.catalog_delete), tint = MutedPurple) }
                }
                if (snapshot.categories.size == 1) Text(stringResource(R.string.catalog_keep_category), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
            }
        }
        PrimaryAction(stringResource(R.string.catalog_add_category), { editing = GoalCategory(UUID.randomUUID().toString(), "New category"); name = ""; iconSearch = ""; icon = "star"; color = 0xFF806091 }, icon = Icons.Rounded.Add)
    }
    editing?.let { category ->
        AlertDialog(onDismissRequest = { closeCategory() }, title = { Text(stringResource(R.string.catalog_category)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.catalog_name)) }, singleLine = true)
                OutlinedTextField(iconSearch, { iconSearch = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.category_search_icons)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
                val matchingIcons = categoryIcons.filter { option -> iconSearch.isBlank() || context.getString(option.label).contains(iconSearch, ignoreCase = true) || option.key.contains(iconSearch, ignoreCase = true) }
                LazyVerticalGrid(columns = GridCells.Adaptive(68.dp), modifier = Modifier.fillMaxWidth().height(240.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(matchingIcons, key = { it.key }) { option ->
                        Surface(onClick = { icon = option.key }, color = if (icon == option.key) Color(color).copy(alpha = .12f) else Color.Transparent,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), border = if (icon == option.key) androidx.compose.foundation.BorderStroke(2.dp, Color(color)) else null) {
                            Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(option.image, stringResource(option.label), Modifier.size(26.dp), tint = Color(color))
                                Text(stringResource(option.label), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
                if (matchingIcons.isEmpty()) Text(stringResource(R.string.category_icons_empty), color = MutedPurple)
                Text(stringResource(R.string.catalog_color), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(0xFF806091, 0xFF426C9D, 0xFF347366, 0xFFB26B29, 0xFFB45467, 0xFF706A42).forEach { choice ->
                        Surface(onClick = { color = choice }, shape = CircleShape, color = Color(choice), modifier = Modifier.size(40.dp), border = if (color == choice) androidx.compose.foundation.BorderStroke(3.dp, Plum) else null) {
                            if (color == choice) Icon(Icons.Rounded.Check, stringResource(R.string.catalog_selected), Modifier.padding(8.dp), tint = Color.White)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { onSave(category.copy(name = name.trim(), iconKey = icon, colorHex = color)); editing = null }, enabled = name.isNotBlank()) { Text(stringResource(R.string.catalog_save)) } },
            dismissButton = { TextButton(onClick = { closeCategory() }) { Text(stringResource(R.string.catalog_cancel)) } })
    }
    if (discardCategory) AlertDialog(onDismissRequest = { discardCategory = false },
        title = { Text(stringResource(R.string.editor_discard_title)) },
        text = { Text(stringResource(R.string.editor_discard_message)) },
        confirmButton = { TextButton(onClick = { discardCategory = false; editing = null }) { Text(stringResource(R.string.editor_discard)) } },
        dismissButton = { TextButton(onClick = { discardCategory = false }) { Text(stringResource(R.string.editor_keep_editing)) } })
    deleting?.let { category ->
        val used = snapshot.goals.any { it.category.id == category.id }
        var replacement by remember(category.id) { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.catalog_delete_category)) }, text = {
            Column { Text(stringResource(if (used) R.string.catalog_choose_replacement else R.string.catalog_delete_confirm))
                if (used) snapshot.categories.filterNot { it.id == category.id }.forEach { target ->
                    Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(replacement == target.id, { replacement = target.id }); Text(target.displayName()) }
                }
            }
        }, confirmButton = { TextButton(onClick = { onDelete(category.id, replacement); deleting = null }, enabled = !used || replacement != null) { Text(stringResource(R.string.catalog_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.catalog_cancel)) } })
    }
}

@Composable
fun SavedPlacesScreen(snapshot: GoalSnapshot, onBack: () -> Unit, onDelete: (String) -> Unit, onPickPlace: (String?, Place?) -> Unit) {
    var deleting by remember { mutableStateOf<SavedPlace?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeading(stringResource(R.string.catalog_places), onBack = onBack)
        if (snapshot.savedPlaces.isEmpty()) EmptyState(stringResource(R.string.catalog_places_empty), stringResource(R.string.catalog_places_empty_detail), Icons.Rounded.BookmarkBorder)
        snapshot.savedPlaces.forEach { saved -> key(saved.id) { HopCard(Modifier.fillMaxWidth().clickable { onPickPlace(saved.id, saved.place) }) {
            MapPreview(saved.place, Modifier.fillMaxWidth().height(136.dp), onOpen = { onPickPlace(saved.id, saved.place) }, showLocate = false)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(saved.place.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.catalog_radius, saved.place.radiusMeters), color = MutedPurple)
                }
                IconButton(onClick = { onPickPlace(saved.id, saved.place) }) { Icon(Icons.Rounded.Edit, stringResource(R.string.catalog_edit), tint = MutedPurple) }
                IconButton(onClick = { deleting = saved }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.catalog_delete), tint = MutedPurple) }
            }
        } } }
        PrimaryAction(stringResource(R.string.catalog_add_place), { onPickPlace(null, null) }, icon = Icons.Rounded.Add)
    }
    deleting?.let { saved -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.catalog_delete_place)) },
        text = { Text(stringResource(R.string.catalog_delete_confirm)) }, confirmButton = { TextButton(onClick = { onDelete(saved.id); deleting = null }) { Text(stringResource(R.string.catalog_delete)) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.catalog_cancel)) } }) }
}
