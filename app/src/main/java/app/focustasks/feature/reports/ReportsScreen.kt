@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.charts.BarChart
import app.focustasks.core.ui.charts.ChartPoint
import app.focustasks.core.ui.charts.DonutChart
import app.focustasks.core.ui.charts.DonutSlice
import app.focustasks.core.ui.charts.LineChart
import app.focustasks.core.ui.components.AppDatePickerDialog
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.formatDuration
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.settings.ReportPeriod
import app.focustasks.domain.reports.BucketUnit
import app.focustasks.domain.reports.GoalProgress
import app.focustasks.domain.reports.Report
import app.focustasks.domain.reports.Share
import java.time.LocalDate
import kotlin.math.roundToInt

object ReportsTags {
    const val LIST = "reports_list"
    const val OVERVIEW = "reports_overview"
    const val PREVIOUS = "reports_previous"
    const val NEXT = "reports_next"
    const val RANGE = "reports_range"
    const val SUMMARY = "reports_summary"
    const val TREND = "reports_trend"
    const val PROJECTS = "reports_projects"
    const val TASKS = "reports_tasks"
    const val TIMELINE = "reports_timeline"
    const val CALENDAR = "reports_calendar"
    const val GOALS = "reports_goals"
    const val RECORDS = "reports_records"
    const val SHARE = "reports_share"
    const val FILTER = "reports_filter"
    const val FILTER_CLEAR = "reports_filter_clear"
    const val CUSTOM_FROM = "reports_custom_from"
    const val CUSTOM_TO = "reports_custom_to"
    fun period(period: ReportPeriod) = "reports_period_${period.name.lowercase()}"
    fun day(day: LocalDate) = "reports_day_$day"
    fun filterProject(id: Long) = "reports_filter_project_$id"
    fun filterTag(id: Long) = "reports_filter_tag_$id"
}

data class ReportsActions(
    val period: (ReportPeriod) -> Unit = {},
    val move: (Int) -> Unit = {},
    val customFrom: (LocalDate) -> Unit = {},
    val customTo: (LocalDate) -> Unit = {},
    val openDay: (LocalDate) -> Unit = {},
    val filter: (projectId: Long?, tagId: Long?) -> Unit = { _, _ -> },
    val records: () -> Unit = {},
    val goals: () -> Unit = {},
    val share: () -> Unit = {},
)

@Composable
fun ReportsScreen(state: ReportsUiState, actions: ReportsActions = ReportsActions()) {
    var filtering by rememberSaveable { mutableStateOf(false) }
    AppScaffold(
        title = stringResource(R.string.reports_title),
        actions = {
            TopAction(R.drawable.ic_filter_list, R.string.reports_filter, ReportsTags.FILTER) { filtering = true }
            TopAction(R.drawable.ic_history, R.string.focus_records_title, ReportsTags.RECORDS, actions.records)
            TopAction(R.drawable.ic_target, R.string.goals_title, ReportsTags.GOALS, actions.goals)
            TopAction(R.drawable.ic_share, R.string.reports_share, ReportsTags.SHARE, actions.share)
        },
    ) { padding ->
        val report = state.report
        if (report == null) {
            LoadingState(Modifier.padding(padding))
            return@AppScaffold
        }
        val direction = LocalLayoutDirection.current
        LazyColumn(
            Modifier.fillMaxSize().testTag(ReportsTags.LIST),
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            fun card(key: String, content: @Composable () -> Unit) =
                item(key) { Box(Modifier.widthIn(max = ContentMaxWidth)) { content() } }

            card("overview") { Overview(state) }
            card("period") { PeriodPicker(state, actions) }
            if (state.filtered) card("filter") { ActiveFilter(state) { actions.filter(null, null) } }
            card("summary") { Summary(state, report) }
            if (state.goals.isNotEmpty()) card("goals") { GoalsCard(state.goals, actions.goals) }
            if (report.period == ReportPeriod.MONTH) card("calendar") { CalendarCard(state, report, actions.openDay) }
            card("trend") { TrendCard(state, report) }
            card("projects") { ProjectsCard(report) }
            card("tasks") { TasksCard(report) }
            if (report.timeline.rows.isNotEmpty()) {
                card("timeline") {
                    ReportCard(title = stringResource(R.string.reports_timeline)) { GanttChart(report.timeline, state.calendar) }
                }
            }
        }
    }
    if (filtering) FilterDialog(state, actions.filter) { filtering = false }
}

