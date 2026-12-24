package app.focustasks.feature.timer

import android.util.Log
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.JsonStore
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.SystemEvent
import app.focustasks.core.nav.TimerSettingsDest
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.repo.TaskObserver
import app.focustasks.domain.timer.FocusController
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.SessionDraft
import app.focustasks.domain.timer.TimerConfig
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.feature.timer.engine.FocusEngine
import app.focustasks.feature.timer.engine.TimerAction
import app.focustasks.feature.timer.engine.TimerAlarms
import app.focustasks.feature.timer.engine.TimerEffects
import app.focustasks.feature.timer.engine.TimerNotifications
import app.focustasks.feature.timer.engine.TimerService
import app.focustasks.feature.timer.engine.TimerSnapshot
import app.focustasks.feature.timer.floating.FloatingTimer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The task (or project) that focus time goes to, for display. */
data class LinkedTask(
    val taskId: Long,
    val title: String,
    val subtaskTitle: String? = null,
    val projectName: String,
    val projectColor: Int,
    val completed: Boolean = false,
    val completedPomodoros: Int = 0,
    val estimatedPomodoros: Int = 0,
    /** The task's own pomodoro length, if it has one. */
    val pomodoroMinutes: Int? = null,
) {
    val displayTitle: String get() = subtaskTitle ?: title
}

/** Owns the one [FocusController]. */
class TimerModule(private val container: AppContainer) : FeatureModule {
    private val context get() = container.context
    private val scope get() = container.appScope
    private val settings get() = container.settings.settings.value.timer
    private val alarms by lazy { TimerAlarms(context) }

    /** Null when a test brought its own controller. */
    private val engine: FocusEngine? by lazy {
        if (container.overrides.focusController != null) return@lazy null
        FocusEngine(
            store = container.stores.create("timer", TimerSnapshot.serializer(), TimerSnapshot()),
            time = container.time,
            effects = Effects(),
            observers = { container.focusObservers },
            dispatcher = container.dispatchers.default,
            scope = scope,
        )
    }
    val controller: FocusController by lazy { container.overrides.focusController ?: engine!! }

    /** The linked task as it is now; null without a link or when the task is gone. */
    val linkedTask: StateFlow<LinkedTask?> by lazy {
        controller.state.map { it.link }.distinctUntilChanged().flatMapLatest(::observeLinked)
            .stateIn(scope, SharingStarted.Eagerly, null)
    }

    /**
     * Length of the phase in [TimerState], also while it is not running yet. 0 when counting up. For screens and widgets
     * that show the timer at rest.
     */
    val upcomingMillis: Flow<Long> by lazy {
        combine(controller.state, linkedTask, container.settings.settings) { state, task, settings ->
            when {
                state.isActive -> state.targetMillis
                state.isFocus && state.mode == TimerMode.COUNT_UP -> 0
                state.isFocus -> minutes(task?.pomodoroMinutes ?: settings.timer.pomodoroMinutes)
                else -> minutes(settings.timer.minutesOf(state.phase))
            }
        }.distinctUntilChanged()
    }

    val notifications: TimerNotifications by lazy {
        TimerNotifications(
            context = context,
            time = container.time,
            state = { controller.state.value },
            taskTitle = { linkedTask.value?.displayTitle },
            extendMinutes = { settings.extendMinutes },
        )
    }

    /**
     * After the last phase the foreground service stays while this is true, for ten seconds at most, so that the alarm
     * sound is not cut off.
     */
    val keepAliveWhile: StateFlow<Boolean> get() = container.soundModule.player.alarmSounding

    val prompts: JsonStore<TimerPrompts> by lazy { container.stores.create("timer_prompts", TimerPrompts.serializer(), TimerPrompts()) }

