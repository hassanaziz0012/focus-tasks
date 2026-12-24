package app.focustasks.data.repo

import android.util.Log
import app.focustasks.data.db.TaskEntity
import kotlinx.coroutines.CancellationException

/** Reacts to task changes after they are committed (reminders, rewards, widgets). Registered by feature modules. */
interface TaskObserver {
    /** Tasks were created, edited, completed, deleted or restored. An empty set means "any task may have changed". */
    suspend fun onTasksChanged(taskIds: Set<Long>) {}
    suspend fun onTaskCompleted(task: TaskEntity) {}
    suspend fun onTaskReopened(task: TaskEntity) {}
}

/** Runs [block] for each observer; a failing one is logged and does not affect the others or the caller. */
internal suspend fun <T> List<T>.notifyEach(block: suspend (T) -> Unit) = forEach { observer ->
    try {
        block(observer)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("FocusTasks", "Observer ${observer!!::class.simpleName} failed", e)
    }
}
