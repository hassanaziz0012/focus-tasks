package app.focustasks.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.todayFlow
import app.focustasks.core.AppContainer
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class TaskDetailState(
    val loading: Boolean = true,
    /** Null after loading: the task is gone. */
    val item: TaskWithDetails? = null,
    val today: LocalDate,
    val now: LocalDateTime,
    val focusing: FocusLink = FocusLink.None,
    val defaultPomodoroMinutes: Int = 25,
)

/** Every change is saved at once; there is no save button. Writes outlive the screen. */
class TaskDetailViewModel(private val container: AppContainer, private val taskId: Long) : ViewModel() {
    private val tasks = container.tasks

    /** Keeps edits in the order they were made. */
    private val writes = Mutex()

    val state: StateFlow<TaskDetailState> = combine(
        tasks.observeTask(taskId),
        container.todayFlow(),
        container.focusController.state.map { if (it.isActive) it.link else FocusLink.None },
        container.settings.settings,
    ) { item, today, focusing, settings ->
        TaskDetailState(false, item, today, container.time.now(), focusing, settings.timer.pomodoroMinutes)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskDetailState(today = container.time.today(), now = container.time.now()))

    val lists: StateFlow<PickerLists> =
        container.pickerLists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickerLists())

    fun edit(transform: (TaskEntity) -> TaskEntity) = write { tasks.update(taskId, transform) }

    fun setDue(date: LocalDate?) = write { tasks.reschedule(setOf(taskId), date) }

    /** A time or a repeat only makes sense from a day on, so an undated task becomes due today. */
    fun setTime(minuteOfDay: Int?) = edit {
        if (minuteOfDay == null) {
            it.copy(startMinute = null, durationMinutes = null)
        } else {
            it.copy(startMinute = minuteOfDay, dueDate = it.dueDate ?: container.time.today())
        }
    }

    fun setRepeat(rule: RecurrenceRule?) = edit {
        it.copy(recurrence = rule, dueDate = it.dueDate ?: container.time.today().takeIf { rule != null })
    }

    fun setReminders(times: Collection<LocalDateTime>) = write { tasks.setReminders(taskId, times) }

    fun changeTags(add: Set<Long>, remove: Set<Long>) = write {
        val now = tasks.getTask(taskId)?.tags?.map { it.id } ?: return@write
        tasks.setTags(taskId, now - remove + add)
    }

    fun addSubtask(title: String) = write { if (title.isNotBlank()) tasks.addSubtask(taskId, title) }
    fun renameSubtask(id: Long, title: String) = write { tasks.renameSubtask(id, title) }
    fun setSubtaskCompleted(id: Long, completed: Boolean) = write { tasks.setSubtaskCompleted(id, completed) }
    fun deleteSubtask(id: Long) = write { tasks.deleteSubtask(id) }
    fun reorderSubtasks(ids: List<Long>) = write { tasks.reorderSubtasks(ids) }

    fun duplicate(onCreated: (Long) -> Unit) {
        val item = state.value.item ?: return
        viewModelScope.launch {
            onCreated(
                tasks.create(
                    NewTask(
                        title = item.task.title,
                        projectId = item.task.projectId,
                        note = item.task.note,
                        priority = item.task.priority,
                        dueDate = item.task.dueDate,
                        startMinute = item.task.startMinute,
                        durationMinutes = item.task.durationMinutes,
                        recurrence = item.task.recurrence,
                        estimatedPomodoros = item.task.estimatedPomodoros,
                        pomodoroMinutes = item.task.pomodoroMinutes,
                        tagIds = item.tags.map { it.id },
                        subtasks = item.subtasks.sortedWith(subtaskOrder).map { it.title },
                    ),
                ),
            )
        }
    }

    private fun write(block: suspend () -> Unit) {
        container.appScope.launch { writes.withLock { block() } }
    }
}
