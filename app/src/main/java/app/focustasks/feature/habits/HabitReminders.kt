package app.focustasks.feature.habits

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.AppPermission
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.core.runAsync
import app.focustasks.data.db.HabitEntity
import app.focustasks.domain.habits.HabitRules
import app.focustasks.domain.habits.ReminderTimes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer

/** Keeps one alarm per habit reminder, for its next due time. Call [sync] after anything that moves them. */
class HabitReminders(private val container: AppContainer) {
    private val context get() = container.context
    private val alarms get() = context.getSystemService<AlarmManager>()!!
    private val mutex = Mutex()

    /** "habitId/minute" of the alarms that are set, so that stale ones can be cancelled. */
    private val scheduled by lazy {
        container.stores.create("habit_alarms", SetSerializer(String.serializer()), emptySet())
    }

    suspend fun sync(): Unit = mutex.withLock {
        val time = container.time
        val wanted = mutableMapOf<String, Long>()
        container.habits.observeActive().first().forEach { (habit, reminders) ->
            val enabled = reminders.filter { it.enabled }
            if (enabled.isEmpty()) return@forEach
            val done = HabitRules.doneDays(
                habit,
                container.habits.observeCheckIns(habit.id).first(),
                container.overrides.millisPerMinute,
            )
            enabled.forEach { reminder ->
                ReminderTimes.next(habit, reminder.minuteOfDay, time.nowMillis(), time.zone(), time.dayStartMinutes(), done)
                    ?.let { wanted["${habit.id}/${reminder.minuteOfDay}"] = it }
            }
        }
        (scheduled.data.first() - wanted.keys).forEach(::cancel)
        wanted.forEach { (key, at) -> set(key, at) }
        scheduled.update { wanted.keys.toSet() }
        Unit
    }

    suspend fun cancelAll(): Unit = mutex.withLock {
        scheduled.data.first().forEach(::cancel)
        scheduled.update { emptySet() }
        Unit
    }

    private fun alarmIntent(key: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, HabitReminderReceiver::class.java).setData(Uri.parse("$URI_PREFIX$key")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission")
    private fun set(key: String, at: Long) {
        if (AppPermission.EXACT_ALARMS.isGranted(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(key))
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(key))
        }
    }

    private fun cancel(key: String) = alarms.cancel(alarmIntent(key))

    @SuppressLint("MissingPermission")
    fun show(habit: HabitEntity) {
        if (!AppPermission.NOTIFICATIONS.isGranted(context)) return
        val done = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, HabitReminderReceiver::class.java).setAction(ACTION_DONE).setData(Uri.parse("$URI_PREFIX${habit.id}")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, Channels.HABIT_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(habit.name)
            .setContentText(habit.note.ifBlank { context.getString(R.string.habit_reminder_text) })
            .setContentIntent(DeepLink.Habit(habit.id).pendingIntent(context))
            .setAutoCancel(true)
            .addAction(R.drawable.ic_check, context.getString(R.string.habit_mark_done), done)
            .build()
        NotificationManagerCompat.from(context).notify(TAG, habit.id.toInt(), notification)
    }

    fun dismiss(habitId: Long) = NotificationManagerCompat.from(context).cancel(TAG, habitId.toInt())

    companion object {
        const val TAG = "habit"
        const val ACTION_DONE = "app.focustasks.habit.DONE"
        private const val URI_PREFIX = "focustasks://habit-reminder/"
    }
}

/** A reminder alarm went off, or "Mark done" was tapped on its notification. */
class HabitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.data?.pathSegments?.firstOrNull()?.toLongOrNull() ?: return
        val container = context.appContainer
        runAsync(container.appScope) {
            val module = container.habitsModule
            if (intent.action == HabitReminders.ACTION_DONE) {
                module.service.complete(habitId, container.time.today())
                module.reminders.dismiss(habitId)
            } else {
                module.service.onReminder(habitId)
                module.reminders.sync()
            }
        }
    }
}
