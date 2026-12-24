@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.focustasks.feature.reports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppDatePickerDialog
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.AppTimePickerDialog
import app.focustasks.core.ui.components.ConfirmDialog
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.DurationPickerDialog
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.timeText
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.SessionStatus
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object EditorTags {
    const val DATE = "record_date"
    const val START = "record_start"
    const val DURATION = "record_duration"
    const val TASK = "record_task"
    const val PROJECT = "record_project"
    const val POMODORO = "record_pomodoro"
    const val NOTE = "record_note"
    const val SAVE = "record_save"
    const val DELETE = "record_delete"
    const val ERROR = "record_error"
    fun option(id: Long?) = "record_option_${id ?: "none"}"
}

/** A task or project that a record can belong to. */
data class LinkOption(val id: Long, val name: String, val projectId: Long)

enum class RecordError { IN_FUTURE }

data class EditorUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val today: LocalDate,
    val date: LocalDate,
    val startMinute: Int = 0,
    val durationMinutes: Int = 25,
    val taskId: Long? = null,
    val taskName: String? = null,
    val projectId: Long? = null,
    val projectName: String? = null,
    val pomodoro: Boolean = true,
    val note: String = "",
    val tasks: List<LinkOption> = emptyList(),
    val projects: List<LinkOption> = emptyList(),
    val error: RecordError? = null,
    val done: Boolean = false,
)

/** Adds a record (on the ISO date) when [sessionId] is null. */
class RecordEditorViewModel(
    private val container: AppContainer,
    private val sessionId: Long?,
    date: String?,
) : ViewModel() {
    private val mutableState = MutableStateFlow(EditorUiState(today = container.time.today(), date = container.time.today()))
    val state: StateFlow<EditorUiState> = mutableState.asStateFlow()

    private var original: FocusSessionEntity? = null

    /** What the form showed when it was opened, to tell what the user changed. */
    private var loaded: EditorUiState? = null

    init {
        viewModelScope.launch {
            val tasks = combine(
                container.tasks.observe(TaskScope.Smart(SmartList.ALL)),
                container.tasks.observe(TaskScope.Smart(SmartList.COMPLETED)),
            ) { open, completed -> (open + completed).map { LinkOption(it.task.id, it.task.title, it.task.projectId) } }.first()
            val projects = container.projects.observeAllProjects().first().map { LinkOption(it.id, it.name, it.id) }
            val session = sessionId?.let { container.sessions.get(it) }
            original = session
            val form = if (session == null) newForm(date) else formOf(session, tasks, projects)
            mutableState.value = form.copy(loading = false, tasks = tasks, projects = projects)
            loaded = mutableState.value
        }
    }

    private fun newForm(date: String?): EditorUiState {
        val today = container.time.today()
        val length = container.settings.settings.value.timer.pomodoroMinutes
        val day = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
        // Today's record most likely just ended; for another day, start in the morning.
        val start = if (day == today) container.time.now().minusMinutes(length.toLong()) else day.atTime(9, 0)
        return mutableState.value.copy(
            isNew = true,
            date = start.toLocalDate(),
            startMinute = start.hour * 60 + start.minute,
            durationMinutes = length,
        )
    }

    private fun formOf(session: FocusSessionEntity, tasks: List<LinkOption>, projects: List<LinkOption>): EditorUiState {
        val start = container.reportCalendar().localTime(session.startAt)
        return mutableState.value.copy(
            isNew = false,
            date = start.toLocalDate(),
            startMinute = start.hour * 60 + start.minute,
            durationMinutes = (session.focusedMillis / 60_000).toInt().coerceAtLeast(1),
            taskId = session.taskId,
            taskName = tasks.firstOrNull { it.id == session.taskId }?.name ?: session.taskTitle,
            projectId = session.projectId,
            projectName = projects.firstOrNull { it.id == session.projectId }?.name ?: session.projectName,
            pomodoro = session.status == SessionStatus.COMPLETED && session.mode == TimerMode.POMODORO,
            note = session.note,
        )
    }

    fun setDate(date: LocalDate) = edit { it.copy(date = date) }
    fun setStart(minute: Int) = edit { it.copy(startMinute = minute) }
    fun setDuration(minutes: Int) = edit { it.copy(durationMinutes = minutes) }
    fun setPomodoro(value: Boolean) = edit { it.copy(pomodoro = value) }
    fun setNote(value: String) = edit { it.copy(note = value.take(2000)) }

    fun setTask(option: LinkOption?) = edit { state ->
        val project = option?.let { task -> state.projects.firstOrNull { it.id == task.projectId } }
        state.copy(taskId = option?.id, taskName = option?.name, projectId = project?.id, projectName = project?.name)
    }

    fun setProject(option: LinkOption?) = edit { it.copy(taskId = null, taskName = null, projectId = option?.id, projectName = option?.name) }

    private fun edit(change: (EditorUiState) -> EditorUiState) = mutableState.update { change(it).copy(error = null) }

    fun save() {
        val form = state.value
        val before = loaded ?: return
        if (form.loading || form.done) return
        val old = original
        val sameTime = old != null && form.date == before.date && form.startMinute == before.startMinute &&
            form.durationMinutes == before.durationMinutes
        val start: Long
        val end: Long
        val focused: Long
        if (old != null && sameTime) {
            // Keeps seconds and pauses of a timed record.
            start = old.startAt
            end = old.endAt
            focused = old.focusedMillis
        } else {
            start = LocalDateTime.of(form.date, LocalTime.of(form.startMinute / 60, form.startMinute % 60))
                .atZone(container.time.zone()).toInstant().toEpochMilli()
            focused = form.durationMinutes * 60_000L
            end = start + focused
        }
        if (end > container.time.nowMillis() + 60_000) {
            mutableState.update { it.copy(error = RecordError.IN_FUTURE) }
            return
        }
        mutableState.update { it.copy(done = true) }
        val status = when {
            old != null && form.pomodoro == before.pomodoro -> old.status
            form.pomodoro -> SessionStatus.COMPLETED
            else -> SessionStatus.PARTIAL
        }
        val mode = if (old != null && form.pomodoro == before.pomodoro) old.mode else TimerMode.POMODORO
        val link = FocusLink(taskId = form.taskId, projectId = form.projectId)
        container.appScope.launch {
            val session = (old ?: FocusSessionEntity(startAt = start, endAt = end, focusedMillis = focused, manual = true, createdAt = container.time.nowMillis()))
                .copy(startAt = start, endAt = end, focusedMillis = focused, status = status, mode = mode, note = form.note.trim())
            val sameLink = old != null && form.taskId == before.taskId && form.projectId == before.projectId &&
                form.taskName == before.taskName && form.projectName == before.projectName
            when {
                old == null -> container.sessions.record(session.copy(plannedMillis = focused), link)
                sameLink -> container.sessions.updateKeepingLink(session)
                else -> container.sessions.update(session, link)
            }
        }
    }

    fun delete() {
        val id = original?.id ?: return
        mutableState.update { it.copy(done = true) }
        container.appScope.launch { container.sessions.delete(id) }
    }
}

