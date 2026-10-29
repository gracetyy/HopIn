package hk.hku.hopin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import hk.hku.hopin.R
import hk.hku.hopin.domain.Occurrence
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*

@Composable
internal fun HistoryResultDialog(occurrence: Occurrence, state: MainState, onClose: () -> Unit) {
    val completion = state.snapshot.completions.firstOrNull { it.occurrence.id == occurrence.id }
    val success = completion != null
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(24.dp), color = Color.White) {
            Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(48.dp).background(if (success) SoftGreen else SoftRose, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (success) Icons.Rounded.Check else Icons.Rounded.Schedule, null, tint = if (success) GoodGreen else MutedPurple)
                    }
                    Text(stringResource(R.string.checkin_visual_result), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
                }
                completion?.evidence?.photoPath?.let { PhotoImage(it, Modifier.fillMaxWidth().height(160.dp), occurrence.goal.category.icon()) }
                Text(stringResource(if (success) R.string.success_title else R.string.issue_closed), style = MaterialTheme.typography.headlineSmall)
                if (success) Text(stringResource(R.string.success_description), color = MutedPurple)
                Text(occurrence.goal.title, style = MaterialTheme.typography.titleMedium)
                HistoryResultDetail(Icons.Rounded.Schedule,
                    dateLabel(occurrence.date) + " · " + timeLabel(occurrence.scheduledAt, occurrence.goal.zoneId),
                    stringResource(R.string.window_description, timeLabel(occurrence.opensAt, occurrence.goal.zoneId), timeLabel(occurrence.closesAt, occurrence.goal.zoneId)))
                HistoryResultDetail(Icons.Rounded.Place, occurrence.goal.place.name,
                    stringResource(if (occurrence.goal.requirePhoto) R.string.photo_required else R.string.photo_optional))
            }
        }
    }
}

@Composable
private fun HistoryResultDetail(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, description: String) {
    Surface(color = Lavender, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(28.dp), tint = MutedPurple)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, color = MutedPurple, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