@Composable
private fun TopAction(icon: Int, label: Int, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(tag)) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

/** Today, big; this week and all time beside it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Overview(state: ReportsUiState) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLargeIncreased,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(ReportsTags.OVERVIEW),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.reports_focused_today), style = MaterialTheme.typography.labelLarge)
                Text(
                    durationText(state.todayTotals.focusedMillis),
                    style = MaterialTheme.typography.displayMediumEmphasized.tabularDigits(),
                )
                Text(
                    pomodorosAndTasks(state.todayTotals.pomodoros, state.todayTotals.tasks),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.reports_this_week to state.weekTotals, R.string.reports_all_time to state.allTotals)
                    .forEach { (label, totals) ->
                        Column(Modifier.semantics(mergeDescendants = true) {}) {
                            Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                            Text(durationText(totals.focusedMillis), style = MaterialTheme.typography.titleLargeEmphasized)
                            Text(
                                pluralStringResource(R.plurals.reports_pomodoros, totals.pomodoros, totals.pomodoros),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
            }
        }
    }
}

@Composable
internal fun pomodorosAndTasks(pomodoros: Int, tasks: Int): String =
    pluralStringResource(R.plurals.reports_pomodoros, pomodoros, pomodoros) + " · " +
        pluralStringResource(R.plurals.reports_tasks_done, tasks, tasks)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodPicker(state: ReportsUiState, actions: ReportsActions) {
    val labels = ReportPeriod.entries.associateWith {
        stringResource(
            when (it) {
                ReportPeriod.DAY -> R.string.reports_day
                ReportPeriod.WEEK -> R.string.reports_week
                ReportPeriod.MONTH -> R.string.reports_month
                ReportPeriod.YEAR -> R.string.reports_year
                ReportPeriod.CUSTOM -> R.string.reports_custom
            },
        )
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Five joined buttons cannot hold large text.
        if (LocalDensity.current.fontScale > 1.2f) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReportPeriod.entries.forEach {
                    FilterChip(
                        selected = it == state.period,
                        onClick = { actions.period(it) },
                        label = { Text(labels.getValue(it)) },
                        modifier = Modifier.testTag(ReportsTags.period(it)),
                    )
                }
            }
        } else {
            ChoiceGroup(ReportPeriod.entries, state.period, actions.period) { labels.getValue(it) }
        }
        Navigation(state, actions)
    }
}

@Composable
private fun Navigation(state: ReportsUiState, actions: ReportsActions) {
    val report = state.report ?: return
    val range = report.range
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = { actions.move(-1) },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.testTag(ReportsTags.PREVIOUS),
        ) { Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.reports_previous)) }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            if (report.period == ReportPeriod.CUSTOM) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(
                        onClick = { picking = "from" },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.testTag(ReportsTags.CUSTOM_FROM),
                    ) { Text(stringResource(R.string.reports_from, patternText(range.from, "dMMMy"))) }
                    TextButton(
                        onClick = { picking = "to" },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.testTag(ReportsTags.CUSTOM_TO),
                    ) { Text(stringResource(R.string.reports_to, patternText(range.to, "dMMMy"))) }
                }
            } else {
                Text(
                    rangeLabel(report, state.today),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(ReportsTags.RANGE).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        FilledTonalIconButton(
            onClick = { actions.move(1) },
            enabled = state.canGoNext,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.testTag(ReportsTags.NEXT),
        ) { Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.reports_next)) }
    }
    picking?.let { which ->
        AppDatePickerDialog(
            initial = if (which == "from") range.from else range.to,
            onPick = {
                picking = null
                if (which == "from") actions.customFrom(it) else actions.customTo(it)
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
internal fun rangeLabel(report: Report, today: LocalDate): String {
    val range = report.range
    return when (report.period) {
        ReportPeriod.DAY -> dayText(range.from, today)
        ReportPeriod.MONTH -> patternText(range.from, "LLLLy")
        ReportPeriod.YEAR -> range.from.year.toString()
        ReportPeriod.WEEK, ReportPeriod.CUSTOM -> {
            val pattern = if (range.from.year == today.year && range.to.year == today.year) "dMMM" else "dMMMy"
            "${patternText(range.from, pattern)} – ${patternText(range.to, pattern)}"
        }
    }
}

@Composable
private fun ActiveFilter(state: ReportsUiState, onClear: () -> Unit) {
    val name = listOfNotNull(
        state.projects.firstOrNull { it.id == state.projectId }?.name,
        state.tags.firstOrNull { it.id == state.tagId }?.name?.let { "#$it" },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.reports_filtered, name), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onClear, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(ReportsTags.FILTER_CLEAR)) {
            Text(stringResource(R.string.action_clear))
        }
    }
}

@Composable
private fun Summary(state: ReportsUiState, report: Report) {
    ReportCard(Modifier.testTag(ReportsTags.SUMMARY)) {
        StatRow(
            durationText(report.totals.focusedMillis) to stringResource(R.string.reports_focus_time),
            report.totals.pomodoros.toString() to stringResource(R.string.reports_pomodoros_label),
            report.totals.tasks.toString() to stringResource(R.string.reports_tasks_label),
            durationText(report.dailyAverageMillis) to stringResource(R.string.reports_daily_average),
        )
        val difference = report.totals.focusedMillis - report.previous.focusedMillis
        if (report.totals.focusedMillis > 0 || report.previous.focusedMillis > 0) {
            val text = when {
                difference / 60_000 > 0 -> stringResource(R.string.reports_more_than_before, durationText(difference))
                difference / 60_000 < 0 -> stringResource(R.string.reports_less_than_before, durationText(-difference))
                else -> stringResource(R.string.reports_same_as_before)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun goalName(goal: GoalProgress): String = stringResource(goalNameRes(goal.metric, goal.period))

internal fun goalNameRes(metric: GoalMetric, period: GoalPeriod): Int = when (period) {
    GoalPeriod.DAY -> when (metric) {
        GoalMetric.FOCUS_MINUTES -> R.string.goals_daily_focus
        GoalMetric.POMODOROS -> R.string.goals_daily_pomodoros
        GoalMetric.TASKS -> R.string.goals_daily_tasks
    }

    GoalPeriod.WEEK -> when (metric) {
        GoalMetric.FOCUS_MINUTES -> R.string.goals_weekly_focus
        GoalMetric.POMODOROS -> R.string.goals_weekly_pomodoros
        GoalMetric.TASKS -> R.string.goals_weekly_tasks
    }

    GoalPeriod.MONTH -> when (metric) {
        GoalMetric.FOCUS_MINUTES -> R.string.goals_monthly_focus
        GoalMetric.POMODOROS -> R.string.goals_monthly_pomodoros
        GoalMetric.TASKS -> R.string.goals_monthly_tasks
    }
}

@Composable
internal fun goalAmount(metric: GoalMetric, value: Int): String =
    if (metric == GoalMetric.FOCUS_MINUTES) durationText(value * 60_000L) else value.toString()

@Composable
internal fun GoalBar(goal: GoalProgress) {
    val text = stringResource(R.string.goals_progress, goalAmount(goal.metric, goal.done), goalAmount(goal.metric, goal.target))
    val met = stringResource(R.string.goals_met)
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(goalName(goal), style = MaterialTheme.typography.labelLarge)
        LinearWavyProgressIndicator(progress = { goal.fraction }, modifier = Modifier.fillMaxWidth().clearAndSetSemantics { })
        Text(if (goal.met) "$text · $met" else text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun GoalsCard(goals: List<GoalProgress>, onOpen: () -> Unit) {
    ReportCard(title = stringResource(R.string.goals_title)) {
        goals.forEach { GoalBar(it) }
        TextButton(onClick = onOpen, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.goals_open)) }
    }
}

/** Time tracked on each day of the month. A day opens its report. */
@Composable
private fun CalendarCard(state: ReportsUiState, report: Report, onDay: (LocalDate) -> Unit) {
    val context = LocalContext.current
    val most = report.daily.values.maxOfOrNull { it.focusedMillis } ?: 0
    ReportCard(Modifier.testTag(ReportsTags.CALENDAR), title = stringResource(R.string.reports_calendar)) {
        MonthGrid(
            month = report.range.from,
            calendar = state.calendar,
            today = state.today,
            tag = ReportsTags::day,
            cell = { day ->
                val millis = report.daily[day]?.focusedMillis ?: 0
                val minutes = millis / 60_000
                DayCell(
                    description = "${patternText(day, "EEEEdMMMM")}, ${formatDuration(context, millis)}",
                    strength = if (most == 0L || millis == 0L) 0f else 0.25f + 0.75f * millis / most,
                    caption = when {
                        minutes == 0L -> ""
                        minutes < 60 -> stringResource(R.string.reports_cell_minutes, minutes.toInt())
                        else -> stringResource(R.string.reports_cell_hours, (minutes / 60.0 * 10).roundToInt() / 10f)
                    },
                )
            },
            onDay = onDay,
        )
    }
}

