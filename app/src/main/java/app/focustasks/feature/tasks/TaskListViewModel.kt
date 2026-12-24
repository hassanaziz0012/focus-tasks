package app.focustasks.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.todayFlow
import app.focustasks.core.AppContainer
import app.focustasks.data.db.FolderEntity
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.TagEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.db.ViewPrefsEntity
import app.focustasks.data.repo.TaskRepository
import app.focustasks.domain.tasks.ListSummary
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.TaskSection
import app.focustasks.domain.tasks.buildSections
import app.focustasks.domain.tasks.completedSections
import app.focustasks.domain.tasks.contains
import app.focustasks.domain.tasks.defaultViewPrefs
import app.focustasks.domain.tasks.rangeBetween
import app.focustasks.domain.tasks.summarize
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the list is about: its name, colour and icon. */
sealed interface ListHeader {
    data class Smart(val list: SmartList) : ListHeader
    data class InProject(val project: ProjectEntity) : ListHeader
    data class InFolder(val folder: FolderEntity) : ListHeader
    data class Tagged(val tag: TagEntity) : ListHeader

    /** Deleted while (or before) it was open. */
    data object Missing : ListHeader
}

data class TaskListState(
    val scope: TaskScope,
    val today: LocalDate,
    val prefs: ViewPrefsEntity,
    val loading: Boolean = true,
    val header: ListHeader? = null,
    val summary: ListSummary = ListSummary(),
    val sections: List<TaskSection> = emptyList(),
    /** Shown below the open tasks. The Completed list has them in [sections] instead. */
    val completed: List<TaskWithDetails> = emptyList(),
    /** The Completed list loads the recent past first. */
    val hasOlder: Boolean = false,
    val focusing: FocusLink = FocusLink.None,
    val subtasksOpen: Boolean = false,
) {
    /** Tasks in display order. */
    val visibleIds: List<Long>
        get() = sections.flatMap { section -> section.tasks.map { it.task.id } } +
            if (prefs.showCompleted) completed.map { it.task.id } else emptyList()
}

data class PickerLists(
    val projects: List<ProjectEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
)

fun AppContainer.pickerLists(): Flow<PickerLists> =
    combine(projects.observeProjects(), projects.observeFolders(), tags.observeTags(), ::PickerLists)

class TaskListViewModel(private val container: AppContainer, val scope: TaskScope) : ViewModel() {
    private val tasks: TaskRepository = container.tasks

    private val mutableSelection = MutableStateFlow<Set<Long>?>(null)

    /** Null when not selecting; empty while reordering without a selection. */
    val selection: StateFlow<Set<Long>?> = mutableSelection.asStateFlow()
    private var anchor: Long? = null
    private val prefsLock = Mutex()

    private val toggled = MutableStateFlow<Set<Long>>(emptySet())
    private val completedDays = MutableStateFlow(COMPLETED_DAYS)

