package app.focustasks.domain.tasks

import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.db.ViewPrefsEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** What a list looks like until the user changes it. */
fun defaultViewPrefs(scope: TaskScope): ViewPrefsEntity = when (scope) {
    is TaskScope.Project -> ViewPrefsEntity(scope.key)
    is TaskScope.Folder -> ViewPrefsEntity(scope.key, grouping = TaskGrouping.PROJECT)
    is TaskScope.Tag -> ViewPrefsEntity(scope.key, sort = TaskSort.DUE_DATE, grouping = TaskGrouping.PROJECT)
    is TaskScope.Smart -> when (scope.list) {
        SmartList.TODAY, SmartList.WEEK, SmartList.PLANNED ->
            ViewPrefsEntity(scope.key, sort = TaskSort.DUE_DATE, grouping = TaskGrouping.DATE)
        SmartList.TOMORROW -> ViewPrefsEntity(scope.key, sort = TaskSort.DUE_DATE, grouping = TaskGrouping.PROJECT)
        SmartList.SOMEDAY, SmartList.ALL -> ViewPrefsEntity(scope.key, grouping = TaskGrouping.PROJECT)
        SmartList.COMPLETED -> ViewPrefsEntity(scope.key, grouping = TaskGrouping.DATE)
    }
}

/** The heading above a group of tasks. [key] is stable, for list keys and test tags. */
sealed interface TaskGroup {
    val key: String

    data object All : TaskGroup {
        override val key get() = "all"
    }

    data object Overdue : TaskGroup {
        override val key get() = "overdue"
    }

    data class Day(val date: LocalDate) : TaskGroup {
        override val key get() = "day:$date"
    }

    data object NoDate : TaskGroup {
        override val key get() = "no_date"
    }

    data class InProject(val project: ProjectEntity) : TaskGroup {
        override val key get() = "project:${project.id}"
    }

    data class WithPriority(val priority: Priority) : TaskGroup {
        override val key get() = "priority:${priority.name}"
    }
}

data class TaskSection(val group: TaskGroup, val tasks: List<TaskWithDetails>)

/** Pinned tasks always come first; ties keep the manual order, so a list never jumps around. */
fun taskComparator(sort: TaskSort, descending: Boolean): Comparator<TaskWithDetails> {
    val manual = compareBy<TaskWithDetails> { it.task.sortOrder }.thenBy { it.task.id }
    val byDue = compareBy<TaskWithDetails, Int?>(nullsLast()) { it.task.startMinute }
    fun <T : Comparable<T>> direction(): Comparator<T> = if (descending) reverseOrder() else naturalOrder()
    val main: Comparator<TaskWithDetails> = when (sort) {
        TaskSort.MANUAL -> if (descending) manual.reversed() else manual
        // Tasks without a date come last in both directions.
        TaskSort.DUE_DATE -> compareBy<TaskWithDetails, LocalDate?>(nullsLast(direction())) { it.task.dueDate }.then(byDue)
        // The natural way to sort by priority is the highest first.
        TaskSort.PRIORITY -> if (descending) compareBy { it.task.priority } else compareByDescending { it.task.priority }
        TaskSort.CREATED -> if (descending) compareBy { it.task.createdAt } else compareByDescending { it.task.createdAt }
        TaskSort.TITLE -> Comparator.comparing({ it.task.title }, String.CASE_INSENSITIVE_ORDER.let { if (descending) it.reversed() else it })
        TaskSort.PROJECT -> projectOrder.let { if (descending) it.reversed() else it }
    }
    return compareByDescending<TaskWithDetails> { it.task.pinned }.then(main).then(manual)
}

/** The inbox first, then in the user's order. */
private val projectOrder: Comparator<TaskWithDetails> =
    compareByDescending<TaskWithDetails> { it.project.isInbox }.thenBy { it.project.sortOrder }.thenBy { it.project.id }

/** Sorts and splits open tasks. Empty groups do not appear. */
fun buildSections(tasks: List<TaskWithDetails>, prefs: ViewPrefsEntity, today: LocalDate): List<TaskSection> {
    val sorted = tasks.sortedWith(taskComparator(prefs.sort, prefs.descending))
    val order: Comparator<TaskWithDetails>? = when (prefs.grouping) {
        TaskGrouping.NONE -> null
        TaskGrouping.PROJECT -> projectOrder
        TaskGrouping.DATE -> compareBy(nullsLast()) { it.task.dueDate }
        TaskGrouping.PRIORITY -> compareByDescending { it.task.priority }
    }
    // Sorting is stable, so the chosen sort still holds within a group.
    return (if (order == null) sorted else sorted.sortedWith(order))
        .groupBy { it.groupIn(prefs.grouping, today) }
        .map { (group, members) ->
            // Several days share the overdue heading, so their members have to be sorted together.
            TaskSection(group, if (group == TaskGroup.Overdue) members.sortedWith(taskComparator(prefs.sort, prefs.descending)) else members)
        }
}

private fun TaskWithDetails.groupIn(grouping: TaskGrouping, today: LocalDate): TaskGroup = when (grouping) {
    TaskGrouping.NONE -> TaskGroup.All
    TaskGrouping.PROJECT -> TaskGroup.InProject(project)
    TaskGrouping.PRIORITY -> TaskGroup.WithPriority(task.priority)
    TaskGrouping.DATE -> {
        val due = task.dueDate
        when {
            due == null -> TaskGroup.NoDate
            due.isBefore(today) -> TaskGroup.Overdue
            else -> TaskGroup.Day(due)
        }
    }
}