@Composable
fun RecordEditorRoute(sessionId: Long?, date: String?, navigator: Navigator) {
    val viewModel = appViewModel { RecordEditorViewModel(it, sessionId, date) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) navigator.back() }
    RecordEditorScreen(
        state,
        EditorActions(
            back = navigator::back,
            date = viewModel::setDate,
            start = viewModel::setStart,
            duration = viewModel::setDuration,
            task = viewModel::setTask,
            project = viewModel::setProject,
            pomodoro = viewModel::setPomodoro,
            note = viewModel::setNote,
            save = viewModel::save,
            delete = viewModel::delete,
        ),
    )
}

data class EditorActions(
    val back: () -> Unit = {},
    val date: (LocalDate) -> Unit = {},
    val start: (Int) -> Unit = {},
    val duration: (Int) -> Unit = {},
    val task: (LinkOption?) -> Unit = {},
    val project: (LinkOption?) -> Unit = {},
    val pomodoro: (Boolean) -> Unit = {},
    val note: (String) -> Unit = {},
    val save: () -> Unit = {},
    val delete: () -> Unit = {},
)

private enum class EditorDialog { DATE, START, DURATION, TASK, PROJECT, DELETE }

@Composable
fun RecordEditorScreen(state: EditorUiState, actions: EditorActions = EditorActions()) {
    var dialog by rememberSaveable { mutableStateOf<EditorDialog?>(null) }
    AppScaffold(
        title = stringResource(if (state.isNew) R.string.records_add else R.string.record_editor_title),
        onBack = actions.back,
        actions = {
            if (!state.isNew) {
                IconButton(
                    onClick = { dialog = EditorDialog.DELETE },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.testTag(EditorTags.DELETE),
                ) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.action_delete)) }
            }
        },
    ) { padding ->
        if (state.loading) {
            LoadingState(Modifier.padding(padding))
            return@AppScaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ContentMaxWidth), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RowGroup(
                    listOf(
                        { position ->
                            LinkRow(position, stringResource(R.string.records_date), { dialog = EditorDialog.DATE }, Modifier.testTag(EditorTags.DATE), value = dayText(state.date, state.today), icon = R.drawable.ic_event)
                        },
                        { position ->
                            LinkRow(position, stringResource(R.string.records_start), { dialog = EditorDialog.START }, Modifier.testTag(EditorTags.START), value = timeText(state.startMinute), icon = R.drawable.ic_schedule)
                        },
                        { position ->
                            LinkRow(position, stringResource(R.string.records_duration), { dialog = EditorDialog.DURATION }, Modifier.testTag(EditorTags.DURATION), value = durationText(state.durationMinutes * 60_000L), icon = R.drawable.ic_timer)
                        },
                    ),
                )
                RowGroup(
                    listOf(
                        { position ->
                            LinkRow(position, stringResource(R.string.records_task), { dialog = EditorDialog.TASK }, Modifier.testTag(EditorTags.TASK), summary = state.taskName ?: stringResource(R.string.reports_no_task), icon = R.drawable.ic_task_alt)
                        },
                        { position ->
                            // A task brings its project with it.
                            LinkRow(position, stringResource(R.string.records_project), { dialog = EditorDialog.PROJECT }, Modifier.testTag(EditorTags.PROJECT), summary = state.projectName ?: stringResource(R.string.reports_no_project), icon = R.drawable.ic_folder, enabled = state.taskId == null)
                        },
                        { position ->
                            SwitchRow(position, stringResource(R.string.records_pomodoro), state.pomodoro, actions.pomodoro, Modifier.testTag(EditorTags.POMODORO), summary = stringResource(R.string.records_pomodoro_summary))
                        },
                    ),
                )
                OutlinedTextField(
                    value = state.note,
                    onValueChange = actions.note,
                    label = { Text(stringResource(R.string.records_note)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(EditorTags.NOTE),
                )
                if (state.error == RecordError.IN_FUTURE) {
                    Text(
                        stringResource(R.string.records_error_future),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp).testTag(EditorTags.ERROR)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Button(
                    onClick = actions.save,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.MediumContentPadding,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = ButtonDefaults.MediumContainerHeight)
                        .testTag(EditorTags.SAVE),
                ) { Text(stringResource(R.string.action_save), style = MaterialTheme.typography.titleMediumEmphasized) }
            }
        }
    }
    val close = { dialog = null }
    when (dialog) {
        EditorDialog.DATE -> AppDatePickerDialog(state.date, { close(); actions.date(it) }, close)
        EditorDialog.START -> AppTimePickerDialog(stringResource(R.string.records_start), state.startMinute, { close(); actions.start(it) }, close)
        EditorDialog.DURATION -> DurationPickerDialog(stringResource(R.string.records_duration), state.durationMinutes, { close(); actions.duration(it) }, close, range = 1..720)
        EditorDialog.TASK -> OptionDialog(stringResource(R.string.records_task), stringResource(R.string.reports_no_task), state.tasks, true, { close(); actions.task(it) }, close)
        EditorDialog.PROJECT -> OptionDialog(stringResource(R.string.records_project), stringResource(R.string.reports_no_project), state.projects, false, { close(); actions.project(it) }, close)
        EditorDialog.DELETE -> ConfirmDialog(
            title = stringResource(R.string.records_delete_title),
            text = stringResource(R.string.records_delete_text),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { close(); actions.delete() },
            onDismiss = close,
            destructive = true,
        )

        null -> Unit
    }
}

@Composable
private fun OptionDialog(
    title: String,
    none: String,
    options: List<LinkOption>,
    searchable: Boolean,
    onPick: (LinkOption?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val shown = options.filter { it.name.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.semantics { heading() })
            if (searchable) {
                OutlinedTextField(
                    query,
                    { query = it },
                    label = { Text(stringResource(R.string.records_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                item("none") { Option(none, EditorTags.option(null)) { onPick(null) } }
                items(shown, key = { it.id }) { Option(it.name, EditorTags.option(it.id)) { onPick(it) } }
            }
        }
    }
}

@Composable
private fun Option(name: String, tag: String, onClick: () -> Unit) {
    Text(
        name,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().testTag(tag).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
    )
}
