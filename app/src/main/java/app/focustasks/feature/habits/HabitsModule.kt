package app.focustasks.feature.habits

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.SystemEvent
import app.focustasks.core.nav.HabitsDest
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusObserver
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Habits, their reminders, and check-ins from linked focus time. */
class HabitsModule(private val container: AppContainer) : FeatureModule {
    val reminders = HabitReminders(container)
    val service = HabitsService(container, reminders)

    override val focusObservers: List<FocusObserver> = listOf(
        object : FocusObserver {
            override suspend fun onEvent(event: FocusEvent) {
                if (event !is FocusEvent.Completed || !event.state.isFocus) return
                val state = event.state
                service.onFocus(
                    runKey = state.runId.ifEmpty { "at-${event.at}" },
                    startAt = state.startedAtWall ?: (event.at - event.focusedMillis),
                    focusedMillis = event.focusedMillis,
                    link = state.link,
                )
            }
        },
    )

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.habits_title, R.string.habits_summary, R.drawable.ic_repeat, HabitsDest, MoreGroup.EXTRAS, order = 10),
    )

    override suspend fun onAppStart() {
        reminders.sync()
        // Whether a habit is already done "today" depends on when the day starts.
        container.appScope.launch {
            container.settings.settings.map { it.general.dayStartMinutes }.distinctUntilChanged().drop(1).collect { reminders.sync() }
        }
    }

    override suspend fun onSystemEvent(event: SystemEvent) {
        // A backup restore replaces the habits, so old alarms go first.
        if (event == SystemEvent.BEFORE_RESTORE) reminders.cancelAll() else reminders.sync()
    }
}
