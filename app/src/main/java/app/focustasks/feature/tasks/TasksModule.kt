package app.focustasks.feature.tasks

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.SystemEvent
import app.focustasks.core.nav.TaskSettingsDest
import app.focustasks.data.repo.TaskObserver
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Lists, editing, calendar, and the reminder notifications (as a `TaskObserver`). */
class TasksModule(private val container: AppContainer) : FeatureModule {
    val reminders: ReminderScheduler by lazy { ReminderScheduler(container) }

    override val taskObservers: List<TaskObserver> get() = listOf(reminders)

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.task_settings_title, R.string.task_settings_summary, R.drawable.ic_checklist, TaskSettingsDest, MoreGroup.PREFERENCES, order = 5),
    )

    override suspend fun onAppStart() {
        reminders.resync()
        container.appScope.launch {
            container.settings.settings.map { it.notifications }.distinctUntilChanged().collect { reminders.armDaily() }
        }
    }

    override suspend fun onSystemEvent(event: SystemEvent) = when (event) {
        // Row ids mean other tasks afterwards.
        SystemEvent.BEFORE_RESTORE -> reminders.clear()
        // Whatever else happened, alarms may be gone or wrong.
        else -> reminders.resync()
    }
}
