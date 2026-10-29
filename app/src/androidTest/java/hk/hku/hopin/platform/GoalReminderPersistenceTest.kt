package hk.hku.hopin.platform

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test

class GoalReminderPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val token = UUID.randomUUID().toString()
    private val context = object : ContextWrapper(target) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            target.getSharedPreferences("reminder-test-$token-$name", mode)
    }
    private val owner = "reminder-owner-$token"
    private val accounts get() = context.getSharedPreferences("active_account", Context.MODE_PRIVATE)
    private val plan get() = context.getSharedPreferences("goal_reminders", Context.MODE_PRIVATE)
    private val manager get() = target.getSystemService(NotificationManager::class.java)
    private val scheduled = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES)
    private val before = scheduled.minusSeconds(3600)
    private val due = scheduled.minusSeconds(10 * 60)
    private val goal = Goal(id = "reminder-goal-$token", title = "Library study reminder",
        category = GoalCategory.STUDY, place = Place("HKU library", 22.283, 114.137),
        startDate = scheduled.atZone(ZoneOffset.UTC).toLocalDate(),
        time = scheduled.atZone(ZoneOffset.UTC).toLocalTime(), zoneId = ZoneOffset.UTC,
        minutesBefore = 5, minutesAfter = 60, reminderMinutesBefore = 15)
    private val occurrence get() = goal.occurrence(goal.startDate)
    private fun instance(at: Instant) = GoalReminders(context, Clock.fixed(at, ZoneOffset.UTC))

    @Before fun prepareAccountAndPermission() {
        accounts.edit().putString("user_id", owner).commit()
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant ${target.packageName} ${Manifest.permission.POST_NOTIFICATIONS}")
    }

    @After fun clearFixture() {
        instance(due).clear()
        accounts.edit().clear().commit()
        plan.edit().clear().commit()
    }

    @Test fun freshInstanceDeliversSavedScheduleOnceWithMeaningfulNotification() {
        val first = instance(before)
        first.sync(GoalSnapshot(goals = listOf(goal)))
        assertTrue(first.inbox.value.isEmpty())
        assertEquals(owner, plan.getString("owner", null))
        assertEquals(goal.id, JSONArray(plan.getString("goals", "[]")).getJSONObject(0).getString("id"))
        assertTrue(shell("dumpsys alarm").contains(GoalReminders.ACTION_REMIND))

        val restarted = instance(due)
        restarted.reschedule()
        assertEquals(listOf(occurrence.id), restarted.inbox.value.map { it.occurrenceId })
        val posted = manager.activeNotifications.single { it.id == occurrence.id.hashCode() }.notification
        assertEquals(target.getString(R.string.notification_time_to_check_in, goal.title),
            posted.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(posted.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains(goal.place.name))

        restarted.reschedule()
        val restartedAgain = instance(due)
        restartedAgain.reschedule()
        assertEquals(1, restartedAgain.inbox.value.count { it.occurrenceId == occurrence.id })
        assertEquals(1, manager.activeNotifications.count { it.id == occurrence.id.hashCode() })
    }

    @Test fun completionAndDisabledReminderStaySilentAfterRestart() {
        val completion = Completion(occurrence, CheckInEvidence(due, null))
        instance(before).sync(GoalSnapshot(goals = listOf(goal), completions = listOf(completion)))
        assertEquals(occurrence.id, JSONArray(plan.getString("completed", "[]")).getString(0))
        instance(due).reschedule()
        assertTrue(instance(due).inbox.value.isEmpty())
        assertFalse(manager.activeNotifications.any { it.id == occurrence.id.hashCode() })

        instance(before).sync(GoalSnapshot(goals = listOf(goal.copy(reminderEnabled = false))))
        instance(due).reschedule()
        assertTrue(instance(due).inbox.value.isEmpty())
        assertFalse(manager.activeNotifications.any { it.id == occurrence.id.hashCode() })
    }

    @Test fun signOutClearsPersistedPlanAndOwnerMismatchPreventsDelivery() {
        instance(before).sync(GoalSnapshot(goals = listOf(goal)))
        accounts.edit().putString("user_id", "another-owner-$token").commit()
        instance(due).reschedule()
        assertTrue(instance(due).inbox.value.isEmpty())
        assertFalse(manager.activeNotifications.any { it.id == occurrence.id.hashCode() })

        accounts.edit().putString("user_id", owner).commit()
        instance(before).clear()
        assertFalse(plan.contains("owner"))
        assertFalse(plan.contains("goals"))
        assertFalse(plan.contains("completed"))
        accounts.edit().remove("user_id").commit()
        instance(due).reschedule()
        assertTrue(instance(due).inbox.value.isEmpty())
        assertFalse(manager.activeNotifications.any { it.id == occurrence.id.hashCode() })
    }

    @Test fun exactAlarmPermissionReflectsPlatformAccess() {
        val expected = Build.VERSION.SDK_INT < 31 || target.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        assertEquals(expected, instance(before).exactAlarmsAllowed())
        instance(before).sync(GoalSnapshot(goals = listOf(goal)))
        assertTrue(shell("dumpsys alarm").contains(GoalReminders.ACTION_REMIND))
    }

    private fun shell(command: String): String = instrumentation.uiAutomation.executeShellCommand(command)
        .use { descriptor -> android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() } }
}
