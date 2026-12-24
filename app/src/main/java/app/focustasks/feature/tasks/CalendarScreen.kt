package app.focustasks.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.formatDay
import app.focustasks.core.ui.formatTime
import app.focustasks.core.ui.fullDateText
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.core.ui.theme.asContainerColor
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.domain.tasks.CalendarPages
import app.focustasks.domain.tasks.PlacedBlock
import app.focustasks.domain.tasks.dayInMonth
import app.focustasks.domain.tasks.monthGrid
import app.focustasks.domain.tasks.placeBlocks
import app.focustasks.domain.tasks.weekOf
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.coroutines.flow.drop

object CalendarTags {
    const val LIST = "calendar_list"
    const val TODAY = "calendar_today"
    const val PREVIOUS = "calendar_previous"
    const val NEXT = "calendar_next"
    const val TIMELINE = "calendar_timeline"
    fun day(date: LocalDate) = "calendar_day_$date"
    fun block(taskId: Long) = "calendar_block_$taskId"
    fun session(id: Long) = "calendar_session_$id"
}

interface CalendarCallbacks : TaskRowListener {
    fun onSelectDay(day: LocalDate) {}
    fun onMode(mode: CalendarMode) {}
    fun onStep(by: Long) {}
    fun onAdd(day: LocalDate, startMinute: Int? = null) {}
}

@Composable
fun CalendarScreen(state: CalendarState, callbacks: CalendarCallbacks) {
    val locale = LocalConfiguration.current.locales[0]
    AppScaffold(
        title = state.selected.format(DateTimeFormatter.ofPattern(if (state.selected.year == state.today.year) "LLLL" else "LLLL yyyy", locale)),
        actions = {
            if (state.selected != state.today) BarAction(R.drawable.ic_today, R.string.tasks_go_to_today, CalendarTags.TODAY) { callbacks.onSelectDay(state.today) }
            BarAction(R.drawable.ic_chevron_left, R.string.tasks_previous, CalendarTags.PREVIOUS) { callbacks.onStep(-1) }
            BarAction(R.drawable.ic_chevron_right, R.string.tasks_next, CalendarTags.NEXT) { callbacks.onStep(1) }
        },
        floatingActionButton = { AddButton { callbacks.onAdd(state.selected) } },
    ) { padding ->
        if (state.loading) return@AppScaffold LoadingState(Modifier.padding(padding))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Month beside the day when there is more width than height.
            if (maxWidth > 600.dp && maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(padding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f).widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                        CalendarHead(state, callbacks)
                    }
                    DayList(state, callbacks, PaddingValues(bottom = 112.dp), Modifier.weight(1f), head = false)
                }
            } else {
                val direction = LocalLayoutDirection.current
                DayList(
                    state,
                    callbacks,
                    PaddingValues(
                        padding.calculateStartPadding(direction),
                        padding.calculateTopPadding(),
                        padding.calculateEndPadding(direction),
                        padding.calculateBottomPadding() + 112.dp,
                    ),
                    Modifier.fillMaxSize(),
                    head = true,
                )
            }
        }
    }
}

@Composable
private fun DayList(state: CalendarState, callbacks: CalendarCallbacks, padding: PaddingValues, modifier: Modifier, head: Boolean) {
    LazyColumn(
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.testTag(CalendarTags.LIST),
    ) {
        if (head) item(key = "head") { Column(Modifier.widthIn(max = ListMaxWidth)) { CalendarHead(state, callbacks) } }
        item(key = "day") {
            val context = LocalContext.current
            val title = if (state.selected == state.today) formatDay(context, state.selected, state.today) else fullDateText(state.selected)
            SectionHeader(title, Modifier.widthIn(max = ListMaxWidth).padding(top = 8.dp).padding(horizontal = 8.dp)) {
                if (state.focusedMillis > 0) {
                    Fact(R.drawable.ic_timer, stringResource(R.string.tasks_time_focused, durationText(state.focusedMillis)))
                }
            }
        }
        if (state.mode == CalendarMode.DAY) timeline(state, callbacks) else dayTasks(state, callbacks)
    }
}

