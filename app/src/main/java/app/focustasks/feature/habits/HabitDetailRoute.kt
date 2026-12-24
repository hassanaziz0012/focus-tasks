@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.habits

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.HabitEditorDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ConfirmDialog
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.theme.asContainerColor
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitSchedule
import app.focustasks.domain.habits.HabitRules
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.roundToInt

/** Streaks, heatmap and past days. */
@Composable
fun HabitDetailRoute(habitId: Long, navigator: Navigator) {
    val viewModel = appViewModel(key = "habit-$habitId") { HabitDetailViewModel(it, habitId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.deleted) { if (state.deleted) navigator.back() }
    HabitDetailScreen(
        state = state,
        onTap = viewModel::tap,
        onSetCount = viewModel::setCount,
        onMonth = viewModel::showMonth,
        onStartFocus = { viewModel.startFocus { navigator.navigate(TimerDest) } },
        onEdit = { navigator.navigate(HabitEditorDest(habitId)) },
        onArchive = viewModel::archive,
        onDelete = viewModel::delete,
        onBack = navigator::back,
    )
}

@Composable
fun HabitDetailScreen(
    state: HabitDetailUiState,
    onTap: (LocalDate) -> Unit,
    onSetCount: (LocalDate, Int) -> Unit,
    onMonth: (Long) -> Unit,
    onStartFocus: () -> Unit,
    onEdit: () -> Unit,
    onArchive: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val habit = state.habit
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    AppScaffold(
        title = habit?.name ?: stringResource(R.string.habit_detail_title),
        subtitle = habit?.let { scheduleText(it) },
        onBack = onBack,
        actions = {
            IconButton(onClick = onEdit, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(HabitTags.EDIT)) {
                Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.action_edit))
            }
        },
    ) { padding ->
        if (habit == null) return@AppScaffold
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testTag(HabitTags.DETAIL),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val width = Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth()
            item { TodayCard(habit, state, onTap, width) }
            if (habit.focusLink != HabitFocusLink.NONE) {
                item {
                    Button(onClick = onStartFocus, shapes = ButtonDefaults.shapes(), modifier = width.testTag(HabitTags.START_FOCUS)) {
                        Icon(painterResource(R.drawable.ic_play_arrow_fill), contentDescription = null)
                        Text(stringResource(R.string.habit_start_focus), Modifier.padding(start = 8.dp))
                    }
                }
            }
            item { Stats(habit, state, width) }
            item {
                MonthCalendar(habit, state, onMonth, width) { date ->
                    if (habit.isCheck) onTap(date) else editing = date
                }
            }
            item { Heatmap(habit, state, width) }
            item {
                FlowActions(
                    archived = habit.archivedAt != null,
                    onArchive = onArchive,
                    onDelete = { confirmDelete = true },
                    modifier = width,
                )
            }
        }
    }
    val day = editing
    if (day != null && habit != null) {
        CountDialog(habit, state.counts[day] ?: 0, dayText(day, state.today), { onSetCount(day, it); editing = null }) { editing = null }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.habit_delete_title),
            text = stringResource(R.string.habit_delete_text),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
fun scheduleText(habit: HabitEntity): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (habit.schedule) {
        HabitSchedule.DAILY -> stringResource(R.string.habit_every_day)
        HabitSchedule.TIMES_PER_WEEK -> pluralStringResource(R.plurals.habit_times_week, habit.timesPerWeek, habit.timesPerWeek)
        HabitSchedule.WEEKDAYS -> habit.weekdays.days.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
    }
}

