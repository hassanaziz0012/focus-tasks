package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.focustasks.core.todayFlow
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.BackButton
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

object SearchTags {
    const val FIELD = "search_field"
    const val CLEAR = "search_clear"
}

data class SearchState(
    val text: String = "",
    val today: LocalDate,
    val open: List<TaskWithDetails> = emptyList(),
    val completed: List<TaskWithDetails> = emptyList(),
    val focusing: FocusLink = FocusLink.None,
    val expanded: Set<Long> = emptySet(),
)

class TaskSearchViewModel(private val container: AppContainer) : ViewModel() {
    private val text = MutableStateFlow("")
    private val expanded = MutableStateFlow<Set<Long>>(emptySet())

    /** A running query is cancelled by the next letter, so there is no need to wait for a pause. */
    val state: StateFlow<SearchState> = combine(
        text.flatMapLatest { query -> container.tasks.search(query).map { query to it } },
        container.todayFlow(),
        container.focusController.state.map { if (it.isActive) it.link else FocusLink.None },
        expanded,
    ) { (query, found), today, focusing, unfolded ->
        val (completed, open) = found.partition { it.task.isCompleted }
        SearchState(query, today, open, completed.sortedByDescending { it.task.completedAt }, focusing, unfolded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState(today = container.time.today()))

    fun search(query: String) {
        text.value = query
    }

    fun toggle(id: Long) = expanded.update { if (id in it) it - id else it + id }
}

/** Search in titles, notes, subtasks and tags. */
@Composable
fun TaskSearchRoute(navigator: Navigator) {
    val vm = appViewModel { TaskSearchViewModel(it) }
    val actions = rememberTaskActions()
    val state by vm.state.collectAsStateWithLifecycle()
    val listener = remember(vm, actions, navigator) {
        object : TaskRowListener {
            override fun onOpen(id: Long) = navigator.navigate(TaskDetailDest(id))
            override fun onCheck(id: Long, completed: Boolean) = actions.setCompleted(setOf(id), completed)
            override fun onPlay(id: Long, subtaskId: Long?) {
                actions.startFocus(id, subtaskId)
                navigator.navigate(TimerDest)
            }
            override fun onExpand(id: Long) = vm.toggle(id)
            override fun onCheckSubtask(id: Long, completed: Boolean) = actions.setSubtaskCompleted(id, completed)
        }
    }
    TaskSearchScreen(state, vm::search, listener, navigator::back)
}

@Composable
fun TaskSearchScreen(state: SearchState, onSearch: (String) -> Unit, listener: TaskRowListener, onBack: () -> Unit) {
    // The field owns its text; results follow a moment later.
    var text by rememberSaveable { mutableStateOf(state.text) }
    LaunchedEffect(text) { onSearch(text) }
    val focus = remember { FocusRequester() }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Not again when coming back from a result.
        if (!asked) focus.requestFocus()
        asked = true
    }
    Scaffold(
        topBar = { SearchField(text, { text = it }, Modifier.focusRequester(focus), onBack) },
        modifier = Modifier.imePadding(),
    ) { padding ->
        when {
            text.isBlank() -> EmptyState(R.drawable.ic_search, stringResource(R.string.tasks_search_start_title), stringResource(R.string.tasks_search_start_text), Modifier.padding(padding))
            state.open.isEmpty() && state.completed.isEmpty() -> if (state.text == text) {
                EmptyState(R.drawable.ic_search, stringResource(R.string.tasks_search_nothing_title), stringResource(R.string.tasks_search_nothing_text, text), Modifier.padding(padding))
            }
            else -> {
                val model = TaskRowModel(state.today, focusing = state.focusing, expanded = state.expanded)
                LazyColumn(
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    listOf(R.string.tasks_stat_to_do to state.open, R.string.tasks_completed to state.completed).forEach { (title, tasks) ->
                        if (tasks.isEmpty()) return@forEach
                        item(key = title) {
                            SectionHeader("${stringResource(title)} · ${tasks.size}", Modifier.widthIn(max = ListMaxWidth).padding(horizontal = 8.dp))
                        }
                        taskItems(tasks, model, listener, itemModifier = { Modifier.widthIn(max = ListMaxWidth).animateItem() })
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, modifier: Modifier, onBack: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextField(
            value = text,
            onValueChange = onText,
            placeholder = { Text(stringResource(R.string.tasks_search_hint)) },
            singleLine = true,
            shape = CircleShape,
            leadingIcon = { BackButton(onBack) },
            trailingIcon = {
                if (text.isNotEmpty()) {
                    IconButton({ onText("") }, IconButtonDefaults.shapes(), Modifier.testTag(SearchTags.CLEAR)) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions { keyboard?.hide() },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = modifier.widthIn(max = ListMaxWidth).fillMaxWidth().testTag(SearchTags.FIELD),
        )
    }
}
