package app.focustasks.feature.timer.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.focustasks.core.appContainer
import app.focustasks.core.runAsync

/** Buttons outside the app (notifications, picture-in-picture, floating timer) and the timer's alarms. */
enum class TimerAction { PAUSE, RESUME, SKIP, STOP, EXTEND, START_NEXT, DISMISS, PHASE_END, WARNING }

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = TimerAction.entries.firstOrNull { it.name == intent.action } ?: return
        val container = context.appContainer
        runAsync(container.appScope) { container.timerModule.perform(action) }
    }

    companion object {
        /** The action name makes the intents distinct. */
        fun pendingIntent(context: Context, action: TimerAction): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            // Foreground priority: a phase must not end late because the system is busy with background broadcasts.
            Intent(context, TimerActionReceiver::class.java).setAction(action.name).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
