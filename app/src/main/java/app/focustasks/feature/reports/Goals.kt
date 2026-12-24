@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.DurationPickerDialog
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.formatDuration
import app.focustasks.core.todayFlow
import app.focustasks.data.db.GoalEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.repo.goalOn
import app.focustasks.domain.reports.GoalDay
import app.focustasks.domain.reports.GoalProgress
import app.focustasks.domain.reports.ReportCalendar
import app.focustasks.domain.reports.dailyTotals
import app.focustasks.domain.reports.goalDay
import app.focustasks.domain.reports.goalProgress
import app.focustasks.domain.reports.goalStreak
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object GoalsTags {
    const val CALENDAR = "goals_calendar"
    const val STREAK = "goals_streak"
    const val PREVIOUS = "goals_previous"
    const val NEXT = "goals_next"
    const val SELECTED = "goals_selected"
    fun goal(metric: GoalMetric, period: GoalPeriod) = "goal_${period.name}_${metric.name}".lowercase()
    fun day(day: LocalDate) = "goals_day_$day"
}

data class GoalSetting(val metric: GoalMetric, val period: GoalPeriod, val target: Int)

data class GoalsUiState(
    val today: LocalDate,
    val calendar: ReportCalendar,
    val month: LocalDate,
    val loading: Boolean = true,
    val settings: List<GoalSetting> = emptyList(),
    val progress: List<GoalProgress> = emptyList(),
    val days: Map<LocalDate, GoalDay> = emptyMap(),
    val metDays: Int = 0,
    val streak: Int = 0,
)

/** The goals the screen offers. */
private val OFFERED = listOf(
    GoalMetric.FOCUS_MINUTES to GoalPeriod.DAY,
    GoalMetric.POMODOROS to GoalPeriod.DAY,
    GoalMetric.TASKS to GoalPeriod.DAY,
    GoalMetric.FOCUS_MINUTES to GoalPeriod.WEEK,
    GoalMetric.FOCUS_MINUTES to GoalPeriod.MONTH,
)

class GoalsViewModel(private val container: AppContainer) : ViewModel() {
    private val month = MutableStateFlow(container.time.today().withDayOfMonth(1))

    val state: StateFlow<GoalsUiState> = combine(
        container.observeReportData(),
        container.goals.observeGoals(),
        month,
        container.todayFlow(),
    ) { data, goals, shown, today ->
        val calendar = container.reportCalendar()
        val daily = dailyTotals(data, calendar)
        val days = (1..shown.lengthOfMonth()).map { shown.withDayOfMonth(it) }.associateWith { goalDay(goals, daily, it) }
        GoalsUiState(
            today = today,
            calendar = calendar,
            month = shown,
            loading = false,
            settings = OFFERED.map { (metric, period) -> GoalSetting(metric, period, goals.target(today, metric, period)) },
            progress = goalProgress(goals, daily, calendar, today),
            days = days,
            metDays = days.values.count { it.met },
            streak = goalStreak(goals, daily, today),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        GoalsUiState(container.time.today(), container.reportCalendar(), month.value),
    )

    private fun List<GoalEntity>.target(day: LocalDate, metric: GoalMetric, period: GoalPeriod) = goalOn(day, metric, period) ?: 0

    fun setGoal(metric: GoalMetric, period: GoalPeriod, target: Int) {
        viewModelScope.launch { container.goals.setGoal(metric, period, target) }
    }

    fun move(months: Int) = month.update { shown ->
        minOf(shown.plusMonths(months.toLong()), container.time.today().withDayOfMonth(1))
    }
}

/** Goals and the calendar of met days. */
@Composable
fun GoalsRoute(navigator: Navigator) {
    val viewModel = appViewModel { GoalsViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    GoalsScreen(state, navigator::back, viewModel::setGoal, viewModel::move)
}

@Composable
fun GoalsScreen(
    state: GoalsUiState,
    onBack: () -> Unit = {},
    onSetGoal: (GoalMetric, GoalPeriod, Int) -> Unit = { _, _, _ -> },
    onMove: (Int) -> Unit = {},
) {
    AppScaffold(title = stringResource(R.string.goals_title), onBack = onBack) { padding ->
        if (state.loading) {
            LoadingState(Modifier.padding(padding))
            return@AppScaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ContentMaxWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.progress.isNotEmpty()) {
                    ReportCard { state.progress.forEach { GoalBar(it) } }
                }
                CalendarCard(state, onMove)
                SectionHeader(stringResource(R.string.goals_set))
                GoalSettings(state, onSetGoal)
            }
        }
    }
}

