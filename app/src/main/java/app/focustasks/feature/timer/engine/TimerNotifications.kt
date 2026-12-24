package app.focustasks.feature.timer.engine

import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.TimeSource
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.core.ui.formatCountdown
import app.focustasks.core.ui.formatDuration
import app.focustasks.core.ui.formatElapsed
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import app.focustasks.feature.timer.label

/** The timer's three notifications: the running countdown, "phase ended" and "almost done". None makes a sound. */
class TimerNotifications(
    private val context: Context,
    private val time: TimeSource,
    private val state: () -> TimerState,
    private val taskTitle: () -> String?,
    private val extendMinutes: () -> Int,
) {
    private val manager = NotificationManagerCompat.from(context)

    /** Android draws the seconds itself, so this is only posted again when the state changes. */
    fun ongoing(): Notification {
        val state = state()
        val now = time.stamp()
        val builder = NotificationCompat.Builder(context, Channels.TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.brand))
            .setContentIntent(DeepLink.Timer.pendingIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        val phase = context.getString(state.phase.label)
        val task = taskTitle()
        val countUp = state.isFocus && state.mode == TimerMode.COUNT_UP
        when {
            state.isRunning -> builder
                .setContentTitle(phase)
                .setContentText(task)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(!countUp)
                .setWhen(if (countUp) now.wall - state.elapsedMillis(now) else now.wall + state.remainingMillis(now))
                // Android 16 can show it as a live countdown in the status bar.
                .setRequestPromotedOngoing(true)

            state.isPaused -> builder
                .setContentTitle(context.getString(R.string.timer_notification_paused, phase))
                .setContentText(
                    listOfNotNull(
                        if (countUp) {
                            formatElapsed(state.elapsedMillis(now))
                        } else {
                            context.getString(R.string.timer_time_left, formatCountdown(state.remainingMillis(now)))
                        },
                        task,
                    ).joinToString(" · "),
                )
                .setShowWhen(false)

            // Only seen while the service waits for the alarm sound to end.
            else -> builder.setContentTitle(context.getString(R.string.timer_notification_stopped)).setShowWhen(false)
        }
        // Android shows three buttons at most.
        val actions = when {
            !state.isActive -> emptyList()
            state.isPaused && state.isFocus -> listOf(TimerAction.RESUME, TimerAction.STOP)
            state.isPaused -> listOf(TimerAction.RESUME, TimerAction.SKIP, TimerAction.STOP)
            countUp -> listOf(TimerAction.PAUSE, TimerAction.STOP)
            state.isFocus -> listOf(TimerAction.PAUSE, TimerAction.EXTEND, TimerAction.STOP)
            else -> listOf(TimerAction.PAUSE, TimerAction.SKIP, TimerAction.EXTEND)
        }
        actions.forEach { builder.addAction(it) }
        return builder.build()
    }

    fun showOngoing() = post(NotificationIds.TIMER, ongoing())
    fun cancelOngoing() = manager.cancel(NotificationIds.TIMER)

    fun showEnded(event: FocusEvent.Completed, next: TimerState) {
        val focusEnded = event.state.isFocus
        val nextPhase = context.getString(next.phase.label)
        val text = when {
            next.isRunning && !next.isFocus ->
                context.getString(R.string.timer_done_break_running, nextPhase, formatDuration(context, next.targetMillis))
            next.isRunning -> context.getString(R.string.timer_done_focus_running)
            next.status == TimerStatus.AWAITING_NEXT && !next.isFocus -> context.getString(R.string.timer_done_break_waiting)
            focusEnded -> context.getString(R.string.timer_done_well)
            else -> context.getString(R.string.timer_done_focus_waiting)
        }
        val builder = NotificationCompat.Builder(context, Channels.TIMER_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle(context.getString(if (focusEnded) R.string.timer_done_focus else R.string.timer_done_break))
            .setContentText(text)
            .setContentIntent(DeepLink.Timer.pendingIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(event.at)
            .setShowWhen(true)
        if (next.status == TimerStatus.AWAITING_NEXT) {
            builder.addAction(TimerAction.START_NEXT)
            if (!next.isFocus) builder.addAction(TimerAction.SKIP)
        }
        post(NotificationIds.TIMER_DONE, builder.build())
    }

    fun showWarning(remainingMillis: Long) = post(
        NotificationIds.TIMER_WARNING,
        NotificationCompat.Builder(context, Channels.TIMER_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle(context.getString(R.string.timer_warning_title))
            .setContentText(context.getString(R.string.timer_time_left, formatCountdown(remainingMillis)))
            .setContentIntent(DeepLink.Timer.pendingIntent(context))
            .setAutoCancel(true)
            .setTimeoutAfter(remainingMillis.coerceAtLeast(1_000))
            .build(),
    )

    fun cancelWarning() = manager.cancel(NotificationIds.TIMER_WARNING)
    fun cancelEnded() = manager.cancel(NotificationIds.TIMER_DONE)

    private fun NotificationCompat.Builder.addAction(action: TimerAction) {
        val label = when (action) {
            TimerAction.PAUSE -> context.getString(R.string.timer_pause)
            TimerAction.RESUME -> context.getString(R.string.timer_resume)
            TimerAction.SKIP -> context.getString(R.string.timer_skip_break)
            TimerAction.STOP -> context.getString(R.string.timer_stop)
            TimerAction.EXTEND -> context.getString(R.string.timer_extend, extendMinutes())
            TimerAction.START_NEXT ->
                context.getString(if (state().phase == TimerPhase.FOCUS) R.string.timer_start_focus else R.string.timer_start_break)
            TimerAction.DISMISS, TimerAction.PHASE_END, TimerAction.WARNING -> return
        }
        addAction(0, label, TimerActionReceiver.pendingIntent(context, action))
    }

    @SuppressLint("MissingPermission") // Checked by isGranted.
    private fun post(id: Int, notification: Notification) {
        if (AppPermission.NOTIFICATIONS.isGranted(context)) manager.notify(id, notification)
    }
}
