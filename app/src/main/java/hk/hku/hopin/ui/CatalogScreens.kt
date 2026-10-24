package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeading(stringResource(R.string.catalog_categories), onBack = onBack)
        snapshot.categories.forEach { category ->
            HopCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(category.icon(), null, tint = Plum)
                    Text(category.displayName(), Modifier.weight(1f).padding(horizontal = 12.dp))
                    IconButton(onClick = { editing = category; name = category.name; icon = category.iconKey }) { Icon(Icons.Rounded.Edit, stringResource(R.string.catalog_edit)) }
                    IconButton(onClick = { deleting = category }, enabled = snapshot.categories.size > 1) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.catalog_delete)) }
                }
                if (snapshot.categories.size == 1) Text(stringResource(R.string.catalog_keep_category), color = MutedPurple, style = MaterialTheme.typography.bodySmall)
            }
        }
        PrimaryAction(stringResource(R.string.catalog_add_category), { editing = GoalCategory(UUID.randomUUID().toString(), "New category"); name = ""; icon = "star" }, icon = Icons.Rounded.Add)
    }
    editing?.let { category ->
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(stringResource(R.string.catalog_category)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.catalog_name)) }, singleLine = true)
                Row { listOf("study", "fitness", "work", "star", "heart", "place").forEach { key ->
                    IconButton(onClick = { icon = key }, modifier = Modifier.size(40.dp)) { Icon(GoalCategory("icon", "Icon", key).icon(), key, tint = if (icon == key) ActiveGold else Plum) }
                } }
            }
        }, confirmButton = { TextButton(onClick = { onSave(category.copy(name = name.trim(), iconKey = icon)); editing = null }, enabled = name.isNotBlank()) { Text(stringResource(R.string.catalog_save)) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.catalog_cancel)) } })
    }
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
fun SavedPlacesScreen(snapshot: GoalSnapshot, onBack: () -> Unit, onSave: (SavedPlace) -> Unit, onDelete: (String) -> Unit, onPickPlace: (String?, Place?) -> Unit) {
    var editing by remember { mutableStateOf<SavedPlace?>(null) }
    var deleting by remember { mutableStateOf<SavedPlace?>(null) }
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeading(stringResource(R.string.catalog_places), onBack = onBack)
        if (snapshot.savedPlaces.isEmpty()) EmptyState(stringResource(R.string.catalog_places_empty), stringResource(R.string.catalog_places_empty_detail), Icons.Rounded.BookmarkBorder)
        snapshot.savedPlaces.forEach { saved -> HopCard(Modifier.fillMaxWidth()) {
            Text(saved.place.name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.catalog_radius, saved.place.radiusMeters), color = MutedPurple)
            Row {
                TextButton(onClick = { editing = saved; name = saved.place.name }) { Text(stringResource(R.string.catalog_rename)) }
                TextButton(onClick = { onPickPlace(saved.id, saved.place) }) { Text(stringResource(R.string.catalog_edit_location)) }
                TextButton(onClick = { deleting = saved }) { Text(stringResource(R.string.catalog_delete)) }
            }
        } }
        PrimaryAction(stringResource(R.string.catalog_add_place), { onPickPlace(null, null) }, icon = Icons.Rounded.Add)
    }
    editing?.let { saved -> AlertDialog(onDismissRequest = { editing = null }, title = { Text(stringResource(R.string.catalog_rename)) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.catalog_name)) }) },
        confirmButton = { TextButton(onClick = { onSave(saved.copy(place = saved.place.copy(name = name.trim()))); editing = null }, enabled = name.isNotBlank()) { Text(stringResource(R.string.catalog_save)) } },
        dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.catalog_cancel)) } }) }
    deleting?.let { saved -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.catalog_delete_place)) },
        text = { Text(stringResource(R.string.catalog_delete_confirm)) }, confirmButton = { TextButton(onClick = { onDelete(saved.id); deleting = null }) { Text(stringResource(R.string.catalog_delete)) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.catalog_cancel)) } }) }
}
