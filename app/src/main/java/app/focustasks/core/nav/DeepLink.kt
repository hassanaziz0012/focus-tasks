package app.focustasks.core.nav

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.focustasks.core.MainActivity

/** Places that notifications, widgets and the tile can open. */
sealed interface DeepLink {
    val dest: Dest

    data class Task(val id: Long) : DeepLink {
        override val dest get() = TaskDetailDest(id)
    }

    data class TaskList(val scope: String) : DeepLink {
        override val dest get() = TaskListDest(scope)
    }

    data class QuickAdd(val scope: String?) : DeepLink {
        override val dest get() = QuickAddDest(scope)
    }

    data class Habit(val id: Long) : DeepLink {
        override val dest get() = HabitDetailDest(id)
    }

    data object Timer : DeepLink {
        override val dest get() = TimerDest
    }

    data object FullScreenTimer : DeepLink {
        override val dest get() = FullScreenTimerDest
    }

    data object Reports : DeepLink {
        override val dest get() = ReportsDest
    }

    data object Update : DeepLink {
        override val dest get() = UpdatesDest
    }

    private fun toUri(): Uri {
        val (host, argument) = when (this) {
            is Task -> "task" to "$id"
            is TaskList -> "list" to scope
            is QuickAdd -> "add" to scope
            is Habit -> "habit" to "$id"
            Timer -> "timer" to null
            FullScreenTimer -> "fullscreen" to null
            Reports -> "reports" to null
            Update -> "update" to null
        }
        return Uri.Builder().scheme(SCHEME).authority(host).apply { argument?.let(::appendPath) }.build()
    }

    /** Explicit intent for our activity. The data makes PendingIntents for different links distinct. */
    fun intent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .setData(toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        intent(context),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val SCHEME = "focustasks"

        /** Null for a normal launch or a malformed link. */
        fun from(intent: Intent?): DeepLink? {
            val uri = intent?.data?.takeIf { it.scheme == SCHEME } ?: return null
            val argument = uri.lastPathSegment
            return when (uri.host) {
                "task" -> argument?.toLongOrNull()?.let(::Task)
                "list" -> argument?.let(::TaskList)
                "add" -> QuickAdd(argument)
                "habit" -> argument?.toLongOrNull()?.let(::Habit)
                "timer" -> Timer
                "fullscreen" -> FullScreenTimer
                "reports" -> Reports
                "update" -> Update
                else -> null
            }
        }
    }
}
