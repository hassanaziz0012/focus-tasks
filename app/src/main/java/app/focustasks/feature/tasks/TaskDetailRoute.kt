package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.appViewModel
import app.focustasks.data.db.TaskEntity
import app.focustasks.domain.tasks.RecurrenceRule
import java.time.LocalDate
import java.time.LocalDateTime

/** Shows and edits one task. */
@Composable
fun TaskDetailRoute(taskId: Long, navigator: Navigator) {
    val container = LocalAppContainer.current
    val vm = appViewModel(key = "task:$taskId") { TaskDetailViewModel(it, taskId) }
    val actions = rememberTaskActions()
    val state by vm.state.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val callbacks = remember(vm, actions, navigator) {
        object : TaskDetailCallbacks {
            override fun onEdit(transform: (TaskEntity) -> TaskEntity) = vm.edit(transform)
            override fun onComplete(completed: Boolean) = actions.setCompleted(setOf(taskId), completed)
            override fun onFocus(subtaskId: Long?) {
                actions.startFocus(taskId, subtaskId)
                navigator.navigate(TimerDest)
            }
            override fun onDue(date: LocalDate?) = vm.setDue(date)
            override fun onTime(minuteOfDay: Int?) = vm.setTime(minuteOfDay)
            override fun onRepeat(rule: RecurrenceRule?) = vm.setRepeat(rule)
            override fun onReminders(times: Collection<LocalDateTime>) = vm.setReminders(times)
            override fun onTags(add: Set<Long>, remove: Set<Long>) = vm.changeTags(add, remove)
            override fun onCreateTag(name: String, created: (Long) -> Unit) = createTag(container, actions, name, created)
            override fun onAddSubtask(title: String) = vm.addSubtask(title)
            override fun onRenameSubtask(id: Long, title: String) = vm.renameSubtask(id, title)
            override fun onCheckSubtask(id: Long, completed: Boolean) = vm.setSubtaskCompleted(id, completed)
            override fun onDeleteSubtask(id: Long) = vm.deleteSubtask(id)
            override fun onReorderSubtasks(ids: List<Long>) = vm.reorderSubtasks(ids)
            override fun onDuplicate() = vm.duplicate { navigator.navigate(TaskDetailDest(it)) }
            override fun onDelete() {
                navigator.back()
                actions.delete(setOf(taskId))
            }
            override fun onBack() = navigator.back()
        }
    }
    TaskDetailScreen(state, lists, settings.general.firstDayOfWeek(), callbacks)
}
