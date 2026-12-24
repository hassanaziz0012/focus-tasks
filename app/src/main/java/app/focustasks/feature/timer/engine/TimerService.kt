package app.focustasks.feature.timer.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.focustasks.core.appContainer
import app.focustasks.core.notifications.NotificationIds
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the process alive and the countdown visible while a phase is active. It holds no state: if it cannot run,
 * the alarm still ends the phase and an ordinary notification takes its place.
 *
 * The type is `specialUse`, because no other type fits a timer. That type has no time limit and may be started at boot.
 */
class TimerService : LifecycleService() {
    private var lastStartId = 0
    private var settling: Job? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        val module = appContainer.timerModule
        lifecycleScope.launch {
            module.controller.state.collect { state ->
                settling?.cancel()
                if (!state.isActive) settle()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        isRunning = true
        val module = appContainer.timerModule
        try {
            // Required after every startForegroundService, even if there is nothing left to do.
            @SuppressLint("InlinedApi")
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, NotificationIds.TIMER, module.notifications.ongoing(), type)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: the system restarted us in the background.
            Log.w(TAG, "Not allowed in the foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!module.controller.state.value.isActive) settle()
        return START_STICKY
    }

    /** Stops, but lets the alarm sound finish first: Android may freeze the app as soon as this service is gone. */
    private fun settle() {
        settling?.cancel()
        settling = lifecycleScope.launch {
            val module = appContainer.timerModule
            // Observers, and with them the alarm, hear about the end slightly after the state changed.
            module.awaitDelivered()
            withTimeoutOrNull(MAX_LINGER_MILLIS) { module.keepAliveWhile.first { !it } }
            isRunning = false
            if (module.controller.state.value.isActive) {
                // A new phase started at this very moment and may have counted on us.
                isRunning = true
                return@launch
            }
            // False while a newer start is on its way, which will settle again.
            if (stopSelfResult(lastStartId)) ServiceCompat.stopForeground(this@TimerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FocusTimer"
        const val MAX_LINGER_MILLIS = 10_000L

        @Volatile
        var isRunning = false
            private set

        /** False when Android does not allow it now, which happens in the background without an exact alarm. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, TimerService::class.java))
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground service not allowed now", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Foreground service refused", e)
            false
        }
    }
}
