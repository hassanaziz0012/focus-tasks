package app.focustasks.core.notifications

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import app.focustasks.R

/** Channel ids are permanent: a user's choices are stored under them. */
object Channels {
    /** Ongoing countdown of the foreground service. */
    const val TIMER = "timer"

    /** A focus phase or break ended. Silent: the sound feature plays the chosen alarm itself. */
    const val TIMER_DONE = "timer_done"
    const val TASK_REMINDERS = "task_reminders"
    const val HABIT_REMINDERS = "habit_reminders"
    const val DAILY = "daily"
    const val STRICT = "strict"
    const val UPDATES = "updates"

    fun createAll(context: Context) {
        fun channel(id: String, importance: Int, name: Int, description: Int, silent: Boolean = false) =
            NotificationChannelCompat.Builder(id, importance)
                .setName(context.getString(name))
                .setDescription(context.getString(description))
                .apply {
                    if (silent) {
                        setSound(null, null)
                        setVibrationEnabled(false)
                    }
                }
                .build()

        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                channel(TIMER, NotificationManagerCompat.IMPORTANCE_LOW, R.string.channel_timer, R.string.channel_timer_description),
                channel(
                    TIMER_DONE,
                    NotificationManagerCompat.IMPORTANCE_HIGH,
                    R.string.channel_timer_done,
                    R.string.channel_timer_done_description,
                    silent = true,
                ),
                channel(
                    TASK_REMINDERS,
                    NotificationManagerCompat.IMPORTANCE_HIGH,
                    R.string.channel_task_reminders,
                    R.string.channel_task_reminders_description,
                ),
                channel(
                    HABIT_REMINDERS,
                    NotificationManagerCompat.IMPORTANCE_DEFAULT,
                    R.string.channel_habit_reminders,
                    R.string.channel_habit_reminders_description,
                ),
                channel(DAILY, NotificationManagerCompat.IMPORTANCE_DEFAULT, R.string.channel_daily, R.string.channel_daily_description),
                channel(STRICT, NotificationManagerCompat.IMPORTANCE_HIGH, R.string.channel_strict, R.string.channel_strict_description),
                channel(UPDATES, NotificationManagerCompat.IMPORTANCE_DEFAULT, R.string.channel_updates, R.string.channel_updates_description),
            ),
        )
    }
}

/** Fixed notification ids. Per-item notifications use a tag ("task" / "habit") with the row id instead. */
object NotificationIds {
    const val TIMER = 1
    const val TIMER_DONE = 2
    const val TIMER_WARNING = 3
    const val STRICT = 4
    const val DAILY_PLAN = 5
    const val DAILY_REVIEW = 6
    const val UPDATE = 7
}
