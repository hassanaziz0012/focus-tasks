package app.focustasks.feature.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.AppContainer
import app.focustasks.core.todayFlow
import app.focustasks.data.db.HabitCheckInEntity
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitSchedule
import app.focustasks.data.db.HabitWithReminders
import app.focustasks.domain.habits.HabitRules
import app.focustasks.domain.habits.HabitStats
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One habit as the list shows it. */
data class HabitRow(
    val habit: HabitEntity,
    val count: Int,
    val scheduledToday: Boolean,
    val stats: HabitStats,
    /** The last seven days, today last: done, scheduled or free. */
    val week: List<DayMark>,
    val doneThisWeek: Int,
) {
    val done: Boolean get() = count >= habit.targetCount
}

enum class DayMark { DONE, MISSED, FREE }

/** A repeating task that is due, shown among the habits. */
data class RepeatingTask(val id: Long, val title: String)

data class HabitsUiState(
    val loading: Boolean = true,
    val habits: List<HabitRow> = emptyList(),
    val archived: List<HabitEntity> = emptyList(),
    val repeating: List<RepeatingTask> = emptyList(),
)

private val FIRST_DAY: LocalDate = LocalDate.of(2000, 1, 1)
private val LAST_DAY: LocalDate = LocalDate.of(9999, 12, 31)

class HabitsViewModel(private val container: AppContainer) : ViewModel() {
    private val service = container.habitsModule.service

    val state = combine(
        container.habits.observeActive(),
        container.habits.observeArchived(),
        container.habits.observeCheckIns(FIRST_DAY, LAST_DAY),
        container.todayFlow().flatMapLatest { today -> container.tasks.observe(TaskScope.Smart(SmartList.TODAY), today).map { today to it } },
        container.settings.settings.map { it.general.firstDayOfWeek() }.distinctUntilChanged(),
    ) { active, archived, checkIns, (today, tasks), weekStart ->
        val byHabit = checkIns.groupBy { it.habitId }
        HabitsUiState(
            loading = false,
            habits = active.map { row(it.habit, byHabit[it.habit.id].orEmpty(), today, weekStart) },
            archived = archived.map { it.habit },
            repeating = tasks.filter { it.task.recurrence != null }.map { RepeatingTask(it.task.id, it.task.title) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitsUiState())

    private fun row(habit: HabitEntity, checkIns: List<HabitCheckInEntity>, today: LocalDate, weekStart: DayOfWeek): HabitRow {
        val mpm = container.overrides.millisPerMinute
        val done = HabitRules.doneDays(habit, checkIns, mpm)
        return HabitRow(
            habit = habit,
            count = HabitRules.dayCount(habit, checkIns.firstOrNull { it.date == today }, mpm),
            scheduledToday = HabitRules.isScheduled(habit, today),
            stats = HabitRules.stats(habit, done, today, weekStart),
            week = (6L downTo 0L).map { back ->
                val day = today.minusDays(back)
                when {
                    day in done -> DayMark.DONE
                    habit.schedule == HabitSchedule.TIMES_PER_WEEK || day.isBefore(habit.startDate) ||
                        !HabitRules.isScheduled(habit, day) -> DayMark.FREE

                    else -> DayMark.MISSED
                }
            },
            doneThisWeek = HabitRules.doneInWeek(done, today, weekStart),
        )
    }

    // Writes outlive the screen.
    private fun write(block: suspend () -> Unit) {
        container.appScope.launch { block() }
    }

    fun tap(habitId: Long) = write { service.tap(habitId, container.time.today()) }
    fun restore(habitId: Long) = write { service.setArchived(habitId, false) }
    fun completeTask(id: Long) = write { container.tasks.setCompleted(setOf(id), true) }

    /** Moves a habit one place up or down. */
    fun move(habitId: Long, by: Int) = write {
        val ids = state.value.habits.map { it.habit.id }.toMutableList()
        val from = ids.indexOf(habitId)
        val to = from + by
        if (from >= 0 && to in ids.indices) {
            ids[from] = ids[to].also { ids[to] = ids[from] }
            container.habits.reorder(ids)
        }
    }
}

data class HabitDetailUiState(
    val habit: HabitEntity? = null,
    val deleted: Boolean = false,
    val counts: Map<LocalDate, Int> = emptyMap(),
    val stats: HabitStats = HabitStats(0, 0, 0f, 0),
    val today: LocalDate = FIRST_DAY,
    val month: YearMonth = YearMonth.from(today),
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
)

class HabitDetailViewModel(private val container: AppContainer, private val habitId: Long) : ViewModel() {
    private val service = container.habitsModule.service
    private val month = MutableStateFlow(YearMonth.from(container.time.today()))

    val state = combine(
        container.habits.observeHabit(habitId),
        container.habits.observeCheckIns(habitId),
        month,
        container.todayFlow(),
        container.settings.settings.map { it.general.firstDayOfWeek() }.distinctUntilChanged(),
    ) { found: HabitWithReminders?, checkIns, shown, today, weekStart ->
        val habit = found?.habit ?: return@combine HabitDetailUiState(deleted = true, today = today)
        val mpm = container.overrides.millisPerMinute
        HabitDetailUiState(
            habit = habit,
            counts = checkIns.associate { it.date to HabitRules.dayCount(habit, it, mpm) },
            stats = HabitRules.stats(habit, HabitRules.doneDays(habit, checkIns, mpm), today, weekStart),
            today = today,
            month = shown,
            weekStart = weekStart,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitDetailUiState(today = container.time.today()))

    private fun write(block: suspend () -> Unit) {
        container.appScope.launch { block() }
    }

    fun showMonth(months: Long) {
        val next = month.value.plusMonths(months)
        if (!next.isAfter(YearMonth.from(container.time.today()))) month.value = next
    }

    fun tap(date: LocalDate) = write { service.tap(habitId, date) }
    fun setCount(date: LocalDate, count: Int) = write { service.setCount(habitId, date, count) }
    fun archive(archived: Boolean) = write { service.setArchived(habitId, archived) }
    fun delete() = write { service.delete(habitId) }

    fun startFocus(then: () -> Unit) {
        val habit = state.value.habit ?: return
        viewModelScope.launch {
            service.startFocus(habit)
            then()
        }
    }

    val canFocus: Boolean get() = state.value.habit?.focusLink.let { it != null && it != HabitFocusLink.NONE }
}