@Composable
private fun CalendarCard(state: GoalsUiState, onMove: (Int) -> Unit) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    ReportCard(Modifier.testTag(GoalsTags.CALENDAR)) {
        StatRow(
            pluralStringResource(R.plurals.goals_days, state.streak, state.streak) to stringResource(R.string.goals_streak),
            pluralStringResource(R.plurals.goals_days, state.metDays, state.metDays) to stringResource(R.string.goals_met_in_month),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = { onMove(-1) },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.testTag(GoalsTags.PREVIOUS),
            ) { Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.reports_previous)) }
            Text(
                patternText(state.month, "LLLLy"),
                style = MaterialTheme.typography.titleMediumEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(
                onClick = { onMove(1) },
                enabled = state.month.isBefore(state.today.withDayOfMonth(1)),
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.testTag(GoalsTags.NEXT),
            ) { Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.reports_next)) }
        }
        val met = stringResource(R.string.goals_met)
        MonthGrid(
            month = state.month,
            calendar = state.calendar,
            today = state.today,
            tag = GoalsTags::day,
            cell = { day ->
                val goal = state.days[day]
                val time = formatDuration(context, goal?.totals?.focusedMillis ?: 0)
                val reached = goal?.fraction?.let { stringResource(R.string.goals_percent, (it * 100).toInt()) }
                DayCell(
                    description = listOfNotNull(patternText(day, "EEEEdMMMM"), time, if (goal?.met == true) met else reached)
                        .joinToString(", "),
                    strength = goal?.fraction ?: 0f,
                    met = goal?.met == true,
                )
            },
            onDay = { selected = it.toString() },
        )
        val day = selected?.let(LocalDate::parse)?.let { state.days[it] }
        if (day != null) {
            Text(
                "${patternText(day.day, "EEEEdMMMM")}: ${formatDuration(context, day.totals.focusedMillis)} · " +
                    pomodorosAndTasks(day.totals.pomodoros, day.totals.tasks),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(GoalsTags.SELECTED),
            )
        }
    }
}

@Composable
private fun GoalSettings(state: GoalsUiState, onSetGoal: (GoalMetric, GoalPeriod, Int) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val off = stringResource(R.string.goals_off)
    RowGroup(
        state.settings.mapIndexed { index, goal ->
            { position ->
                val name = stringResource(goalNameRes(goal.metric, goal.period))
                val tag = Modifier.testTag(GoalsTags.goal(goal.metric, goal.period))
                if (goal.metric == GoalMetric.FOCUS_MINUTES) {
                    LinkRow(
                        position,
                        name,
                        { editing = index },
                        tag,
                        value = if (goal.target == 0) off else goalAmount(goal.metric, goal.target),
                    )
                } else {
                    BoxRow(position, tag) {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        NumberStepper(
                            value = goal.target,
                            onValueChange = { onSetGoal(goal.metric, goal.period, it) },
                            range = 0..99,
                            label = name,
                            valueText = if (goal.target == 0) off else goal.target.toString(),
                        )
                    }
                }
            }
        },
    )
    val goal = editing?.let { state.settings.getOrNull(it) } ?: return
    val name = stringResource(goalNameRes(goal.metric, goal.period))
    val step = when (goal.period) {
        GoalPeriod.DAY -> Triple(120, 1440, listOf(0, 25, 60, 120, 180, 240, 360))
        GoalPeriod.WEEK -> Triple(600, 7 * 1440, listOf(0, 300, 600, 900, 1200, 2400))
        GoalPeriod.MONTH -> Triple(2400, 31 * 1440, listOf(0, 1200, 2400, 3600, 4800, 9600))
    }
    DurationPickerDialog(
        title = name,
        initialMinutes = if (goal.target == 0) step.first else goal.target,
        onPick = {
            editing = null
            onSetGoal(goal.metric, goal.period, it)
        },
        onDismiss = { editing = null },
        // 0 switches the goal off.
        range = 0..step.second,
        presets = step.third,
    )
}
