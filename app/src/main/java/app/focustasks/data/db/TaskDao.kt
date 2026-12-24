package app.focustasks.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow

/** Smart lists only show tasks of active projects; a project's own list shows them whatever its status. */
@Dao
interface TaskDao {
    // Lists. Order is a stable default; screens sort with TaskSort.

    @Transaction
    @Query("SELECT * FROM tasks WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY pinned DESC, sortOrder, id")
    fun observeByProject(projectId: Long): Flow<List<TaskWithDetails>>

    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL
        AND projectId IN (SELECT id FROM projects WHERE folderId = :folderId AND status = 'ACTIVE')
        ORDER BY pinned DESC, sortOrder, id
        """,
    )
    fun observeByFolder(folderId: Long): Flow<List<TaskWithDetails>>

    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL
        AND id IN (SELECT taskId FROM task_tags WHERE tagId = :tagId)
        ORDER BY pinned DESC, sortOrder, id
        """,
    )
    fun observeByTag(tagId: Long): Flow<List<TaskWithDetails>>

    /** Open tasks due in [from]..[to], both inclusive. Use a far past [from] to include overdue ones. */
    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL AND completedAt IS NULL AND dueDate BETWEEN :from AND :to
        AND projectId IN (SELECT id FROM projects WHERE status = 'ACTIVE')
        ORDER BY dueDate, startMinute IS NULL, startMinute, pinned DESC, sortOrder, id
        """,
    )
    fun observeOpenDue(from: LocalDate, to: LocalDate): Flow<List<TaskWithDetails>>

    /** Open and completed tasks due in the range, for the calendar. */
    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL AND dueDate BETWEEN :from AND :to
        AND projectId IN (SELECT id FROM projects WHERE status = 'ACTIVE')
        ORDER BY dueDate, startMinute IS NULL, startMinute, pinned DESC, sortOrder, id
        """,
    )
    fun observeDue(from: LocalDate, to: LocalDate): Flow<List<TaskWithDetails>>

    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL AND completedAt IS NULL AND dueDate IS NULL
        AND projectId IN (SELECT id FROM projects WHERE status = 'ACTIVE')
        ORDER BY pinned DESC, sortOrder, id
        """,
    )
    fun observeUnscheduled(): Flow<List<TaskWithDetails>>

    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL AND completedAt IS NULL
        AND projectId IN (SELECT id FROM projects WHERE status = 'ACTIVE')
        ORDER BY pinned DESC, sortOrder, id
        """,
    )
    fun observeOpen(): Flow<List<TaskWithDetails>>

    /** Completed in [from, to), newest first. */
    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL AND completedAt >= :from AND completedAt < :to
        ORDER BY completedAt DESC
        """,
    )
    fun observeCompleted(from: Long, to: Long): Flow<List<TaskWithDetails>>

    /** [pattern] is a LIKE pattern with `\` as the escape character, see `TaskRepository.search`. */
    @Transaction
    @Query(
        """
        SELECT * FROM tasks WHERE deletedAt IS NULL AND (
            title LIKE :pattern ESCAPE '\' OR note LIKE :pattern ESCAPE '\'
            OR id IN (SELECT taskId FROM subtasks WHERE title LIKE :pattern ESCAPE '\')
            OR id IN (SELECT taskId FROM task_tags JOIN tags ON tags.id = tagId WHERE tags.name LIKE :pattern ESCAPE '\')
        ) ORDER BY completedAt IS NOT NULL, dueDate IS NULL, dueDate, id
        """,
    )
    fun search(pattern: String): Flow<List<TaskWithDetails>>

    // Single task

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id AND deletedAt IS NULL")
    fun observeDetails(id: Long): Flow<TaskWithDetails?>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id AND deletedAt IS NULL")
    suspend fun getDetails(id: Long): TaskWithDetails?

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE id IN (:ids)")
    suspend fun getAll(ids: Collection<Long>): List<TaskEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM tasks")
    suspend fun nextSortOrder(): Long

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Update
    suspend fun updateAll(tasks: List<TaskEntity>)

    @Query("UPDATE tasks SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Long)

    @Query("UPDATE tasks SET projectId = :to, updatedAt = :at WHERE projectId = :from")
    suspend fun moveProject(from: Long, to: Long, at: Long)

    @Query("UPDATE tasks SET deletedAt = :at WHERE id IN (:ids)")
    suspend fun setDeleted(ids: Collection<Long>, at: Long?)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun purge(id: Long)

    @Query("DELETE FROM tasks WHERE deletedAt < :before")
    suspend fun purgeDeleted(before: Long)

    /** Number of tasks completed in [from, to). */
    @Query("SELECT COUNT(*) FROM tasks WHERE deletedAt IS NULL AND completedAt >= :from AND completedAt < :to")
    fun observeCompletedCount(from: Long, to: Long): Flow<Int>

    // Subtasks

    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY sortOrder, id")
    fun observeSubtasks(taskId: Long): Flow<List<SubtaskEntity>>

    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY sortOrder, id")
    suspend fun getSubtasks(taskId: Long): List<SubtaskEntity>

    @Query("SELECT * FROM subtasks WHERE id = :id")
    suspend fun getSubtask(id: Long): SubtaskEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM subtasks WHERE taskId = :taskId")
    suspend fun nextSubtaskSortOrder(taskId: Long): Long

    @Insert
    suspend fun insertSubtask(subtask: SubtaskEntity): Long

    @Insert
    suspend fun insertSubtasks(subtasks: List<SubtaskEntity>)

    @Update
    suspend fun updateSubtask(subtask: SubtaskEntity)

    @Query("UPDATE subtasks SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSubtaskSortOrder(id: Long, sortOrder: Long)

    @Query("DELETE FROM subtasks WHERE id = :id")
    suspend fun deleteSubtask(id: Long)

    // Reminders

    /** Reminders that still have to fire, of open tasks in active projects. */
    @Query(
        """
        SELECT r.* FROM task_reminders r JOIN tasks t ON t.id = r.taskId
        WHERE t.completedAt IS NULL AND t.deletedAt IS NULL
        AND (r.firedAt IS NULL OR r.snoozedUntil IS NOT NULL)
        AND t.projectId IN (SELECT id FROM projects WHERE status = 'ACTIVE')
        ORDER BY r.remindAt
        """,
    )
    suspend fun getPendingReminders(): List<TaskReminderEntity>

    @Query("SELECT * FROM task_reminders WHERE id = :id")
    suspend fun getReminder(id: Long): TaskReminderEntity?

    @Query("SELECT * FROM task_reminders WHERE taskId = :taskId ORDER BY remindAt")
    suspend fun getReminders(taskId: Long): List<TaskReminderEntity>

    @Insert
    suspend fun insertReminders(reminders: List<TaskReminderEntity>)

    @Update
    suspend fun updateReminder(reminder: TaskReminderEntity)

    @Query("DELETE FROM task_reminders WHERE taskId = :taskId")
    suspend fun deleteReminders(taskId: Long)

    @Query("DELETE FROM task_reminders WHERE taskId = :taskId AND remindAt NOT IN (:keep)")
    suspend fun deleteRemindersExcept(taskId: Long, keep: Collection<LocalDateTime>)

    // Tags of a task

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagRefs(refs: List<TaskTagCrossRef>)

    @Query("DELETE FROM task_tags WHERE taskId IN (:taskIds) AND tagId IN (:tagIds)")
    suspend fun deleteTagRefs(taskIds: Collection<Long>, tagIds: Collection<Long>)

    @Query("DELETE FROM task_tags WHERE taskId = :taskId")
    suspend fun clearTags(taskId: Long)

    @Query("SELECT tagId FROM task_tags WHERE taskId = :taskId")
    suspend fun getTagIds(taskId: Long): List<Long>

    // Per-view preferences

    @Query("SELECT * FROM view_prefs WHERE scope = :scope")
    fun observeViewPrefs(scope: String): Flow<ViewPrefsEntity?>

    @Upsert
    suspend fun setViewPrefs(prefs: ViewPrefsEntity)

    @Query("DELETE FROM view_prefs WHERE scope = :scope")
    suspend fun deleteViewPrefs(scope: String)
}

data class TagWithCount(
    @androidx.room.Embedded val tag: TagEntity,
    val openTasks: Int,
)

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY sortOrder, name")
    fun observeAll(): Flow<List<TagEntity>>

    @Query(
        """
        SELECT tags.*, (SELECT COUNT(*) FROM task_tags JOIN tasks ON tasks.id = taskId
            WHERE tagId = tags.id AND completedAt IS NULL AND deletedAt IS NULL) AS openTasks
        FROM tags ORDER BY sortOrder, name
        """,
    )
    fun observeWithCounts(): Flow<List<TagWithCount>>

    @Query("SELECT * FROM tags WHERE id = :id")
    fun observe(id: Long): Flow<TagEntity?>

    @Query("SELECT * FROM tags WHERE name = :name")
    suspend fun findByName(name: String): TagEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM tags")
    suspend fun nextSortOrder(): Long

    @Insert
    suspend fun insert(tag: TagEntity): Long

    @Update
    suspend fun update(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun delete(id: Long)
}
