package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.SubtaskEntity
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskReminderEntity
import app.focustasks.data.db.TaskTagCrossRef
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.db.ViewPrefsEntity
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.defaultViewPrefs
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class NewTask(
    val title: String,
    val projectId: Long = ProjectEntity.INBOX_ID,
    val note: String = "",
    val priority: Priority = Priority.NONE,
    val dueDate: LocalDate? = null,
    val startMinute: Int? = null,
    val durationMinutes: Int? = null,
    val recurrence: RecurrenceRule? = null,
    val estimatedPomodoros: Int = 0,
    val pomodoroMinutes: Int? = null,
    val tagIds: List<Long> = emptyList(),
    val subtasks: List<String> = emptyList(),
    val reminders: List<LocalDateTime> = emptyList(),
    val onTop: Boolean = false,
)

/** All writes to tasks go through here, so that observers hear about them. */
class TaskRepository(
    private val db: AppDatabase,
    private val time: TimeSource,
    private val weekStart: () -> DayOfWeek = { DayOfWeek.MONDAY },
    private val observers: () -> List<TaskObserver>,
) {
    private val dao = db.taskDao()

    // Reading

    /**
     * Tasks of a list, unsorted. Dates are evaluated now, so pass [today] from a flow that changes at the day
     * boundary. Project, folder and tag lists include completed tasks.
     */
    fun observe(scope: TaskScope, today: LocalDate = time.today()): Flow<List<TaskWithDetails>> = when (scope) {
        is TaskScope.Project -> dao.observeByProject(scope.id)
        is TaskScope.Folder -> dao.observeByFolder(scope.id)
        is TaskScope.Tag -> dao.observeByTag(scope.id)
        is TaskScope.Smart -> when (scope.list) {
            SmartList.TODAY -> dao.observeOpenDue(FAR_PAST, today)
            SmartList.TOMORROW -> dao.observeOpenDue(today.plusDays(1), today.plusDays(1))
            SmartList.WEEK -> dao.observeOpenDue(today, today.plusDays(6))
            SmartList.PLANNED -> dao.observeOpenDue(FAR_PAST, FAR_FUTURE)
            SmartList.SOMEDAY -> dao.observeUnscheduled()
            SmartList.ALL -> dao.observeOpen()
            SmartList.COMPLETED -> dao.observeCompleted(0, Long.MAX_VALUE)
        }
    }

    fun observeDue(from: LocalDate, to: LocalDate): Flow<List<TaskWithDetails>> = dao.observeDue(from, to)

    /** Completed in [from, to), epoch millis. */
    fun observeCompleted(from: Long, to: Long): Flow<List<TaskWithDetails>> = dao.observeCompleted(from, to)
    fun observeCompletedCount(from: Long, to: Long): Flow<Int> = dao.observeCompletedCount(from, to)
    fun observeTask(id: Long): Flow<TaskWithDetails?> = dao.observeDetails(id)
    suspend fun getTask(id: Long): TaskWithDetails? = dao.getDetails(id)
    suspend fun getSubtask(id: Long): SubtaskEntity? = dao.getSubtask(id)

    /** Matches title, note, subtasks and tag names. Blank text finds nothing. */
    fun search(text: String): Flow<List<TaskWithDetails>> {
        val query = text.trim().removePrefix("#")
        if (query.isEmpty()) return flowOf(emptyList())
        val escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return dao.search("%$escaped%")
    }

    fun observeViewPrefs(scope: TaskScope): Flow<ViewPrefsEntity> =
        dao.observeViewPrefs(scope.key).map { it ?: defaultViewPrefs(scope) }

    suspend fun setViewPrefs(prefs: ViewPrefsEntity) = dao.setViewPrefs(prefs)

    // Creating and editing

    suspend fun create(new: NewTask): Long {
        val now = time.nowMillis()
        val id = db.withTransaction {
            val order = dao.nextSortOrder()
            val id = dao.insert(
                TaskEntity(
                    projectId = new.projectId,
                    title = new.title.trim(),
                    note = new.note,
                    priority = new.priority,
                    dueDate = new.dueDate,
                    startMinute = new.startMinute,
                    durationMinutes = new.durationMinutes,
                    recurrence = new.recurrence?.anchored(new.dueDate),
                    seriesId = new.recurrence?.let { UUID.randomUUID().toString() },
                    estimatedPomodoros = new.estimatedPomodoros,
                    pomodoroMinutes = new.pomodoroMinutes,
                    sortOrder = if (new.onTop) -order else order,
                    createdAt = now,
                ),
            )
            dao.insertTagRefs(new.tagIds.map { TaskTagCrossRef(id, it) })
            dao.insertSubtasks(
                new.subtasks.mapIndexed { i, title ->
                    SubtaskEntity(taskId = id, title = title, sortOrder = i.toLong(), createdAt = now)
                },
            )
            dao.insertReminders(new.reminders.map { TaskReminderEntity(taskId = id, remindAt = it) })
            id
        }
        notifyChanged(id)
        return id
    }

    /** Changes fields of one task. Use [setCompleted] and [delete] for those states. */
    suspend fun update(id: Long, transform: (TaskEntity) -> TaskEntity) = updateAll(setOf(id), transform)

    /** The same edit for several tasks (bulk edit). */
    suspend fun updateAll(ids: Set<Long>, transform: (TaskEntity) -> TaskEntity) {
        val now = time.nowMillis()
        db.withTransaction {
            dao.updateAll(
                getAll(ids).map { old ->
                    val new = transform(old)
                    new.copy(
                        // The wished day of the month only changes together with the date or the rule.
                        recurrence = if (new.dueDate != old.dueDate || new.recurrence != old.recurrence) {
                            new.recurrence?.anchored(new.dueDate)
                        } else {
                            new.recurrence
                        },
                        seriesId = new.recurrence?.let { new.seriesId ?: UUID.randomUUID().toString() },
                        updatedAt = now,
                    )
                },
            )
        }
        notifyChanged(ids)
    }

    suspend fun setReminders(taskId: Long, times: Collection<LocalDateTime>) {
        val wanted = times.map { it.truncatedTo(ChronoUnit.MINUTES) }.toSet()
        db.withTransaction {
            dao.deleteRemindersExcept(taskId, wanted)
            val existing = dao.getReminders(taskId).map { it.remindAt }.toSet()
            dao.insertReminders((wanted - existing).map { TaskReminderEntity(taskId = taskId, remindAt = it) })
        }
        notifyChanged(taskId)
    }

    suspend fun setTags(taskId: Long, tagIds: Collection<Long>) {
        db.withTransaction {
            dao.clearTags(taskId)
            dao.insertTagRefs(tagIds.map { TaskTagCrossRef(taskId, it) })
        }
        notifyChanged(taskId)
    }

    suspend fun addTags(taskIds: Set<Long>, tagIds: Set<Long>) {
        dao.insertTagRefs(taskIds.flatMap { task -> tagIds.map { TaskTagCrossRef(task, it) } })
        notifyChanged(taskIds)
    }

    suspend fun removeTags(taskIds: Set<Long>, tagIds: Set<Long>) {
        db.withTransaction { taskIds.chunked(MAX_IDS).forEach { dao.deleteTagRefs(it, tagIds) } }
        notifyChanged(taskIds)
    }

    /** Stores the manual order of the given tasks; others keep theirs. */
    suspend fun reorder(idsInOrder: List<Long>) = db.withTransaction {
        val slots = getAll(idsInOrder).map { it.sortOrder }.sorted()
        // Equal slots cannot hold an order, so spread them out.
        var previous = Long.MIN_VALUE
        idsInOrder.zip(slots).forEach { (id, slot) ->
            val order = maxOf(slot, if (previous == Long.MIN_VALUE) slot else previous + 1)
            dao.setSortOrder(id, order)
            previous = order
        }
    }

    // Completing

    /**
     * Completing a repeating task creates its next occurrence (with open subtasks, tags and shifted reminders).
     * Reopening it removes that occurrence again unless it was completed meanwhile.
     */
    suspend fun setCompleted(ids: Set<Long>, completed: Boolean) {
        val now = time.nowMillis()
        val touched = mutableSetOf<Long>()
        val changed = db.withTransaction {
            getAll(ids).filter { it.isCompleted != completed && it.deletedAt == null }.map { task ->
                touched += task.id
                val updated = if (completed) {
                    task.copy(completedAt = now, updatedAt = now, nextOccurrenceId = createNextOccurrence(task, now))
                } else {
                    task.nextOccurrenceId?.let { nextId ->
                        val next = dao.get(nextId)
                        if (next != null && !next.isCompleted) dao.purge(nextId)
                    }
                    task.copy(completedAt = null, updatedAt = now, nextOccurrenceId = null)
                }
                updated.nextOccurrenceId?.let(touched::add)
                task.nextOccurrenceId?.let(touched::add)
                dao.update(updated)
                updated
            }
        }
        if (changed.isEmpty()) return
        notifyChanged(touched)
        changed.forEach { task ->
            observers().notifyEach { if (completed) it.onTaskCompleted(task) else it.onTaskReopened(task) }
        }
    }

    private suspend fun createNextOccurrence(task: TaskEntity, now: Long): Long? {
        val rule = task.recurrence ?: return null
        val due = task.dueDate ?: time.today()
        val nextDue = rule.nextAfterCompletion(due, time.today(), weekStart()) ?: return null
        val nextId = dao.insert(
            task.copy(id = 0, dueDate = nextDue, nextOccurrenceId = null, completedAt = null, createdAt = now, updatedAt = now),
        )
        dao.insertSubtasks(dao.getSubtasks(task.id).map { it.copy(id = 0, taskId = nextId, completedAt = null, createdAt = now) })
        dao.insertTagRefs(dao.getTagIds(task.id).map { TaskTagCrossRef(nextId, it) })
        val shift = ChronoUnit.DAYS.between(due, nextDue)
        dao.insertReminders(
            dao.getReminders(task.id).map { TaskReminderEntity(taskId = nextId, remindAt = it.remindAt.plusDays(shift)) },
        )
        return nextId
    }

    // Deleting

    /** Hides the tasks. [restore] undoes it; [purgeDeleted] removes them for good. */
    suspend fun delete(ids: Set<Long>) {
        setDeleted(ids, time.nowMillis())
    }

    suspend fun restore(ids: Set<Long>) {
        setDeleted(ids, null)
    }

    private suspend fun setDeleted(ids: Set<Long>, at: Long?) {
        db.withTransaction { ids.chunked(MAX_IDS).forEach { dao.setDeleted(it, at) } }
        notifyChanged(ids)
    }

    /** Called at app start. Undo is only offered for seconds, a day is plenty. */
    suspend fun purgeDeleted() = dao.purgeDeleted(time.nowMillis() - UNDO_WINDOW_MILLIS)

    // Subtasks

    suspend fun addSubtask(taskId: Long, title: String): Long {
        val id = db.withTransaction {
            dao.insertSubtask(
                SubtaskEntity(
                    taskId = taskId,
                    title = title.trim(),
                    sortOrder = dao.nextSubtaskSortOrder(taskId),
                    createdAt = time.nowMillis(),
                ),
            )
        }
        notifyChanged(taskId)
        return id
    }

    suspend fun renameSubtask(id: Long, title: String) = editSubtask(id) { it.copy(title = title.trim()) }

    suspend fun setSubtaskCompleted(id: Long, completed: Boolean) =
        editSubtask(id) { it.copy(completedAt = if (completed) time.nowMillis() else null) }

    suspend fun deleteSubtask(id: Long) {
        val taskId = dao.getSubtask(id)?.taskId ?: return
        dao.deleteSubtask(id)
        notifyChanged(taskId)
    }

    suspend fun reorderSubtasks(idsInOrder: List<Long>) = db.withTransaction {
        idsInOrder.forEachIndexed { index, id -> dao.setSubtaskSortOrder(id, index.toLong()) }
    }

    private suspend fun editSubtask(id: Long, transform: (SubtaskEntity) -> SubtaskEntity) {
        val subtask = db.withTransaction {
            dao.getSubtask(id)?.let(transform)?.also { dao.updateSubtask(it) }
        } ?: return
        notifyChanged(subtask.taskId)
    }

    // Reminder bookkeeping, for the reminder scheduler. These do not notify observers.

    suspend fun pendingReminders(): List<TaskReminderEntity> = dao.getPendingReminders()
    suspend fun getReminder(id: Long): TaskReminderEntity? = dao.getReminder(id)
    suspend fun updateReminder(reminder: TaskReminderEntity) = dao.updateReminder(reminder)

    /** Call inside a transaction. */
    private suspend fun getAll(ids: Collection<Long>): List<TaskEntity> = ids.chunked(MAX_IDS).flatMap { dao.getAll(it) }

    private suspend fun notifyChanged(id: Long) = notifyChanged(setOf(id))
    private suspend fun notifyChanged(ids: Set<Long>) = observers().notifyEach { it.onTasksChanged(ids) }

    private fun RecurrenceRule.anchored(due: LocalDate?) = if (due == null) this else anchoredTo(due)

    companion object {
        /** SQLite takes 999 values in one statement up to Android 11. Leaves room for a second list. */
        private const val MAX_IDS = 500
        private const val UNDO_WINDOW_MILLIS = 24 * 60 * 60 * 1000L

        // ISO dates compare as text only with four-digit years.
        val FAR_PAST: LocalDate = LocalDate.of(1, 1, 1)
        val FAR_FUTURE: LocalDate = LocalDate.of(9999, 12, 31)
    }
}
