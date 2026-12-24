package app.focustasks.core

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Passes system broadcasts to every feature module, see [FeatureModule.onSystemEvent]. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> SystemEvent.BOOT
            Intent.ACTION_MY_PACKAGE_REPLACED -> SystemEvent.APP_UPDATED
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> SystemEvent.TIME_CHANGED
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> SystemEvent.EXACT_ALARM_ALLOWED
            else -> return
        }
        val container = context.appContainer
        runAsync(container.appScope) { container.onSystemEvent(event) }
    }
}

/** Runs [block] and keeps the process alive for it, for at most nine seconds (Android's limit is ten). A failure is only logged. */
fun BroadcastReceiver.runAsync(scope: CoroutineScope, block: suspend () -> Unit) {
    // Null when a test calls onReceive directly.
    val result: BroadcastReceiver.PendingResult? = goAsync()
    scope.launch {
        try {
            withTimeoutOrNull(9_000) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A full disk, for example. The next event or start tries again.
            Log.e("FocusTasks", "${this@runAsync::class.simpleName} failed", e)
        } finally {
            result?.finish()
        }
    }
}
