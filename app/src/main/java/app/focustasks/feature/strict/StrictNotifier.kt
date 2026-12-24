package app.focustasks.feature.strict

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.TimeSource
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.core.runAsync
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.domain.strict.Violation
import app.focustasks.domain.strict.ViolationKind

/** Warnings, vibration and the blocking screen. */
class StrictNotifier(private val context: Context, private val time: TimeSource) : StrictEffects {
    private val notifications = NotificationManagerCompat.from(context)

    override fun warn(violation: Violation, millisLeft: Long?, penalty: StrictPenalty) {
        val title = when (violation.kind) {
            ViolationKind.BLOCKED_APP -> context.getString(R.string.strict_warn_blocked, context.appLabel(violation.app))
            ViolationKind.PHONE_LIFTED -> context.getString(R.string.strict_warn_flip)
            ViolationKind.LEFT_APP -> context.getString(R.string.strict_warn_left)
        }
        val text = context.getString(
            when (penalty) {
                StrictPenalty.WARN -> R.string.strict_warn_text_warn
                StrictPenalty.PAUSE -> R.string.strict_warn_text_pause
                StrictPenalty.FAIL -> R.string.strict_warn_text_fail
            },
        )
        val builder = builder(title, text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, context.getString(R.string.strict_end_focus), StrictActionReceiver.endFocus(context))
            // Should the process die, the warning does not stay behind.
            .setTimeoutAfter((millisLeft ?: WARNING_MILLIS) + 5_000)
        if (millisLeft != null) {
            builder.setWhen(time.nowMillis() + millisLeft).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        }
        post(WARNING_TAG, builder)
    }

    override fun clearWarning() = notifications.cancel(WARNING_TAG, NotificationIds.STRICT)

    override fun tellOutcome(kind: ViolationKind, penalty: StrictPenalty) {
        clearWarning()
        val title = if (penalty == StrictPenalty.PAUSE) R.string.strict_paused_title else R.string.strict_failed_title
        val text = when (kind) {
            ViolationKind.BLOCKED_APP -> R.string.strict_outcome_blocked
            ViolationKind.PHONE_LIFTED -> R.string.strict_outcome_flip
            ViolationKind.LEFT_APP -> R.string.strict_outcome_left
        }
        post(OUTCOME_TAG, builder(context.getString(title), context.getString(text)))
    }

    override fun buzz() {
        val vibrator = context.getSystemService<Vibrator>()?.takeIf { it.hasVibrator() } ?: return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180), -1)
        // Other usages are muted while the app is in the background.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    override fun cover(packageName: String) {
        try {
            context.startActivity(BlockActivity.intent(context, packageName))
        } catch (e: RuntimeException) {
            // The countdown takes over when the screen does not appear.
            Log.w("FocusStrict", "Could not show the blocking screen", e)
        }
    }

    private fun builder(title: String, text: String) = NotificationCompat.Builder(context, Channels.STRICT)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(ContextCompat.getColor(context, R.color.brand))
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(DeepLink.Timer.pendingIntent(context))
        .setAutoCancel(true)

    @SuppressLint(Manifest.permission.POST_NOTIFICATIONS)
    private fun post(tag: String, builder: NotificationCompat.Builder) {
        if (AppPermission.NOTIFICATIONS.isGranted(context)) notifications.notify(tag, NotificationIds.STRICT, builder.build())
    }

    companion object {
        const val WARNING_TAG = "strict_warning"
        const val OUTCOME_TAG = "strict_outcome"
        private const val WARNING_MILLIS = 60_000L
    }
}

/** The way out that is in every warning: ends the focus without opening the app. */
class StrictActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != END_FOCUS) return
        val container = context.appContainer
        runAsync(container.appScope) {
            if (container.focusController.state.value.isFocus) container.focusController.stop()
        }
    }

    companion object {
        const val END_FOCUS = "app.focustasks.strict.END_FOCUS"

        fun endFocus(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, StrictActionReceiver::class.java).setAction(END_FOCUS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