/** Completed tasks by the day they were finished, newest first. */
fun completedSections(tasks: List<TaskWithDetails>, dayOf: (Long) -> LocalDate): List<TaskSection> = tasks
    .filter { it.task.isCompleted }
    .sortedByDescending { it.task.completedAt }
    .groupBy { dayOf(it.task.completedAt!!) }
    .map { (day, members) -> TaskSection(TaskGroup.Day(day), members) }

/** Whether an open task belongs in a smart list. Mirrors the queries of `TaskDao`. */
fun SmartList.contains(due: LocalDate?, today: LocalDate): Boolean = when (this) {
    SmartList.TODAY -> due != null && !due.isAfter(today)
    SmartList.TOMORROW -> due == today.plusDays(1)
    SmartList.WEEK -> due != null && !due.isBefore(today) && !due.isAfter(today.plusDays(6))
    SmartList.PLANNED -> due != null
    SmartList.SOMEDAY -> due == null
    SmartList.ALL, SmartList.COMPLETED -> true
}

/** Planned time that is still ahead: the pomodoros left, in the length this task uses. */
fun TaskWithDetails.remainingEstimateMinutes(defaultPomodoroMinutes: Int): Int =
    (task.estimatedPomodoros - completedPomodoros).coerceAtLeast(0) * (task.pomodoroMinutes ?: defaultPomodoroMinutes)

/** The numbers at the top of a list. */
data class ListSummary(
    val openTasks: Int = 0,
    val estimatedMinutes: Int = 0,
    val focusedMillis: Long = 0,
    val completedTasks: Int = 0,
)

fun summarize(open: List<TaskWithDetails>, completed: Int, focusedMillis: Long, defaultPomodoroMinutes: Int) = ListSummary(
    openTasks = open.size,
    estimatedMinutes = open.sumOf { it.remainingEstimateMinutes(defaultPomodoroMinutes) },
    focusedMillis = focusedMillis,
    completedTasks = completed,
)

/** Extends a selection from [anchor] to [to] in display order. */
fun rangeBetween(order: List<Long>, anchor: Long, to: Long): Set<Long> {
    val a = order.indexOf(anchor)
    val b = order.indexOf(to)
    if (a < 0 || b < 0) return setOf(to)
    return order.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
}

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

enum class ReminderPreset { AT_START, TEN_MINUTES_BEFORE, HOUR_BEFORE, MORNING, EVENING_BEFORE, IN_AN_HOUR, TOMORROW_MORNING }

private val MORNING = LocalTime.of(9, 0)
private val EVENING = LocalTime.of(18, 0)

/** Useful reminder times for a task, only those still ahead and without doubles. */
fun reminderPresets(due: LocalDate?, startMinute: Int?, now: LocalDateTime): List<Pair<ReminderPreset, LocalDateTime>> = buildList {
    if (due != null) {
        startMinute?.let { due.atStartOfDay().plusMinutes(it.toLong()) }?.let { start ->
            add(ReminderPreset.AT_START to start)
            add(ReminderPreset.TEN_MINUTES_BEFORE to start.minusMinutes(10))
            add(ReminderPreset.HOUR_BEFORE to start.minusHours(1))
        }
        add(ReminderPreset.MORNING to due.atTime(MORNING))
        add(ReminderPreset.EVENING_BEFORE to due.minusDays(1).atTime(EVENING))
    }
    add(ReminderPreset.IN_AN_HOUR to now.plusHours(1).truncatedTo(ChronoUnit.MINUTES))
    add(ReminderPreset.TOMORROW_MORNING to now.toLocalDate().plusDays(1).atTime(MORNING))
}.filter { it.second.isAfter(now) }.distinctBy { it.second }

/** When the due date moves, reminders keep their distance to it. */
fun shiftReminders(times: List<LocalDateTime>, from: LocalDate?, to: LocalDate?): List<LocalDateTime> =
    if (from == null || to == null) times else ChronoUnit.DAYS.between(from, to).let { days -> times.map { it.plusDays(days) } }

/** What a new task gets from the list it is added to. */
data class NewTaskDefaults(val projectId: Long? = null, val dueDate: LocalDate? = null, val tagId: Long? = null, val folderId: Long? = null)

fun newTaskDefaults(scope: TaskScope?, today: LocalDate): NewTaskDefaults = when (scope) {
    null -> NewTaskDefaults()
    is TaskScope.Project -> NewTaskDefaults(projectId = scope.id)
    is TaskScope.Folder -> NewTaskDefaults(folderId = scope.id)
    is TaskScope.Tag -> NewTaskDefaults(tagId = scope.id)
    is TaskScope.Smart -> when (scope.list) {
        SmartList.TODAY, SmartList.WEEK, SmartList.PLANNED -> NewTaskDefaults(dueDate = today)
        SmartList.TOMORROW -> NewTaskDefaults(dueDate = today.plusDays(1))
        SmartList.SOMEDAY, SmartList.ALL, SmartList.COMPLETED -> NewTaskDefaults()
    }
}
