package app.focustasks.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.todayFlow
import app.focustasks.core.AppContainer
import app.focustasks.data.db.FolderEntity
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.TagWithCount
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.domain.tasks.ListSummary
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.TaskSort
import app.focustasks.domain.tasks.contains
import app.focustasks.domain.tasks.remainingEstimateMinutes
import app.focustasks.domain.tasks.summarize
import app.focustasks.domain.tasks.taskComparator
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ProjectItem(val project: ProjectEntity, val openTasks: Int = 0, val minutes: Int = 0)

data class FolderItem(val folder: FolderEntity, val projects: List<ProjectItem> = emptyList())

/** The overview of all lists. */
data class TasksState(
    val today: LocalDate,
    val loading: Boolean = true,
    /** Nothing was ever added, finished or focused on: show the way in. */
    val newcomer: Boolean = false,
    val summary: ListSummary = ListSummary(),
    /** Today's first tasks. */
    val upNext: List<TaskWithDetails> = emptyList(),
    val overdue: Int = 0,
    val counts: Map<SmartList, Int> = emptyMap(),
    val hiddenLists: Set<SmartList> = emptySet(),
    /** Projects without a folder; the inbox is the first. */
    val projects: List<ProjectItem> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val tags: List<TagWithCount> = emptyList(),
    val focusing: FocusLink = FocusLink.None,
)

class TasksViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<TasksState> = content()
        .flowOn(container.dispatchers.default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksState(container.time.today()))

    private data class Lists(val projects: List<ProjectEntity>, val folders: List<FolderEntity>, val tags: List<TagWithCount>)

    private data class Day(val today: LocalDate, val completed: Int, val focusedMillis: Long, val nothingYet: Boolean)

    private fun content(): Flow<TasksState> = combine(
        container.tasks.observe(TaskScope.Smart(SmartList.ALL)),
        container.todayFlow().flatMapLatest(::day),
        combine(container.projects.observeProjects(), container.projects.observeFolders(), container.tags.observeTagsWithCounts(), ::Lists),
        container.settings.settings.map { it.timer.pomodoroMinutes to it.tasks.hiddenSmartLists }.distinctUntilChanged(),
        container.focusController.state.map { if (it.isActive) it.link else FocusLink.None }.distinctUntilChanged(),
    ) { open, day, lists, (pomodoroMinutes, hidden), focusing ->
        val today = open.filter { SmartList.TODAY.contains(it.task.dueDate, day.today) }
        val byProject = open.groupBy { it.task.projectId }
        fun item(project: ProjectEntity): ProjectItem {
            val mine = byProject[project.id].orEmpty()
            return ProjectItem(project, mine.size, mine.sumOf { it.remainingEstimateMinutes(pomodoroMinutes) })
        }
        TasksState(
            today = day.today,
            loading = false,
            newcomer = open.isEmpty() && day.nothingYet,
            summary = summarize(today, day.completed, day.focusedMillis, pomodoroMinutes),
            upNext = today.sortedWith(upNextOrder(day.today)).take(UP_NEXT),
            overdue = today.count { it.task.dueDate!!.isBefore(day.today) },
            counts = SmartList.entries.filter { it != SmartList.COMPLETED }
                .associateWith { list -> open.count { list.contains(it.task.dueDate, day.today) } },
            hiddenLists = hidden,
            projects = lists.projects.filter { it.folderId == null }.map(::item),
            folders = lists.folders.map { folder -> FolderItem(folder, lists.projects.filter { it.folderId == folder.id }.map(::item)) },
            tags = lists.tags,
            focusing = focusing,
        )
    }

    private fun day(today: LocalDate): Flow<Day> = combine(
        container.tasks.observeCompletedCount(container.time.startOfDay(today), container.time.startOfDay(today.plusDays(1))),
        container.sessions.observeTotals(today, today),
        container.tasks.observeCompletedCount(0, Long.MAX_VALUE),
        container.sessions.observeRecent(1),
    ) { completed, focus, ever, records -> Day(today, completed, focus.focusedMillis, ever == 0 && records.isEmpty()) }

    companion object {
        const val UP_NEXT = 3

        /** Today's tasks before old ones: by time, then by priority. */
        fun upNextOrder(today: LocalDate): Comparator<TaskWithDetails> =
            compareByDescending<TaskWithDetails> { it.task.pinned }
                .thenByDescending { it.task.dueDate == today }
                .thenBy(nullsLast()) { it.task.startMinute }
                .then(taskComparator(TaskSort.PRIORITY, descending = false))
    }
}
