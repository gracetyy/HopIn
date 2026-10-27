package hk.hku.hopin.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import hk.hku.hopin.HopInApplication
import hk.hku.hopin.MainActivity
import hk.hku.hopin.R
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.domain.Occurrence
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

data class GoalReminder(
    val id: String,
    val occurrenceId: String,
    val title: String,
    val placeName: String,
    val scheduledAt: Instant,
    val read: Boolean = false,
)

class GoalReminders(private val context: Context) {
    private val preferences = context.getSharedPreferences("goal_reminders", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val state = MutableStateFlow(readInbox())
    val inbox = state.asStateFlow()

    init {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun markRead(id: String) {
        saveInbox(state.value.map { if (it.id == id) it.copy(read = true) else it })
        notifications.cancel(id.hashCode())
    }

    fun refresh() = sync((context.applicationContext as HopInApplication).goals.snapshot.value)

    fun clear() {
        state.value.forEach { notifications.cancel(it.id.hashCode()) }
        alarms.cancel(alarmIntent())
        saveInbox(emptyList())
    }

    /** Updates the single next alarm whenever goals or completion state change. */
    fun sync(snapshot: GoalSnapshot) {
        val now = Instant.now()
        val reconciled = reconcileReminders(snapshot, state.value, now)
        val currentById = reconciled.associateBy { it.id }
        state.value.filter { currentById[it.id] != it }.forEach { old ->
            val current = currentById[old.id]
            if (current == null || current.read) notifications.cancel(old.id.hashCode()) else post(current)
        }
        if (reconciled != state.value) saveInbox(reconciled)
        val sent = reconciled.mapTo(mutableSetOf()) { it.occurrenceId }
        val candidates = reminderCandidates(snapshot, now, sent)
        candidates.filter { !it.opensAt.isAfter(now) }.forEach { occurrence ->
            val item = GoalReminder(occurrence.id, occurrence.id, occurrence.goal.title, occurrence.goal.place.name, occurrence.scheduledAt)
            saveInbox(listOf(item) + state.value.filterNot { it.id == item.id })
            post(item)
        }
        val next = candidates.filter { it.opensAt.isAfter(now) }.minByOrNull { it.opensAt }
        val pending = alarmIntent()
        alarms.cancel(pending)
        next?.let { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.opensAt.toEpochMilli(), pending) }

    }

    private fun post(item: GoalReminder) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(context, MainActivity::class.java)
            .setData(Uri.Builder().scheme("hopin").authority("occurrence").appendPath(item.occurrenceId).build())
            .putExtra(EXTRA_OCCURRENCE_ID, item.occurrenceId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        notifications.notify(item.id.hashCode(), NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(item.title)
            .setContentText(context.getString(R.string.notification_checkin_at, item.placeName))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build())
    }

    private fun alarmIntent() = PendingIntent.getBroadcast(context, 0,
        Intent(context, GoalReminderReceiver::class.java).setAction(ACTION_REMIND),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun readInbox(): List<GoalReminder> {
        val json = JSONArray(preferences.getString("inbox", "[]"))
        return (0 until json.length()).map { index ->
            val item = json.getJSONObject(index)
            GoalReminder(item.getString("id"), item.getString("occurrenceId"), item.getString("title"),
                item.getString("placeName"), Instant.parse(item.getString("scheduledAt")), item.optBoolean("read"))
        }
    }

    private fun saveInbox(items: List<GoalReminder>) {
        val json = JSONArray()
        items.forEach { item -> json.put(JSONObject().put("id", item.id).put("occurrenceId", item.occurrenceId)
            .put("title", item.title).put("placeName", item.placeName).put("scheduledAt", item.scheduledAt.toString()).put("read", item.read)) }
        preferences.edit().putString("inbox", json.toString()).apply()
        state.value = items
    }

    companion object {
        const val EXTRA_OCCURRENCE_ID = "hk.hku.hopin.OCCURRENCE_ID"
        private const val CHANNEL = "goal_reminders"
        private const val ACTION_REMIND = "hk.hku.hopin.REMIND"
    }
}

class GoalReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as HopInApplication
        app.applicationScope.launch {
            try {
                val status = app.auth.status.first { it !is hk.hku.hopin.data.AuthStatus.Loading }
                if (status is hk.hku.hopin.data.AuthStatus.SignedIn) {
                    app.goalsForUser(status.userId).refresh(app.clock.instant(), app.clock.instant().atZone(app.clock.zone).toLocalDate())
                    app.reminders.refresh()
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                // Retain the last known reminder state so a network failure can be retried.
            } finally {
                pending.finish()
            }
        }
    }
}



