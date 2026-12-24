package app.focustasks.feature.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.AppContainer
import app.focustasks.core.todayFlow
import app.focustasks.data.settings.ReportPeriod
import app.focustasks.domain.reports.DateRange
import app.focustasks.domain.reports.GoalProgress
import app.focustasks.domain.reports.Report
import app.focustasks.domain.reports.ReportCalendar
import app.focustasks.domain.reports.ReportFilter
import app.focustasks.domain.reports.Totals
import app.focustasks.domain.reports.buildReport
import app.focustasks.domain.reports.dailyTotals
import app.focustasks.domain.reports.goalProgress
import app.focustasks.domain.reports.sum
import app.focustasks.domain.tasks.TaskScope
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Choice(val id: Long, val name: String)

data class ReportsUiState(
    val today: LocalDate,
    val calendar: ReportCalendar,
    val period: ReportPeriod = ReportPeriod.WEEK,
    /** Null while loading. */
    val report: Report? = null,
    val todayTotals: Totals = Totals(),
    val weekTotals: Totals = Totals(),
    val allTotals: Totals = Totals(),
    val goals: List<GoalProgress> = emptyList(),
    val projects: List<Choice> = emptyList(),
    val tags: List<Choice> = emptyList(),
    val projectId: Long? = null,
    val tagId: Long? = null,
    val canGoNext: Boolean = false,
) {
    val filtered: Boolean get() = projectId != null || tagId != null
}

private data class Selection(
    /** Null is today. */
    val anchor: LocalDate? = null,
    val custom: DateRange? = null,
    val projectId: Long? = null,
    val tagId: Long? = null,
)

class ReportsViewModel(private val container: AppContainer) : ViewModel() {
    private val selection = MutableStateFlow(Selection())

    private val tagTasks = selection.map { it.tagId }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else container.tasks.observe(TaskScope.Tag(id)).map { list -> list.map { it.task.id }.toSet() }
    }

    private val choices = combine(container.projects.observeAllProjects(), container.tags.observeTags()) { projects, tags ->
        projects.map { Choice(it.id, it.name) } to tags.map { Choice(it.id, it.name) }
    }

    private val inputs = combine(container.observeReportData(), tagTasks, container.goals.observeGoals(), choices, ::Inputs)

    val state: StateFlow<ReportsUiState> = combine(
        inputs,
        selection,
        container.settings.settings,
        container.todayFlow(),
    ) { input, selected, settings, today ->
        val calendar = container.reportCalendar()
        val period = settings.reports.lastPeriod
        val anchor = selected.anchor ?: today
        // Deleted projects and tags drop out of the filter.
        val projectId = selected.projectId?.takeIf { id -> input.choices.first.any { it.id == id } }
        val tagId = selected.tagId?.takeIf { id -> input.choices.second.any { it.id == id } }
        val filter = ReportFilter(projectId, input.tagTasks.takeIf { tagId != null })
        val report = buildReport(filter.apply(input.data), calendar, period, anchor, today, selected.custom)
        val all = dailyTotals(input.data, calendar)
        ReportsUiState(
            today = today,
            calendar = calendar,
            period = period,
            report = report,
            todayTotals = all.sum(DateRange(today, today)),
            weekTotals = all.sum(calendar.weekOf(today)),
            allTotals = all.values.fold(Totals()) { a, b ->
                Totals(a.focusedMillis + b.focusedMillis, a.pomodoros + b.pomodoros, a.tasks + b.tasks)
            },
            goals = goalProgress(input.goals, all, calendar, today),
            projects = input.choices.first,
            tags = input.choices.second,
            projectId = projectId,
            tagId = tagId,
            canGoNext = report.range.to.isBefore(today),
        )
    }.flowOn(container.dispatchers.default).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ReportsUiState(container.time.today(), container.reportCalendar(), container.settings.settings.value.reports.lastPeriod),
    )

    fun selectPeriod(period: ReportPeriod) {
        val current = state.value
        if (period == ReportPeriod.CUSTOM) {
            // Start from what is on screen.
            selection.update { it.copy(custom = it.custom ?: current.report?.range) }
        }
        viewModelScope.launch {
            container.settings.update { it.copy(reports = it.reports.copy(lastPeriod = period)) }
        }
    }

    fun move(steps: Int) {
        val current = state.value
        val range = current.report?.range ?: return
        if (steps > 0 && !current.canGoNext) return
        selection.update {
            if (current.period == ReportPeriod.CUSTOM) {
                val days = steps.toLong() * range.dayCount
                it.copy(custom = DateRange(range.from.plusDays(days), range.to.plusDays(days)))
            } else {
                val next = current.calendar.shift(current.period, it.anchor ?: current.today, steps)
                it.copy(anchor = next.takeUnless { day -> current.today in current.calendar.range(current.period, day) })
            }
        }
    }

    fun setCustomFrom(day: LocalDate) = setCustom { DateRange(day, maxOf(day, it.to)) }

    fun setCustomTo(day: LocalDate) = setCustom { DateRange(minOf(day, it.from), day) }

    private fun setCustom(change: (DateRange) -> DateRange) {
        val range = state.value.report?.range ?: return
        selection.update { it.copy(custom = change(range)) }
    }

    /** Opens the report of one day, from the calendar. */
    fun openDay(day: LocalDate) {
        selection.update { it.copy(anchor = day) }
        selectPeriod(ReportPeriod.DAY)
    }

    fun filter(projectId: Long?, tagId: Long?) = selection.update { it.copy(projectId = projectId, tagId = tagId) }

    private data class Inputs(
        val data: app.focustasks.domain.reports.ReportData,
        val tagTasks: Set<Long>?,
        val goals: List<app.focustasks.data.db.GoalEntity>,
        val choices: Pair<List<Choice>, List<Choice>>,
    )
}