private fun LazyListScope.dayTasks(state: CalendarState, callbacks: CalendarCallbacks) {
    val model = TaskRowModel(state.today, showDate = false, focusing = state.focusing, expanded = state.expanded)
    if (state.open.isEmpty() && state.completed.isEmpty()) {
        item(key = "empty") {
            Text(
                stringResource(R.string.tasks_calendar_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
            )
        }
    }
    taskItems(state.open, model, callbacks, itemModifier = { Modifier.widthIn(max = ListMaxWidth).animateItem() })
    if (state.completed.isNotEmpty()) {
        item(key = "completed") {
            SectionHeader(
                "${stringResource(R.string.tasks_completed)} · ${state.completed.size}",
                Modifier.widthIn(max = ListMaxWidth).padding(top = 8.dp).padding(horizontal = 8.dp),
            )
        }
        taskItems(state.completed, model, callbacks, itemModifier = { Modifier.widthIn(max = ListMaxWidth).animateItem() })
    }
}

@Composable
private fun CalendarHead(state: CalendarState, callbacks: CalendarCallbacks) {
    ChoiceGroup(CalendarMode.entries, state.mode, callbacks::onMode, Modifier.padding(horizontal = 16.dp)) {
        stringResource(
            when (it) {
                CalendarMode.MONTH -> R.string.tasks_mode_month
                CalendarMode.WEEK -> R.string.tasks_mode_week
                CalendarMode.DAY -> R.string.tasks_mode_day
            },
        )
    }
    CappedText { WeekdayNames(state) }
    if (state.mode == CalendarMode.MONTH) {
        SyncedPager(
            page = CalendarPages.monthPage(state.selected),
            count = CalendarPages.MONTHS,
            onPage = { callbacks.onSelectDay(dayInMonth(CalendarPages.month(it), state.selected, state.today)) },
        ) { page ->
            val month = CalendarPages.month(page)
            Column {
                monthGrid(month, state.weekStart).chunked(7).forEach { week -> WeekRow(week, month, state, callbacks) }
            }
        }
    } else {
        SyncedPager(
            page = CalendarPages.weekPage(state.selected, state.weekStart),
            count = CalendarPages.WEEKS,
            onPage = { page ->
                val week = CalendarPages.week(page, state.weekStart)
                callbacks.onSelectDay(if (state.today in week) state.today else week.first { it.dayOfWeek == state.selected.dayOfWeek })
            },
        ) { page -> WeekRow(CalendarPages.week(page, state.weekStart), null, state, callbacks) }
    }
}

/** A pager that follows [page], and reports pages the user swiped to. */
@Composable
private fun SyncedPager(page: Int, count: Int, onPage: (Int) -> Unit, content: @Composable (Int) -> Unit) {
    val pager = rememberPagerState(page) { count }
    val current by rememberUpdatedState(page)
    val report by rememberUpdatedState(onPage)
    LaunchedEffect(page) {
        if (pager.currentPage != page) {
            // Far jumps would rush through years.
            if (kotlin.math.abs(pager.currentPage - page) > 2) pager.scrollToPage(page) else pager.animateScrollToPage(page)
        }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { if (it != current) report(it) } }
    HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.Top) { content(it) }
}

@Composable
private fun WeekRow(week: List<LocalDate>, month: YearMonth?, state: CalendarState, callbacks: CalendarCallbacks) {
    Row(Modifier.fillMaxWidth()) {
        week.forEach { day ->
            DayCell(
                day = day,
                selected = day == state.selected,
                today = day == state.today,
                dimmed = month != null && YearMonth.from(day) != month,
                marks = state.marks[day],
                modifier = Modifier.weight(1f),
                onClick = { callbacks.onSelectDay(day) },
            )
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, selected: Boolean, today: Boolean, dimmed: Boolean, marks: DayMarks?, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val description = listOfNotNull(
        fullDateText(day),
        marks?.open?.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.tasks_left, it, it) },
        marks?.completed?.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.tasks_done_count, it, it) },
    ).joinToString(", ")
    val shape = if (selected) CircleShape else MaterialTheme.shapes.medium
    Column(
        modifier
            .heightIn(min = 52.dp)
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            // The days around the month have a twin on the next page; only one can be found by tests.
            .then(if (dimmed) Modifier else Modifier.testTag(CalendarTags.day(day)))
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(
            Modifier
                .heightIn(min = 34.dp)
                .widthIn(min = 40.dp)
                .background(if (selected) colors.primary else if (today) colors.primaryContainer else Color.Transparent, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${day.dayOfMonth}",
                style = (if (selected || today) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge).tabularDigits(),
                color = when {
                    selected -> colors.onPrimary
                    today -> colors.onPrimaryContainer
                    dimmed -> colors.onSurfaceVariant.copy(alpha = 0.6f)
                    else -> colors.onSurface
                },
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            marks?.colors?.forEach { Box(Modifier.size(6.dp).background(Color(it), CircleShape)) }
            // An empty ring: everything planned for the day is done.
            if (marks != null && marks.open == 0) Box(Modifier.size(6.dp).border(1.5.dp, colors.primary, CircleShape))
        }
    }
}

/** The grid cannot grow with text without limit; everything on it is also in the task lists. */
@Composable
private fun CappedText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.5f)), content)
}

private val HourHeight: Dp
    @Composable @ReadOnlyComposable
    get() = 72.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
private val GutterWidth: Dp
    @Composable @ReadOnlyComposable
    get() = 60.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
private const val FIRST_HOUR = 6

private fun LazyListScope.timeline(state: CalendarState, callbacks: CalendarCallbacks) {
    val anytime = state.open.filter { it.task.startMinute == null }
    if (anytime.isNotEmpty()) {
        val model = TaskRowModel(state.today, showDate = false, focusing = state.focusing, expanded = state.expanded)
        taskItems(anytime, model, callbacks, itemModifier = { Modifier.widthIn(max = ListMaxWidth).animateItem() })
    }
    item(key = "timeline_head") {
        CappedText { TimelineHead() }
    }
    item(key = "timeline") { CappedText { Timeline(state, callbacks) } }
}

