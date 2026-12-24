package app.focustasks.feature.timer.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.content.getSystemService
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.DeepLink

/**
 * Wakes the app when a phase ends. `setAlarmClock` is the only alarm that Doze neither delays nor rations:
 * `setExactAndAllowWhileIdle` may fire once per nine minutes, too seldom for a five minute break.
 */
class TimerAlarms(private val context: Context) {
    private val manager = context.getSystemService<AlarmManager>()!!

    fun setEnd(atWall: Long) {
        val operation = intent(TimerAction.PHASE_END)
        ifExactAllowed(
            exact = { manager.setAlarmClock(AlarmManager.AlarmClockInfo(atWall, DeepLink.Timer.pendingIntent(context)), operation) },
            inexact = { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atWall, operation) },
        )
    }

    fun setWarning(atWall: Long) {
        val operation = intent(TimerAction.WARNING)
        ifExactAllowed(
            exact = { manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atWall, operation) },
            inexact = { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atWall, operation) },
        )
    }

    fun cancelEnd() = manager.cancel(intent(TimerAction.PHASE_END))
    fun cancelWarning() = manager.cancel(intent(TimerAction.WARNING))

    private fun intent(action: TimerAction): PendingIntent = TimerActionReceiver.pendingIntent(context, action)

    private fun ifExactAllowed(exact: () -> Unit, inexact: () -> Unit) {
        if (!AppPermission.EXACT_ALARMS.isGranted(context)) return inexact()
        try {
            exact()
        } catch (_: SecurityException) {
            // Revoked between the check and the call.
            inexact()
        }
    }
}