@Composable
private fun TodayCard(habit: HabitEntity, state: HabitDetailUiState, onTap: (LocalDate) -> Unit, modifier: Modifier) {
    val count = state.counts[state.today] ?: 0
    val done = count >= habit.targetCount
    Surface(color = habit.color.asContainerColor(), shape = MaterialTheme.shapes.extraLarge, modifier = modifier) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HabitBadge(habit.icon, habit.color, size = 72, background = MaterialTheme.colorScheme.surface)
            if (habit.note.isNotBlank()) Text(habit.note, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            if (habit.isCheck) {
                ToggleButton(
                    checked = done,
                    onCheckedChange = { onTap(state.today) },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        checkedContainerColor = Color(habit.color),
                        checkedContentColor = Color.White,
                    ),
                    modifier = Modifier.heightIn(min = 56.dp).testTag(HabitTags.TOGGLE_TODAY),
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null)
                    Text(
                        stringResource(if (done) R.string.habit_done_today else R.string.habit_mark_done),
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                }
            } else {
                Text(
                    stringResource(R.string.habit_count_of, count, habit.targetCount, habit.unit).trim(),
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(HabitTags.TODAY_COUNT),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    FilledTonalIconButton(
                        onClick = { onTap(state.today) },
                        enabled = done,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(56.dp).testTag(HabitTags.MINUS),
                    ) { Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.habit_take_back)) }
                    FilledTonalIconButton(
                        onClick = { onTap(state.today) },
                        enabled = !done,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(56.dp).testTag(HabitTags.PLUS),
                    ) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.habit_add_one)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stats(habit: HabitEntity, state: HabitDetailUiState, modifier: Modifier) {
    val weekly = habit.schedule == HabitSchedule.TIMES_PER_WEEK
    val unit = if (weekly) R.plurals.habit_weeks else R.plurals.habit_days
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
        val tile = Modifier.weight(1f)
        Stat(stringResource(R.string.habit_current_streak), pluralStringResource(unit, state.stats.currentStreak, state.stats.currentStreak), tile.testTag(HabitTags.STREAK))
        Stat(stringResource(R.string.habit_best_streak), pluralStringResource(unit, state.stats.bestStreak, state.stats.bestStreak), tile.testTag(HabitTags.BEST))
        Stat(stringResource(R.string.habit_completion), stringResource(R.string.habit_percent, (state.stats.completionRate * 100).roundToInt()), tile)
        Stat(stringResource(R.string.habit_total), pluralStringResource(R.plurals.habit_days, state.stats.totalDone, state.stats.totalDone), tile.testTag(HabitTags.TOTAL))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = modifier.semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MonthCalendar(
    habit: HabitEntity,
    state: HabitDetailUiState,
    onMonth: (Long) -> Unit,
    modifier: Modifier,
    onDay: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.largeIncreased, modifier = modifier) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonth(-1) }, modifier = Modifier.testTag(HabitTags.PREVIOUS_MONTH)) {
                    Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.habit_previous_month))
                }
                Text(
                    state.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onMonth(1) }, enabled = state.month.isBefore(java.time.YearMonth.from(state.today))) {
                    Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.habit_next_month))
                }
            }
            Row {
                (0L..6L).forEach {
                    Text(
                        state.weekStart.plus(it).getDisplayName(TextStyle.NARROW, locale),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            val first = state.month.atDay(1)
            val start = HabitRules.weekStartOf(first, state.weekStart)
            val weeks = generateSequence(start) { it.plusWeeks(1) }.takeWhile { !it.isAfter(state.month.atEndOfMonth()) }
            weeks.forEach { week ->
                Row {
                    (0L..6L).forEach { offset ->
                        val date = week.plusDays(offset)
                        Box(Modifier.weight(1f).aspectRatio(1f, matchHeightConstraintsFirst = false), contentAlignment = Alignment.Center) {
                            if (java.time.YearMonth.from(date) == state.month) DayCell(habit, state, date, onDay)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(habit: HabitEntity, state: HabitDetailUiState, date: LocalDate, onDay: (LocalDate) -> Unit) {
    val count = state.counts[date] ?: 0
    val done = count >= habit.targetCount
    val future = date.isAfter(state.today)
    val description = stringResource(R.string.habit_day_description, dayText(date, state.today), count, habit.targetCount)
    val color = Color(habit.color)
    val fill = when {
        done -> color
        count > 0 -> habit.color.asContainerColor()
        else -> Color.Transparent
    }
    Box(
        Modifier
            .padding(2.dp)
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(fill)
            .then(if (date == state.today) Modifier.border(2.dp, habit.color.asContentColor(), CircleShape) else Modifier)
            .toggleable(done, enabled = !future, role = Role.Checkbox) { onDay(date) }
            .testTag(HabitTags.day(date))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val off = !HabitRules.isScheduled(habit, date)
        Text(
            date.dayOfMonth.toString(),
            style = if (done) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = when {
                done -> Color.White
                future || off -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

private const val HEAT_WEEKS = 26

/** The last half year, a column per week. */
@Composable
private fun Heatmap(habit: HabitEntity, state: HabitDetailUiState, modifier: Modifier) {
    val start = HabitRules.weekStartOf(state.today, state.weekStart).minusWeeks(HEAT_WEEKS - 1L)
    val done = state.counts.count { (date, count) -> !date.isBefore(start) && count >= habit.targetCount }
    val description = pluralStringResource(R.plurals.habit_heatmap_description, done, done)
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val color = Color(habit.color)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.largeIncreased, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.habit_half_year), style = MaterialTheme.typography.titleSmallEmphasized)
            Canvas(Modifier.fillMaxWidth().aspectRatio(HEAT_WEEKS / 7f).semantics { contentDescription = description }) {
                val cell = size.width / HEAT_WEEKS
                repeat(HEAT_WEEKS * 7) { index ->
                    val date = start.plusDays(index.toLong())
                    if (date.isAfter(state.today)) return@repeat
                    val share = ((state.counts[date] ?: 0).toFloat() / habit.targetCount.coerceAtLeast(1)).coerceAtMost(1f)
                    val fill = when {
                        share >= 1f -> color
                        share > 0f -> lerp(empty, color, 0.25f + share * 0.4f)
                        else -> empty
                    }
                    drawRoundRect(
                        fill,
                        Offset((index / 7) * cell + cell * 0.08f, (index % 7) * cell + cell * 0.08f),
                        Size(cell * 0.84f, cell * 0.84f),
                        CornerRadius(cell * 0.25f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowActions(archived: Boolean, onArchive: (Boolean) -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        OutlinedButton(onClick = { onArchive(!archived) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(HabitTags.ARCHIVE)) {
            Icon(painterResource(if (archived) R.drawable.ic_unarchive else R.drawable.ic_archive), contentDescription = null)
            Text(stringResource(if (archived) R.string.habit_restore else R.string.habit_archive), Modifier.padding(start = 8.dp))
        }
        TextButton(
            onClick = onDelete,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.testTag(HabitTags.DELETE),
        ) { Text(stringResource(R.string.action_delete)) }
    }
}

/** How much was done on a past day. */
@Composable
private fun CountDialog(habit: HabitEntity, initial: Int, title: String, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var count by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            NumberStepper(
                value = count,
                onValueChange = { count = it },
                range = 0..maxOf(habit.targetCount * 3, initial),
                label = habit.name,
                step = habit.step,
                valueText = stringResource(R.string.habit_count_of, count, habit.targetCount, habit.unit).trim(),
            )
        },
        confirmButton = {
            Button(onClick = { onSave(count) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(app.focustasks.core.ui.components.CommonTags.CONFIRM)) {
                Text(stringResource(R.string.action_done))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
