@file:UseSerializers(LocalDateSerializer::class)

package app.focustasks.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.focustasks.data.LocalDateSerializer
import app.focustasks.domain.timer.StopReason
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

enum class SessionStatus {
    /** Reached its target (a full pomodoro) or a stopped count-up. */
    COMPLETED,

    /** Finished early and kept: the time counts, but it is not a pomodoro. */
    PARTIAL,

    /** Given up. Its time is not counted as focus time by default and it earns no rewards. */
    ABANDONED,
}

/**
 * One focus phase or break. Kept for reports when its task or project is deleted: the ids become null and
 * the snapshot names and colour stay.
 */
@Serializable
@Entity(
    tableName = "focus_sessions",
    foreignKeys = [
        ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(SubtaskEntity::class, ["id"], ["subtaskId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(ProjectEntity::class, ["id"], ["projectId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index("taskId"),
        Index("subtaskId"),
        Index("projectId"),
        Index("startAt"),
        Index("endAt"),
        Index("runId", unique = true),
    ],
)
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** `TimerState.runId`, unique so that a restored timer cannot record twice. Null for manual records. */
    val runId: String? = null,
    val taskId: Long? = null,
    val subtaskId: Long? = null,
    val projectId: Long? = null,
    val taskTitle: String? = null,
    val subtaskTitle: String? = null,
    val projectName: String? = null,
    val projectColor: Int? = null,
    val startAt: Long,
    val endAt: Long,
    /** Time spent, without pauses. */
    val focusedMillis: Long,
    val plannedMillis: Long = 0,
    val kind: TimerPhase = TimerPhase.FOCUS,
    val mode: TimerMode = TimerMode.POMODORO,
    val status: SessionStatus = SessionStatus.COMPLETED,
    val stopReason: StopReason? = null,
    val manual: Boolean = false,
    val note: String = "",
    val createdAt: Long,
    val updatedAt: Long = createdAt,
) {
    val isPomodoro: Boolean
        get() = kind == TimerPhase.FOCUS && mode == TimerMode.POMODORO && status == SessionStatus.COMPLETED
}

/**
 * A focus run that something was already done for, so that an event the timer delivers twice counts once.
 * [key] is "consumer:runId". Written in the same transaction as what it guards.
 */
@Serializable
@Entity(tableName = "handled_runs")
data class HandledRunEntity(@PrimaryKey val key: String, val handledAt: Long)

enum class GoalMetric { FOCUS_MINUTES, POMODOROS, TASKS }

enum class GoalPeriod { DAY, WEEK, MONTH }

/**
 * A goal from [effectiveFrom] on. Changing a goal adds a row, so past days keep the goal they had.
 * [target] 0 means the goal was switched off from that day.
 */
@Serializable
@Entity(
    tableName = "goals",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["projectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("projectId"), Index("metric", "period", "projectId", "effectiveFrom")],
)
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val metric: GoalMetric,
    val period: GoalPeriod,
    val target: Int,
    /** Null = all projects. */
    val projectId: Long? = null,
    val effectiveFrom: LocalDate,
    val createdAt: Long,
)

enum class AppListType { BLOCK, ALLOW }

/** Apps on the strict mode lists. Both lists are kept, so switching mode does not lose the other one. */
@Serializable
@Entity(tableName = "strict_apps", primaryKeys = ["packageName", "listType"])
data class StrictAppEntity(
    val packageName: String,
    val listType: AppListType,
    val label: String,
    val addedAt: Long,
)
