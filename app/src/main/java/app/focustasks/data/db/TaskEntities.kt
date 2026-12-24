@file:UseSerializers(LocalDateSerializer::class, LocalDateTimeSerializer::class)

package app.focustasks.data.db

import androidx.room.ColumnInfo
import androidx.room.DatabaseView
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.focustasks.data.LocalDateSerializer
import app.focustasks.data.LocalDateTimeSerializer
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.TaskGrouping
import app.focustasks.domain.tasks.TaskSort
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

enum class ProjectStatus { ACTIVE, COMPLETED, ARCHIVED }

@Serializable
@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** ARGB, from `ProjectColors`. */
    val color: Int,
    val sortOrder: Long = 0,
    val collapsed: Boolean = false,
    val createdAt: Long,
)

/** Deleting a folder keeps its projects (they lose their folder) unless the repository deletes them first. */
@Serializable
@Entity(
    tableName = "projects",
    foreignKeys = [
        ForeignKey(FolderEntity::class, ["id"], ["folderId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("folderId")],
)
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int,
    /** Key from `AppIcons`. */
    val icon: String = "folder",
    val note: String = "",
    val folderId: Long? = null,
    val sortOrder: Long = 0,
    /** The default project. Exactly one, id [INBOX_ID]; it cannot be deleted or archived. */
    val isInbox: Boolean = false,
    val status: ProjectStatus = ProjectStatus.ACTIVE,
    val statusChangedAt: Long? = null,
    val createdAt: Long,
) {
    companion object {
        const val INBOX_ID = 1L
    }
}

/**
 * Deleting a task sets [deletedAt]; it is purged later, so undo is only clearing the field. Every query
 * shown to the user must filter `deletedAt IS NULL`.
 */
@Serializable
@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(ProjectEntity::class, ["id"], ["projectId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("projectId"), Index("dueDate"), Index("completedAt"), Index("seriesId")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long = ProjectEntity.INBOX_ID,
    val title: String,
    val note: String = "",
    val priority: Priority = Priority.NONE,
    val dueDate: LocalDate? = null,
    /** Minutes after midnight on [dueDate], for tasks scheduled at a time. */
    val startMinute: Int? = null,
    val durationMinutes: Int? = null,
    val recurrence: RecurrenceRule? = null,
    /** Shared by all occurrences of a repeating task. */
    val seriesId: String? = null,
    /** The occurrence created when this one was completed; un-completing removes it again. */
    val nextOccurrenceId: Long? = null,
    val estimatedPomodoros: Int = 0,
    /** Overrides the global pomodoro length. */
    val pomodoroMinutes: Int? = null,
    val sortOrder: Long = 0,
    val pinned: Boolean = false,
    val completedAt: Long? = null,
    val deletedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
) {
    val isCompleted: Boolean get() = completedAt != null
}

@Serializable
@Entity(
    tableName = "subtasks",
    foreignKeys = [ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId")],
)
data class SubtaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val title: String,
    val sortOrder: Long = 0,
    val completedAt: Long? = null,
    val createdAt: Long,
) {
    val isCompleted: Boolean get() = completedAt != null
}

/** Wall-clock time, so a 9:00 reminder stays at 9:00 after a time zone change. */
@Serializable
@Entity(
    tableName = "task_reminders",
    foreignKeys = [ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId"), Index("remindAt")],
)
data class TaskReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val remindAt: LocalDateTime,
    /** Set when snoozed; it then fires at this instant instead. */
    val snoozedUntil: Long? = null,
    val firedAt: Long? = null,
)

@Serializable
@Entity(tableName = "tags", indices = [Index("name", unique = true)])
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val color: Int,
    val sortOrder: Long = 0,
    val createdAt: Long,
)

@Serializable
@Entity(
    tableName = "task_tags",
    primaryKeys = ["taskId", "tagId"],
    foreignKeys = [
        ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TagEntity::class, ["id"], ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class TaskTagCrossRef(val taskId: Long, val tagId: Long)

/** Sorting and grouping chosen per view. [scope] is `TaskScope.key`. */
@Serializable
@Entity(tableName = "view_prefs")
data class ViewPrefsEntity(
    @PrimaryKey val scope: String,
    val sort: TaskSort = TaskSort.MANUAL,
    val descending: Boolean = false,
    val grouping: TaskGrouping = TaskGrouping.NONE,
    val showCompleted: Boolean = true,
)

/** Focus totals per task, without abandoned sessions. Subtask sessions carry the parent's taskId, so they are included. */
@DatabaseView(
    viewName = "task_focus",
    value = """
        SELECT taskId AS taskId,
               SUM(CASE WHEN status = 'COMPLETED' AND mode = 'POMODORO' THEN 1 ELSE 0 END) AS pomodoros,
               SUM(focusedMillis) AS focusedMillis
        FROM focus_sessions
        WHERE taskId IS NOT NULL AND kind = 'FOCUS' AND status != 'ABANDONED'
        GROUP BY taskId
    """,
)
data class TaskFocusView(
    val taskId: Long,
    val pomodoros: Int,
    val focusedMillis: Long,
)

/** Everything a task row or the detail screen shows. */
data class TaskWithDetails(
    @Embedded val task: TaskEntity,
    @Relation(parentColumn = "projectId", entityColumn = "id") val project: ProjectEntity,
    @Relation(parentColumn = "id", entityColumn = "taskId") val subtasks: List<SubtaskEntity> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(TaskTagCrossRef::class, parentColumn = "taskId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "taskId") val reminders: List<TaskReminderEntity> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "taskId") val focus: TaskFocusView? = null,
) {
    val completedPomodoros: Int get() = focus?.pomodoros ?: 0
    val focusedMillis: Long get() = focus?.focusedMillis ?: 0
    val completedSubtasks: Int get() = subtasks.count { it.isCompleted }
}

data class FolderWithProjects(
    @Embedded val folder: FolderEntity,
    @Relation(parentColumn = "id", entityColumn = "folderId") val projects: List<ProjectEntity> = emptyList(),
)

/** Open work per project, for the project list. */
data class ProjectCounts(
    val projectId: Long,
    val openTasks: Int,
    val completedTasks: Int,
    val estimatedPomodoros: Int,
    /** Sum of estimate x own length, for tasks that override the global length. */
    val customLengthMinutes: Int,
    /** Estimated pomodoros of tasks that use the global length. */
    val defaultLengthPomodoros: Int,
)
