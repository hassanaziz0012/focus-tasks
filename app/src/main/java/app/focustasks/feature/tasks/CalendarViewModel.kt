package app.focustasks.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.todayFlow
import app.focustasks.core.AppContainer
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.domain.tasks.TaskSort
import app.focustasks.domain.tasks.TimeBlock
import app.focustasks.domain.tasks.dayInMonth
import app.focustasks.domain.tasks.monthGrid
import app.focustasks.domain.tasks.taskComparator
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerPhase
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class CalendarMode { MONTH, WEEK, DAY }

/** What a day cell shows: a dot per open task's project colour, and whether something was finished. */
data class DayMarks(val open: Int, val completed: Int, val colors: List<Int>)

data class CalendarState(
    val today: LocalDate,
    val selected: LocalDate = today,
    val mode: CalendarMode = CalendarMode.MONTH,
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
    val loading: Boolean = true,
    val marks: Map<LocalDate, DayMarks> = emptyMap(),
    val open: List<TaskWithDetails> = emptyList(),
    val completed: List<TaskWithDetails> = emptyList(),
    /** Focus sessions and scheduled tasks of the selected day, in minutes after the start of the user's day. */
    val sessions: List<TimeBlock<FocusSessionEntity>> = emptyList(),
    val scheduled: List<TimeBlock<TaskWithDetails>> = emptyList(),
    val focusedMillis: Long = 0,
    val dayStartMinutes: Int = 0,
    /** Minutes after the start of the user's day, when today is shown. */
    val nowMinute: Int? = null,
    val focusing: FocusLink = FocusLink.None,
    val expanded: Set<Long> = emptySet(),
)

class CalendarViewModel(private val container: AppContainer) : ViewModel() {
    private data class View(val selected: LocalDate, val mode: CalendarMode)

    private val view = MutableStateFlow(View(container.time.today(), CalendarMode.MONTH))
    private val expanded = MutableStateFlow<Set<Long>>(emptySet())
    private val weekStart = container.settings.settings.map { it.general.firstDayOfWeek() }.distinctUntilChanged()

    val state: StateFlow<CalendarState> = content()
        .flowOn(container.dispatchers.default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarState(container.time.today()))

    private fun content(): Flow<CalendarState> {
        // Neighbouring months are loaded too, so that swiping shows their marks at once.
        val month = view.map { YearMonth.from(it.selected) }.distinctUntilChanged()
        val tasks = combine(month, weekStart, ::Pair).flatMapLatest { (month, weekStart) ->
            container.tasks.observeDue(
                monthGrid(month.minusMonths(1), weekStart).first(),
                monthGrid(month.plusMonths(1), weekStart).last(),
            )
        }
        val sessions = view.map { it.selected }.distinctUntilChanged().flatMapLatest { day ->
            container.sessions.observeDays(day, day).map { day to it }
        }
        val focusing = container.focusController.state.map { if (it.isActive) it.link else FocusLink.None }.distinctUntilChanged()
        return combine(
            combine(view, weekStart, container.todayFlow(), ::Triple),
            tasks,
            sessions,
            focusing,
            expanded,
        ) { (view, weekStart, today), loaded, (sessionDay, sessions), link, unfolded ->
            build(view, weekStart, today, loaded, if (sessionDay == view.selected) sessions else emptyList())
                .copy(focusing = link, expanded = unfolded)
        }
    }

    private fun build(
        view: View,
        weekStart: DayOfWeek,
        today: LocalDate,
        tasks: List<TaskWithDetails>,
        sessions: List<FocusSessionEntity>,
    ): CalendarState {
        val day = view.selected
        val dayStart = container.time.dayStartMinutes()
        val base = container.time.startOfDay(day)
        fun minute(millis: Long) = ((millis - base) / 60_000).toInt().coerceIn(0, DAY_MINUTES)
        val (completed, open) = tasks.filter { it.task.dueDate == day }.partition { it.task.isCompleted }
        val kept = sessions.filter { it.kind == TimerPhase.FOCUS && it.status != SessionStatus.ABANDONED }
        return CalendarState(
            today = today,
            selected = day,
            mode = view.mode,
            weekStart = weekStart,
            loading = false,
            marks = tasks.groupBy { it.task.dueDate!! }.mapValues { (_, due) ->
                val (done, left) = due.partition { it.task.isCompleted }
                DayMarks(left.size, done.size, left.map { it.project.color }.distinct().take(3))
            },
            open = open.sortedWith(compareBy(nullsLast<Int>()) { item: TaskWithDetails -> item.task.startMinute }.then(taskComparator(TaskSort.PRIORITY, false))),
            completed = completed.sortedByDescending { it.task.completedAt },
            sessions = kept.map { TimeBlock(it, minute(it.startAt), minute(it.endAt)) },
            scheduled = (open + completed).mapNotNull { item ->
                val start = item.task.startMinute?.let { Math.floorMod(it - dayStart, DAY_MINUTES) } ?: return@mapNotNull null
                TimeBlock(item, start, (start + (item.task.durationMinutes ?: DEFAULT_MINUTES)).coerceAtMost(DAY_MINUTES))
            },
            // A session over midnight belongs to the day it started on, like in the reports.
            focusedMillis = kept.filter { container.time.dayOf(it.startAt) == day }.sumOf { it.focusedMillis },
            dayStartMinutes = dayStart,
            nowMinute = if (day == today) minute(container.time.nowMillis()) else null,
        )
    }

    fun select(day: LocalDate) = view.update { it.copy(selected = day) }
    fun setMode(mode: CalendarMode) = view.update { it.copy(mode = mode) }
    fun toggle(id: Long) = expanded.update { if (id in it) it - id else it + id }

    /** One month, week or day on or back. */
    fun step(by: Long) = view.update {
        it.copy(
            selected = when (it.mode) {
                CalendarMode.MONTH -> dayInMonth(YearMonth.from(it.selected).plusMonths(by), it.selected, container.time.today())
                CalendarMode.WEEK -> it.selected.plusWeeks(by)
                CalendarMode.DAY -> it.selected.plusDays(by)
            },
        )
    }

    private companion object {
        const val DAY_MINUTES = 24 * 60

        /** Height of a task without a duration. */
        const val DEFAULT_MINUTES = 30
    }
}