    val lists: StateFlow<PickerLists> =
        container.pickerLists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickerLists())

    /** Tasks whose subtasks were folded or unfolded by hand, against the setting. */
    val foldChanged: StateFlow<Set<Long>> = toggled.asStateFlow()

    private val initial = TaskListState(scope, container.time.today(), defaultViewPrefs(scope))

    val state: StateFlow<TaskListState> = content()
        .flowOn(container.dispatchers.default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private data class Loaded(
        val today: LocalDate,
        val open: List<TaskWithDetails>,
        val completed: List<TaskWithDetails>,
        val completedCount: Int,
        val focusedToday: Long,
    )

    private fun content(): Flow<TaskListState> = combine(
        container.todayFlow().flatMapLatest(::load),
        header(),
        tasks.observeViewPrefs(scope),
        container.settings.settings.map { it.timer.pomodoroMinutes to it.tasks.showSubtasksInLists }.distinctUntilChanged(),
        container.focusController.state.map { if (it.isActive) it.link else FocusLink.None }.distinctUntilChanged(),
    ) { loaded, header, prefs, (pomodoroMinutes, subtasksOpen), focusing ->
        val completedList = scope == TaskScope.Smart(SmartList.COMPLETED)
        val focused = when {
            completedList || (scope is TaskScope.Smart && scope.list == SmartList.TODAY) -> loaded.focusedToday
            else -> (loaded.open + loaded.completed).sumOf { it.focusedMillis }
        }
        TaskListState(
            scope = scope,
            today = loaded.today,
            prefs = prefs,
            loading = false,
            header = header,
            summary = summarize(loaded.open, loaded.completedCount, focused, pomodoroMinutes),
            sections = if (completedList) {
                completedSections(loaded.completed, container.time::dayOf)
            } else {
                buildSections(loaded.open, prefs, loaded.today)
            },
            completed = if (completedList) emptyList() else loaded.completed,
            hasOlder = completedList && loaded.completedCount > loaded.completed.size,
            focusing = focusing,
            subtasksOpen = subtasksOpen,
        )
    }

    private fun load(today: LocalDate): Flow<Loaded> {
        val dayStart = container.time.startOfDay(today)
        val dayEnd = container.time.startOfDay(today.plusDays(1))
        val focused = container.sessions.observeTotals(today, today).map { it.focusedMillis }
        if (scope !is TaskScope.Smart) {
            return combine(tasks.observe(scope, today), focused) { all, focus ->
                val (completed, open) = all.partition { it.task.isCompleted }
                Loaded(today, open, completed.sortedByDescending { it.task.completedAt }, completed.size, focus)
            }
        }
        if (scope.list == SmartList.COMPLETED) {
            val recent = completedDays.flatMapLatest {
                tasks.observeCompleted(container.time.startOfDay(today.minusDays(it.toLong() - 1)), Long.MAX_VALUE)
            }
            return combine(recent, tasks.observeCompletedCount(0, Long.MAX_VALUE), focused) { completed, count, focus ->
                Loaded(today, emptyList(), completed, count, focus)
            }
        }
        // What was finished today and belonged here.
        return combine(tasks.observe(scope, today), tasks.observeCompleted(dayStart, dayEnd), focused) { open, done, focus ->
            val mine = if (scope.list == SmartList.TODAY) done else done.filter { scope.list.contains(it.task.dueDate, today) }
            Loaded(today, open, mine, mine.size, focus)
        }
    }

    private fun header(): Flow<ListHeader> = when (scope) {
        is TaskScope.Smart -> flowOf(ListHeader.Smart(scope.list))
        is TaskScope.Project -> container.projects.observeProject(scope.id).map { it?.let(ListHeader::InProject) ?: ListHeader.Missing }
        is TaskScope.Folder -> container.projects.observeFolders().map { folders ->
            folders.firstOrNull { it.id == scope.id }?.let(ListHeader::InFolder) ?: ListHeader.Missing
        }
        is TaskScope.Tag -> container.tags.observeTag(scope.id).map { it?.let(ListHeader::Tagged) ?: ListHeader.Missing }
    }

    fun toggleFold(id: Long) = toggled.update { if (id in it) it - id else it + id }

    fun showOlder() = completedDays.update { it + OLDER_DAYS }

    fun changePrefs(change: (ViewPrefsEntity) -> ViewPrefsEntity) {
        viewModelScope.launch { prefsLock.withLock { tasks.setViewPrefs(change(tasks.observeViewPrefs(scope).first())) } }
    }

    fun reorder(ids: List<Long>) {
        container.appScope.launch { tasks.reorder(ids) }
    }

    // Selecting

    /** The first long press starts selecting; the next one selects everything up to that row. */
    fun longPress(id: Long) {
        val from = anchor
        val current = mutableSelection.value
        mutableSelection.value = if (current.isNullOrEmpty() || from == null) {
            setOf(id)
        } else {
            current + rangeBetween(state.value.visibleIds, from, id)
        }
        anchor = id
    }

    fun toggleSelected(id: Long) {
        anchor = id
        mutableSelection.update { it.orEmpty().let { ids -> if (id in ids) ids - id else ids + id } }
    }

    fun startSelecting() {
        mutableSelection.value = emptySet()
    }

    fun selectAll() {
        val all = state.value.visibleIds.toSet()
        mutableSelection.update { if (it == all) emptySet() else all }
    }

    fun clearSelection() {
        anchor = null
        mutableSelection.value = null
    }

    private companion object {
        const val COMPLETED_DAYS = 30
        const val OLDER_DAYS = 180
    }
}