@Composable
private fun TimelineHead() {
    Row(
        Modifier.widthIn(max = ListMaxWidth).fillMaxWidth().padding(top = 16.dp, start = GutterWidth, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(R.string.tasks_planned_column, R.string.tasks_focused_column).forEach {
            Text(stringResource(it), Modifier.weight(1f), style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Planned tasks beside the focus sessions that really happened. */
@Composable
private fun Timeline(state: CalendarState, callbacks: CalendarCallbacks) {
    val context = LocalContext.current
    // The night is left out unless something happened in it.
    val firstHour = (state.scheduled.map { it.start } + state.sessions.map { it.start } + listOfNotNull(state.nowMinute))
        .minOfOrNull { it / 60 }?.coerceAtMost(FIRST_HOUR) ?: FIRST_HOUR
    val offset = firstHour * 60
    val hourHeight = HourHeight
    val gutter = GutterWidth
    fun y(minute: Int): Dp = hourHeight * ((minute - offset) / 60f)
    fun clock(minute: Int) = formatTime(context, (minute + state.dayStartMinutes) % (24 * 60))
    Box(Modifier.widthIn(max = ListMaxWidth).fillMaxWidth().height(hourHeight * (24 - firstHour) + 16.dp).padding(end = 16.dp, top = 8.dp).testTag(CalendarTags.TIMELINE)) {
        (firstHour..23).forEach { hour ->
            Row(Modifier.offset(y = y(hour * 60) - 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    clock(hour * 60),
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(gutter).padding(end = 8.dp),
                )
                HorizontalDivider()
            }
        }
        Row(Modifier.fillMaxSize().padding(start = gutter), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxHeight().pointerInput(state.selected, offset, state.dayStartMinutes) {
                    // For touch only; the add button does the same for everyone else.
                    detectTapGestures { tap ->
                        val minute = offset + (tap.y / hourHeight.toPx() * 60).toInt() / 30 * 30
                        callbacks.onAdd(state.selected, (minute + state.dayStartMinutes) % (24 * 60))
                    }
                },
            ) {
                placeBlocks(state.scheduled.map { it.copy(end = maxOf(it.end, it.start + 25)) }).forEach { placed ->
                    val item = placed.block.item
                    val done = item.task.isCompleted
                    BlockSurface(
                        placed,
                        maxWidth,
                        y(placed.block.start),
                        y(placed.block.end) - y(placed.block.start),
                        item.project.color.asContainerColor(),
                        item.project.color.asContentColor(),
                        Modifier.testTag(CalendarTags.block(item.task.id)).clickable { callbacks.onOpen(item.task.id) },
                    ) {
                        Text(
                            item.task.title,
                            style = MaterialTheme.typography.labelLarge,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                placeBlocks(state.sessions.map { it.copy(end = maxOf(it.end, it.start + 15)) }).forEach { placed ->
                    SessionBlock(placed, maxWidth, y(placed.block.start), y(placed.block.end) - y(placed.block.start), callbacks, ::clock)
                }
            }
        }
        state.nowMinute?.let { now ->
            val label = stringResource(R.string.tasks_now)
            Row(Modifier.offset(y = y(now) - 4.dp).padding(start = gutter - 4.dp).semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SessionBlock(placed: PlacedBlock<FocusSessionEntity>, width: Dp, y: Dp, height: Dp, callbacks: CalendarCallbacks, clock: (Int) -> String) {
    val session = placed.block.item
    val color = session.projectColor ?: ProjectColor.SLATE.argb
    val title = session.subtaskTitle ?: session.taskTitle ?: stringResource(R.string.tasks_focus)
    val description = stringResource(R.string.tasks_session_description, title, clock(placed.block.start), durationText(session.focusedMillis))
    BlockSurface(
        placed,
        width,
        y,
        height,
        color.asContentColor(),
        MaterialTheme.colorScheme.surface,
        Modifier
            .testTag(CalendarTags.session(session.id))
            .then(session.taskId?.let { id -> Modifier.clickable { callbacks.onOpen(id) } } ?: Modifier)
            .semantics { contentDescription = description },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(R.drawable.ic_timer_fill), null, Modifier.size(14.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BlockSurface(
    placed: PlacedBlock<*>,
    width: Dp,
    y: Dp,
    height: Dp,
    color: Color,
    contentColor: Color,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val lane = width / placed.lanes
    Surface(
        color = color,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.offset(x = lane * placed.lane, y = y).width(lane - 2.dp).height(height - 2.dp).clip(MaterialTheme.shapes.small).then(modifier),
    ) { Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { content() } }
}

@Composable
private fun WeekdayNames(state: CalendarState) {
    val locale = LocalConfiguration.current.locales[0]
    Row(Modifier.padding(horizontal = 8.dp).padding(top = 12.dp)) {
        weekOf(state.today, state.weekStart).forEach { day ->
            Text(
                day.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, locale),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                // The cells say the weekday themselves.
                modifier = Modifier.weight(1f).clearAndSetSemantics { },
            )
        }
    }
}
