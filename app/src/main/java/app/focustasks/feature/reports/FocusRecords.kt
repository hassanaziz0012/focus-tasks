@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.RecordEditorDest
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.timeText
import app.focustasks.core.todayFlow
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.SessionStatus
import app.focustasks.domain.reports.counts
import app.focustasks.domain.timer.TimerPhase
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

object RecordsTags {
    const val LIST = "records_list"
    const val ADD = "records_add"
    const val SHOW_ABANDONED = "records_show_abandoned"
    fun row(id: Long) = "record_$id"
}

data class RecordRow(
    val id: Long,
    val startMinute: Int,
    val endMinute: Int,
    val task: String?,
    val project: String?,
    val color: Int?,
    val millis: Long,
    val status: SessionStatus,
    val manual: Boolean,
)

data class RecordDay(val day: LocalDate, val totalMillis: Long, val records: List<RecordRow>)

data class RecordsUiState(
    val today: LocalDate,
    val days: List<RecordDay>? = null,
    val showAbandoned: Boolean = false,
)

class FocusRecordsViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<RecordsUiState> = combine(
        container.observeReportData(),
        container.settings.settings,
        container.todayFlow(),
    ) { data, settings, today ->
        val calendar = container.reportCalendar()
        val showAbandoned = settings.reports.showAbandoned
        fun minute(millis: Long) = calendar.localTime(millis).let { it.hour * 60 + it.minute }
        fun row(s: FocusSessionEntity) = RecordRow(
            id = s.id,
            startMinute = minute(s.startAt),
            endMinute = minute(s.endAt),
            task = listOfNotNull(s.taskId?.let { data.taskTitles[it] } ?: s.taskTitle, s.subtaskTitle)
                .joinToString(" · ").ifEmpty { null },
            project = s.projectId?.let { data.projects[it]?.name } ?: s.projectName,
            color = s.projectId?.let { data.projects[it]?.color } ?: s.projectColor,
            millis = s.focusedMillis,
            status = s.status,
            manual = s.manual,
        )
        val days = data.sessions
            .filter { it.kind == TimerPhase.FOCUS && (showAbandoned || it.status != SessionStatus.ABANDONED) }
            .sortedWith(compareByDescending<FocusSessionEntity> { it.startAt }.thenByDescending { it.id })
            .groupBy { calendar.dayOf(it.startAt) }
            .map { (day, sessions) -> RecordDay(day, sessions.filter { it.counts }.sumOf { it.focusedMillis }, sessions.map(::row)) }
        RecordsUiState(today, days, showAbandoned)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordsUiState(container.time.today()))

    fun setShowAbandoned(show: Boolean) {
        viewModelScope.launch { container.settings.update { it.copy(reports = it.reports.copy(showAbandoned = show)) } }
    }
}

/** History of focus sessions. */
@Composable
fun FocusRecordsRoute(navigator: Navigator) {
    val viewModel = appViewModel { FocusRecordsViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    FocusRecordsScreen(
        state = state,
        onBack = navigator::back,
        onOpen = { navigator.navigate(RecordEditorDest(sessionId = it)) },
        onAdd = { navigator.navigate(RecordEditorDest()) },
        onShowAbandoned = viewModel::setShowAbandoned,
    )
}

@Composable
fun FocusRecordsScreen(
    state: RecordsUiState,
    onBack: () -> Unit = {},
    onOpen: (Long) -> Unit = {},
    onAdd: () -> Unit = {},
    onShowAbandoned: (Boolean) -> Unit = {},
) {
    AppScaffold(
        title = stringResource(R.string.focus_records_title),
        onBack = onBack,
        floatingActionButton = {
            MediumFloatingActionButton(onClick = onAdd, modifier = Modifier.testTag(RecordsTags.ADD)) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.records_add), Modifier.size(28.dp))
            }
        },
    ) { padding ->
        val days = state.days
        if (days == null) {
            LoadingState(Modifier.padding(padding))
            return@AppScaffold
        }
        val direction = LocalLayoutDirection.current
        LazyColumn(
            Modifier.fillMaxSize().testTag(RecordsTags.LIST),
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(direction) + 16.dp,
                end = padding.calculateEndPadding(direction) + 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 112.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item("filter") {
                Row(Modifier.fillMaxWidth().widthIn(max = ContentMaxWidth)) {
                    FilterChip(
                        selected = state.showAbandoned,
                        onClick = { onShowAbandoned(!state.showAbandoned) },
                        label = { Text(stringResource(R.string.records_show_abandoned)) },
                        modifier = Modifier.testTag(RecordsTags.SHOW_ABANDONED),
                    )
                }
            }
            if (days.isEmpty()) {
                item("empty") {
                    EmptyState(
                        icon = R.drawable.ic_history,
                        title = stringResource(R.string.records_empty_title),
                        text = stringResource(R.string.records_empty_text),
                        actionLabel = stringResource(R.string.records_add),
                        onAction = onAdd,
                        modifier = Modifier.fillParentMaxHeight(0.8f),
                    )
                }
            }
            days.forEach { group ->
                item("day_${group.day}") {
                    Box(Modifier.widthIn(max = ContentMaxWidth).padding(top = 8.dp)) {
                        SectionHeader(dayText(group.day, state.today)) {
                            Text(durationText(group.totalMillis), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                itemsIndexed(group.records, key = { _, it -> it.id }) { index, record ->
                    Record(record, index, group.records.size) { onOpen(record.id) }
                }
            }
        }
    }
}

@Composable
private fun Record(record: RecordRow, index: Int, count: Int, onClick: () -> Unit) {
    val note = listOfNotNull(
        record.project,
        stringResource(R.string.records_partial).takeIf { record.status == SessionStatus.PARTIAL },
        stringResource(R.string.records_abandoned).takeIf { record.status == SessionStatus.ABANDONED },
        stringResource(R.string.records_manual).takeIf { record.manual },
    ).joinToString(" · ")
    val times = "${timeText(record.startMinute)} – ${timeText(record.endMinute)}"
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.widthIn(max = ContentMaxWidth).testTag(RecordsTags.row(record.id)),
        leadingContent = {
            Box(Modifier.size(12.dp).background(record.color?.let(::Color) ?: MaterialTheme.colorScheme.outline, CircleShape))
        },
        overlineContent = { Text(times) },
        supportingContent = note.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
        trailingContent = { Text(durationText(record.millis), style = MaterialTheme.typography.labelLargeEmphasized) },
    ) { Text(record.task ?: stringResource(R.string.reports_no_task)) }
}
