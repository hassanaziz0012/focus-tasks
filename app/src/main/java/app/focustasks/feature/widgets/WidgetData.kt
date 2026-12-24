package app.focustasks.feature.widgets

import app.focustasks.core.AppContainer
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.ProjectStatus
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.goalOn
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.TimerState
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class WidgetTask(
    val id: Long,
    val title: String,
    val priority: Priority,
    val projectName: String,
    val dueDate: LocalDate?,
    val overdue: Boolean,
)

data class TasksWidgetState(
    val scope: TaskScope,
    /** Null for Today; the widget names it. */
    val projectName: String?,
    val today: LocalDate,
    val tasks: List<WidgetTask>,
    val total: Int,
    /** The chosen project was deleted or archived. */
    val missing: Boolean = false,
)

data class TimerWidgetState(
    val timer: TimerState,
    val taskTitle: String?,
    /** Length of the waiting phase while nothing runs. */
    val idleMillis: Long,
)

data class GoalProgress(val metric: GoalMetric, val done: Int, val target: Int) {
    val fraction: Float get() = (done.toFloat() / target).coerceIn(0f, 1f)
}

data class StatsWidgetState(
    val todayMillis: Long,
    val todayPomodoros: Int,
    val monthMillis: Long,
    val goal: GoalProgress?,
)

/** Builds what the widgets show. "Today" is read when a flow is created; refreshing creates new flows. */
class WidgetData(private val container: AppContainer) {
    fun tasks(scopeKey: String): Flow<TasksWidgetState> {
        val today = container.time.today()
        val scope = TaskScope.parse(scopeKey)
        if (scope !is TaskScope.Project) {
            val smart = TaskScope.Smart(SmartList.TODAY)
            return container.tasks.observe(smart, today).map { state(smart, null, today, it) }
        }
        return container.projects.observeProject(scope.id).flatMapLatest { project ->
            if (project == null || project.status != ProjectStatus.ACTIVE) {
                flowOf(TasksWidgetState(scope, project?.name, today, emptyList(), 0, missing = true))
            } else {
                container.tasks.observe(scope, today).map { state(scope, project.name, today, it) }
            }
        }
    }

    private fun state(scope: TaskScope, name: String?, today: LocalDate, all: List<TaskWithDetails>): TasksWidgetState {
        val open = all.filterNot { it.task.isCompleted }
        return TasksWidgetState(
            scope = scope,
            projectName = name,
            today = today,
            tasks = open.take(MAX_TASKS).map {
                WidgetTask(
                    id = it.task.id,
                    title = it.task.title,
                    priority = it.task.priority,
                    projectName = it.project.name,
                    dueDate = it.task.dueDate,
                    overdue = it.task.dueDate?.isBefore(today) == true,
                )
            },
            total = open.size,
        )
    }

    fun timer(): Flow<TimerWidgetState> =
        combine(container.focusController.state, container.settings.settings) { timer, settings -> timer to settings }
            .flatMapLatest { (timer, settings) ->
                val taskId = timer.link.taskId
                val task = if (taskId == null) flowOf(null) else container.tasks.observeTask(taskId)
                task.map { details ->
                    val own = details?.task?.pomodoroMinutes?.takeIf { timer.isFocus }
                    TimerWidgetState(
                        timer = timer,
                        taskTitle = details?.subtasks?.firstOrNull { it.id == timer.link.subtaskId }?.title ?: details?.task?.title,
                        idleMillis = (own ?: settings.timer.minutesOf(timer.phase)) * container.overrides.millisPerMinute,
                    )
                }
            }

    fun stats(): Flow<StatsWidgetState> {
        val today = container.time.today()
        return combine(
            container.sessions.observeTotals(today, today),
            container.sessions.observeTotals(today.withDayOfMonth(1), today),
            container.goals.observeGoals(),
            container.tasks.observeCompletedCount(container.time.startOfDay(today), container.time.startOfDay(today.plusDays(1))),
        ) { day, month, goals, completed ->
            val goal = GoalMetric.entries.firstNotNullOfOrNull { metric ->
                goals.goalOn(today, metric, GoalPeriod.DAY)?.let { target ->
                    val done = when (metric) {
                        GoalMetric.FOCUS_MINUTES -> (day.focusedMillis / 60_000).toInt()
                        GoalMetric.POMODOROS -> day.pomodoros
                        GoalMetric.TASKS -> completed
                    }
                    GoalProgress(metric, done, target)
                }
            }
            StatsWidgetState(day.focusedMillis, day.pomodoros, month.focusedMillis, goal)
        }
    }

    private companion object {
        /** More than fits on any screen; RemoteViews have a size limit. */
        const val MAX_TASKS = 30
    }
}