    private var endJob: Job? = null
    private var warningJob: Job? = null

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.timer_settings_title, R.string.timer_settings_summary, R.drawable.ic_timer, TimerSettingsDest, MoreGroup.PREFERENCES, order = 10),
    )

    override val taskObservers: List<TaskObserver> = listOf(
        object : TaskObserver {
            /** A finished or deleted task does not stay linked, unless it is being worked on right now. */
            override suspend fun onTasksChanged(taskIds: Set<Long>) {
                val state = controller.state.value
                val taskId = state.link.taskId ?: return
                if (!state.isActive && (taskIds.isEmpty() || taskId in taskIds) && !isOpen(state.link)) controller.linkTask(FocusLink.None)
            }
        },
    )

    override suspend fun onAppStart() {
        val engine = engine ?: return
        engine.restore()
        scope.launch {
            combine(controller.state, linkedTask) { state, task -> state to task?.displayTitle }.distinctUntilChanged().collect { (state, _) ->
                // The service shows the same notification; this keeps it current and covers for a service that may not run.
                if (state.isActive) notifications.showOngoing() else if (!TimerService.isRunning) notifications.cancelOngoing()
            }
        }
        scope.launch {
            container.settings.settings.map { it.timer.endWarning to it.timer.endWarningMinutes }.distinctUntilChanged().drop(1)
                .collect { engine.catchUp() }
        }
        FloatingTimer(container).follow()
    }

    override suspend fun onSystemEvent(event: SystemEvent) {
        if (event == SystemEvent.BEFORE_RESTORE) {
            // Everything about the old data has to be written before it is replaced. Stopping also cancels the alarms.
            controller.stop()
            controller.linkTask(FocusLink.None)
            awaitDelivered()
            return
        }
        // Alarms are gone after a boot or update, are set to the wall clock, and may have been inexact until now. Boot and
        // update also allow a foreground service that could not start in the background. At any other event it is harmless.
        engine?.catchUp()
        awaitDelivered()
    }

    suspend fun awaitDelivered() {
        engine?.awaitDelivered()
    }

    /** Carries out a button outside the app, or an alarm. Returns when everything it caused is done. */
    suspend fun perform(action: TimerAction) {
        when (action) {
            TimerAction.PAUSE -> controller.pause()
            TimerAction.RESUME -> controller.resume()
            TimerAction.SKIP -> controller.skip()
            // There is no way to ask here, so the time is kept.
            TimerAction.STOP -> controller.stop(keepTime = true)
            TimerAction.EXTEND -> controller.extend(minutes(settings.extendMinutes))
            TimerAction.START_NEXT -> controller.start()
            TimerAction.DISMISS -> if (!controller.state.value.isActive) controller.stop()
            TimerAction.WARNING -> warn()
            TimerAction.PHASE_END -> {
                // Alarms follow the wall clock, the timer the monotonic one: they can be a moment apart.
                val early = controller.state.value.takeIf { it.isRunning && it.targetMillis > 0 }?.remainingMillis(container.time.stamp()) ?: 0
                if (early in 1..MAX_EARLY_MILLIS) delay(early)
                engine?.catchUp()
            }
        }
        awaitDelivered()
    }

    fun minutes(count: Int): Long = count * container.overrides.millisPerMinute

    private fun warn() {
        val state = controller.state.value
        val remaining = state.remainingMillis(container.time.stamp())
        if (settings.endWarning && state.isFocusing && state.targetMillis > 0 && remaining in 1..minutes(settings.endWarningMinutes) + MAX_EARLY_MILLIS) {
            notifications.showWarning(remaining)
        }
    }

    private suspend fun isOpen(link: FocusLink): Boolean {
        val task = link.taskId?.let { container.tasks.getTask(it) ?: return false } ?: return true
        val subtask = link.subtaskId?.let { id -> task.subtasks.firstOrNull { it.id == id } ?: return false }
        return !task.task.isCompleted && task.task.deletedAt == null && subtask?.isCompleted != true
    }

    private fun observeLinked(link: FocusLink): Flow<LinkedTask?> {
        val id = link.taskId ?: return flowOf(null)
        return container.tasks.observeTask(id).map { details ->
            if (details == null || details.task.deletedAt != null) return@map null
            val subtask = details.subtasks.firstOrNull { it.id == link.subtaskId }
            LinkedTask(
                taskId = id,
                title = details.task.title,
                subtaskTitle = subtask?.title,
                projectName = details.project.name,
                projectColor = details.project.color,
                completed = details.task.isCompleted || subtask?.isCompleted == true,
                completedPomodoros = details.completedPomodoros,
                estimatedPomodoros = details.task.estimatedPomodoros,
                pomodoroMinutes = details.task.pomodoroMinutes,
            )
        }
    }

    private inner class Effects : TimerEffects {
        override fun apply(state: TimerState, startedByUser: Boolean) {
            val now = container.time.stamp()
            val remaining = if (state.isRunning && state.targetMillis > 0) state.remainingMillis(now) else null
            // The alarm works in Doze; the coroutine is a second chance for phones that delay alarms anyway.
            endJob?.cancel()
            if (remaining == null) {
                alarms.cancelEnd()
            } else {
                alarms.setEnd(now.wall + remaining)
                endJob = later(remaining, TimerAction.PHASE_END)
            }

            warningJob?.cancel()
            val untilWarning = remaining?.takeIf { state.isFocus && settings.endWarning }?.minus(minutes(settings.endWarningMinutes))
            if (untilWarning == null || untilWarning <= 0) {
                alarms.cancelWarning()
            } else {
                alarms.setWarning(now.wall + untilWarning)
                warningJob = later(untilWarning, TimerAction.WARNING)
            }

            if (startedByUser) notifications.cancelEnded()
            if (!state.isFocusing || untilWarning != null && untilWarning > 0) notifications.cancelWarning()
            if (state.isActive && !TimerService.isRunning) TimerService.start(context)
        }

        private fun later(millis: Long, action: TimerAction): Job = scope.launch {
            delay(millis)
            // In its own coroutine, because performing the action cancels this one.
            scope.launch {
                try {
                    perform(action)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("FocusTimer", "$action failed", e)
                }
            }
        }

        override suspend fun configFor(link: FocusLink): TimerConfig {
            val timer = settings
            val task = link.taskId?.let { container.tasks.getTask(it) }
            return TimerConfig(
                focusMillis = minutes(task?.task?.pomodoroMinutes ?: timer.pomodoroMinutes),
                shortBreakMillis = minutes(timer.minutesOf(TimerPhase.SHORT_BREAK)),
                longBreakMillis = minutes(timer.minutesOf(TimerPhase.LONG_BREAK)),
                longBreakEvery = timer.longBreakEvery,
                autoStartBreaks = timer.autoStartBreaks,
                autoStartPomodoros = timer.autoStartPomodoros,
                breaksEnabled = timer.breaksEnabled,
                linkIsOpen = isOpen(link),
            )
        }

        override suspend fun record(session: SessionDraft): Long = container.sessions.record(
            FocusSessionEntity(
                runId = session.runId,
                startAt = session.startAt,
                endAt = session.endAt,
                focusedMillis = session.focusedMillis,
                plannedMillis = session.plannedMillis,
                kind = session.phase,
                mode = session.mode,
                status = session.status,
                stopReason = session.stopReason,
                createdAt = container.time.nowMillis(),
            ),
            session.link,
        )

        override fun phaseEnded(event: FocusEvent.Completed, state: TimerState) {
            // Time the user stopped and kept: they know.
            if (event.state.targetMillis > 0 && event.focusedMillis >= event.state.targetMillis) notifications.showEnded(event, state)
        }
    }

    private companion object {
        const val MAX_EARLY_MILLIS = 1_500L
    }
}
