package app.focustasks.feature.rewards

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.SystemEvent
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.ForestDest
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.repo.TaskObserver
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.domain.timer.TimerState

/** Turns focus events, tasks and streaks into points and plants. */
class RewardsModule(private val container: AppContainer) : FeatureModule {
    val engine = RewardsEngine(container)

    override val focusObservers: List<FocusObserver> = listOf(
        object : FocusObserver {
            override suspend fun onStateChanged(state: TimerState) {
                if (state.isFocusing) engine.onFocusStarted()
            }

            override suspend fun onEvent(event: FocusEvent) {
                if (!event.state.isFocus) return
                when (event) {
                    is FocusEvent.Completed -> {
                        val session = event.sessionId?.let { container.sessions.get(it) }
                        engine.onFocusKept(
                            key = event.state.runId.ifEmpty { "session-${event.sessionId ?: event.at}" },
                            focusedMillis = event.focusedMillis,
                            fullPomodoro = event.fullPomodoro,
                            label = session?.label().orEmpty(),
                            at = event.at,
                            startedAt = session?.startAt ?: event.at,
                        )
                    }

                    is FocusEvent.Abandoned -> engine.onFocusAbandoned(event.state.runId.ifEmpty { "at-${event.at}" }, event.focusedMillis)
                    else -> Unit
                }
            }
        },
    )

    override val taskObservers: List<TaskObserver> = listOf(
        object : TaskObserver {
            override suspend fun onTaskCompleted(task: TaskEntity) = engine.onTaskCompleted(task)
        },
    )

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.forest_title, R.string.forest_summary, R.drawable.ic_forest, ForestDest, MoreGroup.EXTRAS, order = 20),
    )

    override suspend fun onAppStart() = engine.reconcile()

    override suspend fun onSystemEvent(event: SystemEvent) {
        // The withered plant belongs to the data that was replaced.
        if (event == SystemEvent.DATA_RESTORED) engine.forgetWithered()
    }
}
