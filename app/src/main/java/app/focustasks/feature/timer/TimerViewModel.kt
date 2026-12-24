package app.focustasks.feature.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.AppContainer
import app.focustasks.data.db.FocusTotals
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.NewTask
import app.focustasks.data.settings.TimerSettings
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

data class TimerUiState(
    val timer: TimerState = TimerState(),
    val settings: TimerSettings = TimerSettings(),
    /** Length of the phase, also before it runs. */
    val upcomingMillis: Long = 0,
    val task: LinkedTask? = null,
    val todayMillis: Long = 0,
    val todayPomodoros: Int = 0,
    val strictEnabled: Boolean = false,
)

/** What the user was already asked, so that we do not nag. */
@Serializable
data class TimerPrompts(val notificationsAsked: Boolean = false)

/** Shared by the timer tab and the full-screen clock. Actions outlive the screen. */
class TimerViewModel(private val container: AppContainer) : ViewModel() {
    private val controller = container.focusController
    private val module = container.timerModule

    val state: StateFlow<TimerUiState> = combine(
        combine(controller.state, module.upcomingMillis, module.linkedTask, ::Triple),
        container.settings.settings,
        controller.state.map { container.time.today() }.distinctUntilChanged().flatMapLatest { container.sessions.observeTotals(it, it) },
    ) { (timer, upcoming, task), settings, today: FocusTotals ->
        TimerUiState(timer, settings.timer, upcoming, task, today.focusedMillis, today.pomodoros, settings.strict.enabled)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TimerUiState(controller.state.value, container.settings.settings.value.timer, initialLength(), module.linkedTask.value),
    )

    /** Open tasks, the most urgent first. */
    val tasks: Flow<List<TaskWithDetails>> = container.tasks.observe(TaskScope.Smart(SmartList.ALL)).map { tasks ->
        tasks.sortedWith(
            compareBy<TaskWithDetails> { it.task.dueDate ?: LocalDate.MAX }.thenByDescending { it.task.priority }.thenBy { it.task.title.lowercase() },
        )
    }

    fun start(phase: TimerPhase) = act { controller.start(phase) }
    fun pause() = act { controller.pause() }
    fun resume() = act { controller.resume() }
    fun skip() = act { controller.skip() }
    fun stop(keepTime: Boolean) = act { controller.stop(keepTime) }
    fun extend() = act { controller.extend(module.minutes(state.value.settings.extendMinutes)) }
    fun setMode(mode: TimerMode) = act { controller.setMode(mode) }
    fun link(link: FocusLink) = act { controller.linkTask(link) }

    fun createAndLink(title: String) = act { controller.linkTask(FocusLink(taskId = container.tasks.create(NewTask(title)))) }

    /** Also completes the subtask instead, when one is linked. */
    fun setTaskCompleted(completed: Boolean) = act {
        val link = controller.state.value.link
        val subtask = link.subtaskId
        val task = link.taskId
        if (subtask != null) {
            container.tasks.setSubtaskCompleted(subtask, completed)
        } else if (task != null) {
            container.tasks.setCompleted(setOf(task), completed)
        }
    }

    /** The length of [phase], from the clock itself. */
    fun setMinutes(phase: TimerPhase, minutes: Int) = act {
        container.settings.update { it.copy(timer = it.timer.withMinutes(phase, minutes)) }
    }

    private fun initialLength(): Long {
        val timer = controller.state.value
        return when {
            timer.isActive -> timer.targetMillis
            timer.isFocus && timer.mode == TimerMode.COUNT_UP -> 0
            else -> module.minutes(container.settings.settings.value.timer.minutesOf(timer.phase))
        }
    }

    private fun act(block: suspend () -> Unit) {
        container.appScope.launch { block() }
    }
}
