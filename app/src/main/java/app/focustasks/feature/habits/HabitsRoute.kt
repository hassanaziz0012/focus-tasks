@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.habits

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.HabitDetailDest
import app.focustasks.core.nav.HabitEditorDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.theme.asContainerColor
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.data.db.HabitSchedule

/** Today's habits. */
@Composable
fun HabitsRoute(navigator: Navigator) {
    val viewModel = appViewModel { HabitsViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    HabitsScreen(
        state = state,
        onTap = viewModel::tap,
        onOpen = { navigator.navigate(HabitDetailDest(it)) },
        onAdd = { navigator.navigate(HabitEditorDest()) },
        onMove = viewModel::move,
        onRestore = viewModel::restore,
        onCompleteTask = viewModel::completeTask,
        onBack = navigator::back,
    )
}

@Composable
fun HabitsScreen(
    state: HabitsUiState,
    onTap: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onMove: (Long, Int) -> Unit,
    onRestore: (Long) -> Unit,
    onCompleteTask: (Long) -> Unit,
    onBack: () -> Unit,
) {
    var reordering by rememberSaveable { mutableStateOf(false) }
    val empty = !state.loading && state.habits.isEmpty() && state.archived.isEmpty() && state.repeating.isEmpty()
    AppScaffold(
        title = stringResource(R.string.habits_title),
        onBack = onBack,
        actions = {
            if (state.habits.size > 1) {
                TextButton(onClick = { reordering = !reordering }, modifier = Modifier.testTag(HabitTags.REORDER)) {
                    Text(stringResource(if (reordering) R.string.action_done else R.string.habit_reorder))
                }
            }
        },
        floatingActionButton = {
            if (!empty) {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.habit_new)) },
                    text = { Text(stringResource(R.string.habit_new)) },
                    modifier = Modifier.testTag(HabitTags.ADD),
                )
            }
        },
    ) { padding ->
        if (empty) {
            EmptyState(
                icon = R.drawable.ic_repeat,
                title = stringResource(R.string.habits_empty_title),
                text = stringResource(R.string.habits_empty_text),
                actionLabel = stringResource(R.string.habit_new),
                onAction = onAdd,
                modifier = Modifier.padding(padding),
            )
            return@AppScaffold
        }
        val today = state.habits.filter { it.scheduledToday }
        val other = state.habits.filterNot { it.scheduledToday }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testTag(HabitTags.LIST),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val width = Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth()
            if (today.isNotEmpty()) item(key = "progress") { TodayProgress(today, width) }
            val card: @Composable (HabitRow) -> Unit = { row ->
                HabitCard(row, reordering, { onTap(row.habit.id) }, { onOpen(row.habit.id) }, { onMove(row.habit.id, it) }, width)
            }
            items(today, key = { it.habit.id }) { card(it) }
            if (other.isNotEmpty()) {
                item(key = "other") { SectionHeader(stringResource(R.string.habits_not_today), width) }
                items(other, key = { it.habit.id }) { card(it) }
            }
            if (state.repeating.isNotEmpty()) {
                item(key = "repeating") { SectionHeader(stringResource(R.string.habits_repeating), width) }
                items(state.repeating, key = { "task-${it.id}" }) { task -> RepeatingRow(task, { onCompleteTask(task.id) }, width) }
            }
            if (state.archived.isNotEmpty()) {
                item(key = "archived") { SectionHeader(stringResource(R.string.habits_archived), width) }
                items(state.archived, key = { "archived-${it.id}" }) { habit ->
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = width) {
                        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                habit.name,
                                Modifier.weight(1f).testTag(HabitTags.card(habit.name)),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { onRestore(habit.id) }, modifier = Modifier.testTag(HabitTags.restore(habit.name))) {
                                Text(stringResource(R.string.habit_restore))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayProgress(today: List<HabitRow>, modifier: Modifier) {
    val done = today.count { it.done }
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.largeIncreased, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (done == today.size) {
                    stringResource(R.string.habits_all_done)
                } else {
                    stringResource(R.string.habits_progress, done, today.size)
                },
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.testTag(HabitTags.PROGRESS),
            )
            LinearWavyProgressIndicator(progress = { done.toFloat() / today.size }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** "3 of 8 glasses", "2 of 3 this week" and the like. */
@Composable
private fun habitSummary(row: HabitRow): String {
    val habit = row.habit
    val parts = mutableListOf<String>()
    if (!habit.isCheck) parts += stringResource(R.string.habit_count_of, row.count, habit.targetCount, habit.unit).trim()
    if (habit.schedule == HabitSchedule.TIMES_PER_WEEK) {
        parts += stringResource(R.string.habit_week_of, row.doneThisWeek, habit.timesPerWeek)
        if (row.stats.currentStreak > 0) parts += stringResource(R.string.habit_streak_weeks, row.stats.currentStreak)
    } else {
        parts += if (row.stats.currentStreak > 0) {
            stringResource(R.string.habit_streak_days, row.stats.currentStreak)
        } else {
            stringResource(R.string.habit_streak_none)
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun HabitCard(
    row: HabitRow,
    reordering: Boolean,
    onTap: () -> Unit,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
    modifier: Modifier,
) {
    val habit = row.habit
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.testTag(HabitTags.card(habit.name)),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            HabitBadge(habit.icon, habit.color)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(habit.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(habitSummary(row), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                WeekDots(row.week, Color(habit.color))
            }
            if (reordering) {
                IconButton(onClick = { onMove(-1) }, modifier = Modifier.testTag(HabitTags.up(habit.name))) {
                    Icon(painterResource(R.drawable.ic_expand_less), stringResource(R.string.habit_move_up, habit.name))
                }
                IconButton(onClick = { onMove(1) }) {
                    Icon(painterResource(R.drawable.ic_expand_more), stringResource(R.string.habit_move_down, habit.name))
                }
            } else {
                CheckButton(row, onTap)
            }
        }
    }
}

/** The habit's icon on a soft shape of its colour. */
@Composable
fun HabitBadge(icon: String, color: Int, modifier: Modifier = Modifier, size: Int = 48, background: Color = color.asContainerColor()) {
    Box(
        modifier.size(size.dp).background(background, MaterialShapes.Cookie6Sided.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(AppIcon.of(icon).drawable),
            contentDescription = null,
            tint = color.asContentColor(),
            modifier = Modifier.size((size / 2).dp),
        )
    }
}

/** A circle while there is something to do, a filled cookie with a check once done. */
@Composable
private fun CheckButton(row: HabitRow, onTap: () -> Unit) {
    val habit = row.habit
    val description = stringResource(if (row.done) R.string.habit_undo_named else R.string.habit_check_named, habit.name)
    val status = stringResource(if (row.done) R.string.habit_done else R.string.habit_not_done)
    val fill by animateColorAsState(
        if (row.done) Color(habit.color) else Color.Transparent,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "check",
    )
    val shape = if (row.done) MaterialShapes.Cookie9Sided.toShape() else CircleShape
    Surface(
        onClick = onTap,
        color = Color.Transparent,
        shape = CircleShape,
        modifier = Modifier.testTag(HabitTags.check(habit.name)).semantics {
            contentDescription = description
            stateDescription = status
        },
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(fill, shape)
                    .then(if (row.done) Modifier else Modifier.border(2.dp, habit.color.asContentColor(), shape)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (row.done || habit.isCheck) R.drawable.ic_check else R.drawable.ic_add),
                    contentDescription = null,
                    tint = if (row.done) Color.White else habit.color.asContentColor(),
                )
            }
        }
    }
}

@Composable
private fun WeekDots(week: List<DayMark>, color: Color) {
    val description = stringResource(R.string.habit_last_week, week.count { it == DayMark.DONE })
    Row(Modifier.semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        week.forEach { mark ->
            val dot = Modifier.size(10.dp)
            when (mark) {
                DayMark.DONE -> Box(dot.background(color, CircleShape))
                DayMark.MISSED -> Box(dot.border(1.5.dp, color.copy(alpha = 0.7f), CircleShape))
                DayMark.FREE -> Box(dot.background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
            }
        }
    }
}

@Composable
private fun RepeatingRow(task: RepeatingTask, onComplete: () -> Unit, modifier: Modifier) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = false, onCheckedChange = { onComplete() }, modifier = Modifier.testTag(HabitTags.task(task.title)))
            Text(task.title, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
            Icon(
                painterResource(R.drawable.ic_event_repeat),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}