@Composable
private fun TrendCard(state: ReportsUiState, report: Report) {
    val context = LocalContext.current
    val trend = report.trend
    val dense = trend.buckets.size > 7
    val labels = trend.buckets.map {
        val day = it.days.from
        when (trend.unit) {
            BucketUnit.MONTH -> patternText(day, "LLLLL")
            BucketUnit.WEEK -> patternText(day, "dM")
            BucketUnit.DAY -> if (dense) day.dayOfMonth.toString() else patternText(day, "EEE")
        }
    }
    val names = trend.buckets.map {
        when (trend.unit) {
            BucketUnit.MONTH -> patternText(it.days.from, "LLLLy")
            BucketUnit.WEEK -> "${patternText(it.days.from, "dMMM")} – ${patternText(it.days.to, "dMMM")}"
            BucketUnit.DAY -> patternText(it.days.from, "EEEEdMMM")
        }
    }
    val average = when (trend.unit) {
        BucketUnit.DAY -> R.string.reports_average_day
        BucketUnit.WEEK -> R.string.reports_average_week
        BucketUnit.MONTH -> R.string.reports_average_month
    }
    val title = if (report.period == ReportPeriod.DAY) R.string.reports_trend_two_weeks else R.string.reports_trend
    val dailyGoal = state.goals
        .firstOrNull { it.metric == GoalMetric.FOCUS_MINUTES && it.period == GoalPeriod.DAY }
        ?.takeIf { trend.unit == BucketUnit.DAY }
    ReportCard(Modifier.testTag(ReportsTags.TREND), title = stringResource(title)) {
        Text(stringResource(average, durationText(trend.averageMillis)), style = MaterialTheme.typography.bodyMedium)
        BarChart(
            points = trend.buckets.mapIndexed { i, bucket ->
                val minutes = bucket.totals.focusedMillis / 60_000f
                ChartPoint(labels[i], minutes, "${names[i]}, ${formatDuration(context, bucket.totals.focusedMillis)}")
            },
            goal = dailyGoal?.target?.toFloat(),
            height = 160.dp,
            axisLabel = { formatDuration(context, (it * 60_000).toLong()) },
        )
        if (dailyGoal != null) {
            Text(
                stringResource(R.string.reports_goal_line),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(stringResource(R.string.reports_completed_tasks), style = MaterialTheme.typography.titleSmallEmphasized)
        val taskAverage = stringResource(
            when (trend.unit) {
                BucketUnit.DAY -> R.string.reports_average_tasks_day
                BucketUnit.WEEK -> R.string.reports_average_tasks_week
                BucketUnit.MONTH -> R.string.reports_average_tasks_month
            },
            trend.averageTasks,
        )
        Text(taskAverage, style = MaterialTheme.typography.bodyMedium)
        val summary = trend.buckets.mapIndexed { i, bucket ->
            "${names[i]}: ${pluralStringResource(R.plurals.reports_tasks_done, bucket.totals.tasks, bucket.totals.tasks)}"
        }.joinToString("; ")
        LineChart(
            points = trend.buckets.mapIndexed { i, bucket -> ChartPoint(labels[i], bucket.totals.tasks.toFloat(), names[i]) },
            summary = summary,
            height = 100.dp,
            color = MaterialTheme.colorScheme.tertiary,
            axisLabel = { if (it == it.roundToInt().toFloat()) it.roundToInt().toString() else "" },
        )
    }
}

@Composable
internal fun shareName(share: Share, none: Int): String {
    val name = share.name ?: return stringResource(none)
    return if (share.deleted) stringResource(R.string.reports_deleted, name) else name
}

private const val MAX_SLICES = 8

@Composable
private fun ProjectsCard(report: Report) {
    ReportCard(Modifier.testTag(ReportsTags.PROJECTS), title = stringResource(R.string.reports_by_project)) {
        if (report.byProject.isEmpty()) {
            Text(stringResource(R.string.reports_empty), style = MaterialTheme.typography.bodyMedium)
            return@ReportCard
        }
        val colors = MaterialTheme.colorScheme
        val shown = if (report.byProject.size > MAX_SLICES) report.byProject.take(MAX_SLICES - 1) else report.byProject
        val rest = report.byProject.drop(shown.size)
        val slices = shown.map {
            DonutSlice(
                label = shareName(it, R.string.reports_no_project),
                value = it.millis.toFloat(),
                color = it.color?.let(::Color) ?: colors.outline,
                valueText = stringResource(R.string.reports_share_value, durationText(it.millis), percent(it.fraction)),
            )
        } + if (rest.isEmpty()) emptyList() else {
            val millis = rest.sumOf { it.millis }
            listOf(
                DonutSlice(
                    stringResource(R.string.reports_other),
                    millis.toFloat(),
                    colors.outlineVariant,
                    stringResource(
                        R.string.reports_share_value,
                        durationText(millis),
                        percent(rest.sumOf { it.fraction.toDouble() }.toFloat()),
                    ),
                ),
            )
        }
        DonutChart(slices) {
            Text(durationText(report.totals.focusedMillis), style = MaterialTheme.typography.titleLargeEmphasized)
        }
    }
}

private fun percent(fraction: Float): Int = (fraction * 100).roundToInt()

@Composable
private fun TasksCard(report: Report) {
    var all by rememberSaveable { mutableStateOf(false) }
    ReportCard(Modifier.testTag(ReportsTags.TASKS), title = stringResource(R.string.reports_by_task)) {
        if (report.byTask.isEmpty()) {
            Text(stringResource(R.string.reports_empty), style = MaterialTheme.typography.bodyMedium)
            return@ReportCard
        }
        val top = report.byTask.first().millis.coerceAtLeast(1)
        (if (all) report.byTask else report.byTask.take(5)).forEachIndexed { index, share ->
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${index + 1}", style = MaterialTheme.typography.bodyLargeEmphasized.tabularDigits())
                    Column(Modifier.weight(1f)) {
                        Text(shareName(share, R.string.reports_no_task), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(
                                R.string.reports_task_value,
                                durationText(share.millis),
                                pluralStringResource(R.plurals.reports_pomodoros, share.pomodoros, share.pomodoros),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth(share.millis.toFloat() / top)
                        .background(share.color?.let(::Color) ?: MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraSmall)
                        .padding(vertical = 3.dp),
                )
            }
        }
        if (!all && report.byTask.size > 5) {
            TextButton(onClick = { all = true }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.reports_show_all, report.byTask.size))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterDialog(state: ReportsUiState, onFilter: (Long?, Long?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reports_filter)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reports_filter_project), style = MaterialTheme.typography.titleSmallEmphasized)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.projects.forEach {
                        FilterChip(
                            selected = it.id == state.projectId,
                            onClick = { onFilter(it.id.takeUnless { id -> id == state.projectId }, state.tagId) },
                            label = { Text(it.name) },
                            modifier = Modifier.testTag(ReportsTags.filterProject(it.id)),
                        )
                    }
                }
                if (state.tags.isNotEmpty()) {
                    Text(stringResource(R.string.reports_filter_tag), style = MaterialTheme.typography.titleSmallEmphasized)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.tags.forEach {
                            FilterChip(
                                selected = it.id == state.tagId,
                                onClick = { onFilter(state.projectId, it.id.takeUnless { id -> id == state.tagId }) },
                                label = { Text("#${it.name}") },
                                modifier = Modifier.testTag(ReportsTags.filterTag(it.id)),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(CommonTags.CONFIRM)) {
                Text(stringResource(R.string.action_done))
            }
        },
        dismissButton = {
            FilledTonalButton(onClick = { onFilter(null, null) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.action_clear))
            }
        },
    )
}
