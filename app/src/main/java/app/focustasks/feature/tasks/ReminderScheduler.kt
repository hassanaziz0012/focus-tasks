package app.focustasks.feature.tasks

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.AppPermission
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.core.runAsync
import app.focustasks.core.ui.formatDay
import app.focustasks.core.ui.formatDuration
import app.focustasks.core.ui.formatTime
import app.focustasks.data.db.TaskReminderEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.TaskObserver
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.remainingEstimateMinutes
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Task reminders and the daily plan and review. The database is the only state: one alarm is armed for the next
 * reminder, and when it rings (or after a boot, an update or a clock change) everything that is due is shown.
 * So a lost alarm is repaired by the next [resync], and there is no limit to the number of reminders.
 */
class ReminderScheduler(private val container: AppContainer) : TaskObserver {
    private val context: Context get() = container.context
    private val alarms: AlarmManager get() = context.getSystemService<AlarmManager>()!!
    private val notifications get() = NotificationManagerCompat.from(context)
    private val mutex = Mutex()

    /** Shows what is due, clears what is outdated and arms all alarms again. Safe to call at any time. */
    suspend fun resync() {
        removeOutdated()
        fireDue()
        armDaily()
    }

    /** Removes all alarms and task notifications. [resync] brings back what is still right. */
    suspend fun clear() = mutex.withLock {
        listOf(ACTION_REMINDERS, ACTION_DAILY_PLAN, ACTION_DAILY_REVIEW).forEach { alarms.cancel(broadcast(it)) }
        notifications.activeNotifications.filter { it.tag == TAG }.forEach { notifications.cancel(it.tag, it.id) }
    }

    override suspend fun onTasksChanged(taskIds: Set<Long>) {
        if (taskIds.isEmpty()) removeOutdated() else taskIds.forEach { clearIfDone(it) }
        fireDue(edited = taskIds)
    }

    /**
     * Shows the reminders whose time has come and arms the alarm for the next one. Editing a task can leave it with
     * a reminder in the past; for [edited] tasks that is not news, so it is only marked as done.
     */
    suspend fun fireDue(edited: Set<Long> = emptySet()) = mutex.withLock {
        val now = container.time.nowMillis()
        val (due, ahead) = container.tasks.pendingReminders().partition { triggerAt(it) <= now }
        due.groupBy { it.taskId }.forEach { (taskId, reminders) ->
            val latest = reminders.maxBy(::triggerAt)
            val late = now - triggerAt(latest)
            val limit = if (taskId in edited) EDITED_LIMIT_MILLIS else LATE_LIMIT_MILLIS
            if (late <= limit) container.tasks.getTask(taskId)?.let { showReminder(it, latest) }
            reminders.forEach { container.tasks.updateReminder(it.copy(firedAt = now, snoozedUntil = null)) }
        }
        val alarm = broadcast(ACTION_REMINDERS)
        val next = ahead.minOfOrNull(::triggerAt)
        if (next == null) alarms.cancel(alarm) else setAlarm(next, alarm)
    }

    suspend fun snooze(taskId: Long, reminderId: Long) {
        val minutes = container.settings.settings.value.notifications.snoozeMinutes
        container.tasks.getReminder(reminderId)?.let {
            container.tasks.updateReminder(it.copy(snoozedUntil = container.time.nowMillis() + minutes * 60_000L))
        }
        cancel(taskId)
        fireDue()
    }

    suspend fun complete(taskId: Long) {
        cancel(taskId)
        container.tasks.setCompleted(setOf(taskId), true)
    }

    suspend fun startFocus(taskId: Long) {
        cancel(taskId)
        if (container.tasks.getTask(taskId) != null) container.focusController.startFocus(FocusLink(taskId = taskId))
    }

    /** Follows the settings: arms the switched-on nudges for their next time and cancels the others. */
    fun armDaily() {
        val settings = container.settings.settings.value.notifications
        armDaily(ACTION_DAILY_PLAN, settings.dailyPlan, settings.dailyPlanMinute)
        armDaily(ACTION_DAILY_REVIEW, settings.dailyReview, settings.dailyReviewMinute)
    }

