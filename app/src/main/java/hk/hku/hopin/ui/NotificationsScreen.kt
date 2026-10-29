package hk.hku.hopin.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.net.Uri
import hk.hku.hopin.HopInApplication
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import hk.hku.hopin.R
import hk.hku.hopin.platform.GoalReminder
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import java.time.ZoneId

@Composable
fun NotificationsScreen(items: List<GoalReminder>, onBack: () -> Unit, onOpen: (GoalReminder) -> Unit) {
    val context = LocalContext.current
    fun allowed() = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    var enabled by remember { mutableStateOf(allowed()) }
    val reminders = (context.applicationContext as HopInApplication).reminders
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { enabled = allowed() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { enabled = allowed(); reminders.reschedule() }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageHeading(stringResource(R.string.notifications), onBack = onBack) }
        item {
            HopCard {
                TextButton(onClick = {
                    if (!enabled && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                        !context.getSharedPreferences("preferences", 0).getBoolean("notification_requested", false)) {
                        context.getSharedPreferences("preferences", 0).edit().putBoolean("notification_requested", true).apply()
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text(stringResource(if (enabled) R.string.notification_settings else R.string.notification_enable)) }
            }
        }
        if (items.isEmpty()) item { EmptyState(stringResource(R.string.notifications), stringResource(R.string.notification_empty), Icons.Rounded.Notifications) }
        items(items, key = { it.id }) { item ->
            Surface(onClick = { onOpen(item) }, color = if (item.read) androidx.compose.ui.graphics.Color.White else SoftPurple,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!item.read) Text(stringResource(R.string.notification_unread), color = MutedPurple, style = MaterialTheme.typography.labelMedium)
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    Text(item.placeName, color = MutedPurple)
                    Text(dateLabel(item.scheduledAt.atZone(ZoneId.systemDefault()).toLocalDate()) + " · " + timeLabel(item.scheduledAt, ZoneId.systemDefault()), color = MutedPurple)
                }
            }
        }
    }
}
