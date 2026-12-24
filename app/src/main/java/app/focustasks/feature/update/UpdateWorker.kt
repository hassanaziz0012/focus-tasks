package app.focustasks.feature.update

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.AppPermission
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import java.util.concurrent.TimeUnit

/** The daily check. Failures are silent: there is another one tomorrow and one at every launch. */
class UpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        dailyUpdateCheck(applicationContext, applicationContext.appContainer)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "update_check"

        fun schedule(context: Context, enabled: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!enabled) {
                work.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

@SuppressLint("MissingPermission") // checked through AppPermission
suspend fun dailyUpdateCheck(context: Context, container: AppContainer) {
    if (!container.settings.settings.value.update.autoCheck) return
    val updater = container.updateModule.updater
    val release = updater.check(manual = false) ?: return
    if (!AppPermission.NOTIFICATIONS.isGranted(context)) return
    if (!updater.claimNotification(release.version)) return

    val notification = NotificationCompat.Builder(context, Channels.UPDATES)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(R.string.updates_available, release.version))
        .setContentText(context.getString(R.string.updates_notification_text))
        .setContentIntent(DeepLink.Update.pendingIntent(context))
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(NotificationIds.UPDATE, notification)
}
