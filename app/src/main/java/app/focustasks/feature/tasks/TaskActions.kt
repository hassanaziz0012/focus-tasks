package app.focustasks.feature.tasks

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.LocalSnackbar
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.db.ProjectStatus
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What task screens do to tasks. Runs in the app's scope, so it finishes when the screen is left, and offers undo. */
class TaskActions(
    private val container: AppContainer,
    private val snackbar: SnackbarHostState,
    private val context: Context,
) {
    private val tasks get() = container.tasks

    fun setCompleted(ids: Set<Long>, completed: Boolean) = launch {
        tasks.setCompleted(ids, completed)
        val text = if (completed) R.plurals.tasks_completed_message else R.plurals.tasks_reopened_message
        offerUndo(plural(text, ids.size)) { tasks.setCompleted(ids, !completed) }
    }

    fun setSubtaskCompleted(id: Long, completed: Boolean) = launch { tasks.setSubtaskCompleted(id, completed) }

    fun delete(ids: Set<Long>) = launch {
        tasks.delete(ids)
        offerUndo(plural(R.plurals.tasks_deleted_message, ids.size)) { tasks.restore(ids) }
    }

    fun move(ids: Set<Long>, projectId: Long) = edit(ids, R.plurals.tasks_moved_message) {
        tasks.updateAll(ids) { it.copy(projectId = projectId) }
    }

    fun setDue(ids: Set<Long>, date: LocalDate?) = edit(ids, R.plurals.tasks_rescheduled_message) { tasks.reschedule(ids, date) }

    fun setPriority(ids: Set<Long>, priority: Priority) = edit(ids, R.plurals.tasks_changed_message) {
        tasks.updateAll(ids) { it.copy(priority = priority) }
    }

    fun changeTags(ids: Set<Long>, add: Set<Long>, remove: Set<Long>) = edit(ids, R.plurals.tasks_changed_message) {
        if (add.isNotEmpty()) tasks.addTags(ids, add)
        if (remove.isNotEmpty()) tasks.removeTags(ids, remove)
    }

    /** Completed and archived projects leave the lists; undo brings the project back. */
    fun setProjectStatus(id: Long, name: String, status: ProjectStatus) = launch {
        val before = container.projects.getProject(id)?.status ?: return@launch
        container.projects.setStatus(id, status)
        val message = when (status) {
            ProjectStatus.ACTIVE -> R.string.tasks_project_restored
            ProjectStatus.COMPLETED -> R.string.tasks_project_completed
            ProjectStatus.ARCHIVED -> R.string.tasks_project_archived
        }
        offerUndo(context.getString(message, name)) { container.projects.setStatus(id, before) }
    }

    fun startFocus(taskId: Long, subtaskId: Long? = null) = launch {
        container.focusController.startFocus(FocusLink(taskId = taskId, subtaskId = subtaskId))
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) {
        container.appScope.launch(block = block)
    }

    /** Replaces the message on screen, so quick work does not queue up a row of old messages. */
    suspend fun offerUndo(message: String, undo: suspend () -> Unit) {
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(message, context.getString(R.string.action_undo), duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) undo()
    }

    private fun edit(ids: Set<Long>, message: Int, change: suspend () -> Unit) = launch {
        val before = tasks.getTasks(ids)
        change()
        offerUndo(plural(message, ids.size)) { tasks.restoreFields(before) }
    }

    private fun plural(id: Int, count: Int) = context.resources.getQuantityString(id, count, count)
}

@Composable
fun rememberTaskActions(): TaskActions {
    val container = LocalAppContainer.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    return remember(container, snackbar, context) { TaskActions(container, snackbar, context) }
}

/** Makes a tag with the next free colour and reports its id on the main thread. */
fun createTag(container: AppContainer, actions: TaskActions, name: String, created: (Long) -> Unit) = actions.launch {
    val count = container.tags.observeTags().first().size
    val id = container.tags.getOrCreate(name, ProjectColor.suggested(count).argb)
    withContext(Dispatchers.Main) { created(id) }
}