    suspend fun showDailyPlan() {
        armDaily()
        val settings = container.settings.settings.value
        if (!settings.notifications.dailyPlan) return
        val today = container.time.today()
        val tasks = container.tasks.observe(TaskScope.Smart(SmartList.TODAY), today).first()
        val overdue = tasks.count { it.task.dueDate!!.isBefore(today) }
        val minutes = tasks.sumOf { it.remainingEstimateMinutes(settings.timer.pomodoroMinutes) }
        val res = context.resources
        val title = if (tasks.isEmpty()) {
            context.getString(R.string.tasks_daily_plan_empty_title)
        } else {
            res.getQuantityString(R.plurals.tasks_daily_plan_tasks, tasks.size, tasks.size)
        }
        val text = when {
            tasks.isEmpty() -> context.getString(R.string.tasks_daily_plan_empty_text)
            else -> listOfNotNull(
                overdue.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.tasks_overdue_count, it, it) },
                minutes.takeIf { it > 0 }?.let { context.getString(R.string.tasks_about_duration, formatDuration(context, it * 60_000L)) },
            ).joinToString(" · ").ifEmpty { context.getString(R.string.tasks_daily_plan_text) }
        }
        val link = if (tasks.isEmpty()) DeepLink.QuickAdd(TODAY_SCOPE) else DeepLink.TaskList(TODAY_SCOPE)
        post(null, NotificationIds.DAILY_PLAN, daily(title, text, link))
    }

    suspend fun showDailyReview() {
        armDaily()
        if (!container.settings.settings.value.notifications.dailyReview) return
        val today = container.time.today()
        val done = container.tasks.observeCompletedCount(
            container.time.startOfDay(today),
            container.time.startOfDay(today.plusDays(1)),
        ).first()
        val focus = container.sessions.observeTotals(today, today).first()
        val title = context.getString(R.string.tasks_daily_review_title)
        val text = context.resources.getQuantityString(
            R.plurals.tasks_daily_review_text,
            done,
            done,
            formatDuration(context, focus.focusedMillis),
        )
        post(null, NotificationIds.DAILY_REVIEW, daily(title, text, DeepLink.Reports))
    }

    private fun armDaily(action: String, enabled: Boolean, minuteOfDay: Int) {
        val alarm = broadcast(action)
        if (!enabled) return alarms.cancel(alarm)
        val now = container.time.now()
        val today = now.toLocalDate().atStartOfDay().plusMinutes(minuteOfDay.toLong())
        val next = if (today.isAfter(now)) today else today.plusDays(1)
        setAlarm(next.atZone(container.time.zone()).toInstant().toEpochMilli(), alarm)
    }

    private fun triggerAt(reminder: TaskReminderEntity): Long =
        reminder.snoozedUntil ?: reminder.remindAt.atZone(container.time.zone()).toInstant().toEpochMilli()

    /** Rings in Doze too. Without the exact alarm permission Android may delay it by some minutes. */
    @SuppressLint("MissingPermission")
    private fun setAlarm(at: Long, alarm: PendingIntent) {
        if (AppPermission.EXACT_ALARMS.isGranted(context)) {
            try {
                return alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            } catch (_: SecurityException) {
                // Revoked just now.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
    }

    private fun showReminder(item: TaskWithDetails, reminder: TaskReminderEntity) {
        val task = item.task
        val today = container.time.today()
        val details = listOfNotNull(
            task.dueDate?.let { dueText(it, task.startMinute, today) },
            item.project.name.takeUnless { item.project.isInbox },
        ).joinToString(" · ")
        val snoozeMinutes = container.settings.settings.value.notifications.snoozeMinutes
        val notification = NotificationCompat.Builder(context, Channels.TASK_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(task.title)
            .setContentText(details.ifEmpty { context.getString(R.string.tasks_reminder_text) })
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(triggerAt(reminder))
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(DeepLink.Task(task.id).pendingIntent(context))
            .addAction(0, context.getString(R.string.tasks_reminder_complete), broadcast(ACTION_COMPLETE, task.id, reminder.id))
            .addAction(
                0,
                context.getString(R.string.tasks_reminder_snooze, context.getString(R.string.duration_minutes, snoozeMinutes)),
                broadcast(ACTION_SNOOZE, task.id, reminder.id),
            )
            .addAction(0, context.getString(R.string.tasks_reminder_focus), broadcast(ACTION_FOCUS, task.id, reminder.id))
        post(TAG, task.id.toInt(), notification)
    }

    private fun dueText(date: LocalDate, startMinute: Int?, today: LocalDate): String {
        val day = formatDay(context, date, today)
        return if (startMinute == null) day else "$day, ${formatTime(context, startMinute)}"
    }

    private fun daily(title: String, text: String, link: DeepLink) = NotificationCompat.Builder(context, Channels.DAILY)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setAutoCancel(true)
        .setContentIntent(link.pendingIntent(context))

    @SuppressLint("MissingPermission")
    private fun post(tag: String?, id: Int, builder: NotificationCompat.Builder) {
        if (AppPermission.NOTIFICATIONS.isGranted(context)) notifications.notify(tag, id, builder.build())
    }

    private fun cancel(taskId: Long) = notifications.cancel(TAG, taskId.toInt())

    private suspend fun clearIfDone(taskId: Long) {
        val task = container.tasks.getTask(taskId)?.task
        if (task == null || task.isCompleted) cancel(taskId)
    }

    private suspend fun removeOutdated() =
        notifications.activeNotifications.filter { it.tag == TAG }.forEach { clearIfDone(it.id.toLong()) }

    private fun broadcast(action: String, taskId: Long = 0, reminderId: Long = 0): PendingIntent = PendingIntent.getBroadcast(
        context,
        // Extras do not tell PendingIntents apart, the request code does.
        taskId.toInt(),
        Intent(context, TaskAlarmReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_TASK, taskId)
            .putExtra(EXTRA_REMINDER, reminderId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val TAG = "task"
        const val ACTION_REMINDERS = "app.focustasks.action.TASK_REMINDERS"
        const val ACTION_DAILY_PLAN = "app.focustasks.action.DAILY_PLAN"
        const val ACTION_DAILY_REVIEW = "app.focustasks.action.DAILY_REVIEW"
        const val ACTION_COMPLETE = "app.focustasks.action.COMPLETE_TASK"
        const val ACTION_SNOOZE = "app.focustasks.action.SNOOZE_TASK"
        const val ACTION_FOCUS = "app.focustasks.action.FOCUS_TASK"
        const val EXTRA_TASK = "task"
        const val EXTRA_REMINDER = "reminder"

        private const val EDITED_LIMIT_MILLIS = 60_000L

        /** After a long time switched off, older reminders are overdue tasks rather than news. */
        private const val LATE_LIMIT_MILLIS = 24 * 60 * 60_000L
        private val TODAY_SCOPE = TaskScope.Smart(SmartList.TODAY).key
    }
}

/** The alarms and the buttons of the reminder notification. */
class TaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.appContainer
        val scheduler = container.tasksModule.reminders
        val task = intent.getLongExtra(ReminderScheduler.EXTRA_TASK, 0)
        val reminder = intent.getLongExtra(ReminderScheduler.EXTRA_REMINDER, 0)
        runAsync(container.appScope) {
            when (intent.action) {
                ReminderScheduler.ACTION_REMINDERS -> scheduler.fireDue()
                ReminderScheduler.ACTION_DAILY_PLAN -> scheduler.showDailyPlan()
                ReminderScheduler.ACTION_DAILY_REVIEW -> scheduler.showDailyReview()
                ReminderScheduler.ACTION_COMPLETE -> scheduler.complete(task)
                ReminderScheduler.ACTION_SNOOZE -> scheduler.snooze(task, reminder)
                ReminderScheduler.ACTION_FOCUS -> scheduler.startFocus(task)
            }
        }
    }
}
