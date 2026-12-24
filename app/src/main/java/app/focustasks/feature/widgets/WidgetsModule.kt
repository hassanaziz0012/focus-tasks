package app.focustasks.feature.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.getSystemService
import androidx.glance.appwidget.updateAll
import app.focustasks.core.AppContainer
import app.focustasks.core.AppPermission
import app.focustasks.core.FeatureModule
import app.focustasks.core.SystemEvent
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.repo.TaskObserver
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.domain.timer.TimerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Glance widgets, and refreshing them when tasks, the timer or the day change. */
@OptIn(FlowPreview::class)
class WidgetsModule(private val container: AppContainer) : FeatureModule {
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val mutableRevision = MutableStateFlow(0)

    /** Goes up on every refresh, so that running widget sessions read "today" again. */
    val revision: StateFlow<Int> = mutableRevision.asStateFlow()

    /** Redraws the installed widgets. Tests replace it to count. */
    internal var redraw: suspend () -> Unit = {
        val context = container.context
        TasksWidget().updateAll(context)
        TimerWidget().updateAll(context)
        StatsWidget().updateAll(context)
    }

    init {
        container.appScope.launch {
            requests.receiveAsFlow().debounce(DEBOUNCE_MILLIS).collect { refreshNow() }
        }
    }

    /** Refresh soon; a burst of changes redraws once. */
    fun requestRefresh() {
        requests.trySend(Unit)
    }

    /** Redraws and returns when done. For widget actions and broadcasts, whose process may die right after. */
    suspend fun refreshNow() {
        mutableRevision.update { it + 1 }
        try {
            redraw()
            scheduleDayChange()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("FocusTasks", "Widget refresh failed", e)
        }
    }

    override val taskObservers: List<TaskObserver> = listOf(
        object : TaskObserver {
            override suspend fun onTasksChanged(taskIds: Set<Long>) = requestRefresh()
            override suspend fun onTaskCompleted(task: TaskEntity) = requestRefresh()
        },
    )

    override val focusObservers: List<FocusObserver> = listOf(
        object : FocusObserver {
            override suspend fun onStateChanged(state: TimerState) = requestRefresh()
            override suspend fun onEvent(event: FocusEvent) = requestRefresh()
        },
    )

    override suspend fun onAppStart() {
        // Catches what has no observer: records edited by hand, goals, renamed projects, imports.
        container.appScope.launch {
            container.database.invalidationTracker
                .createFlow("tasks", "subtasks", "projects", "focus_sessions", "goals", emitInitialState = false)
                .collect { requestRefresh() }
        }
        container.appScope.launch {
            container.settings.settings
                .map { listOf(it.appearance, it.general.dayStartMinutes, it.timer) }
                .distinctUntilChanged()
                .drop(1)
                .collect { requestRefresh() }
        }
        refreshNow()
    }

    override suspend fun onSystemEvent(event: SystemEvent) = refreshNow()

    /** An alarm for when the user's next day starts. It does not wake the phone; it fires when it is next awake. */
    fun scheduleDayChange() {
        val context = container.context
        val alarms = context.getSystemService<AlarmManager>() ?: return
        val time = container.time
        val at = time.startOfDay(time.today().plusDays(1)) + 1_000
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetRefreshReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (AppPermission.EXACT_ALARMS.isGranted(context)) {
            alarms.setExact(AlarmManager.RTC, at, pending)
        } else {
            alarms.setWindow(AlarmManager.RTC, at, 10 * 60_000L, pending)
        }
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 300L
    }
}
