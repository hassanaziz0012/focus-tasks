package app.focustasks.core

import android.content.Context
import android.util.Log
import app.focustasks.BuildConfig
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.repo.GoalRepository
import app.focustasks.data.repo.HabitRepository
import app.focustasks.data.repo.ProjectRepository
import app.focustasks.data.repo.RewardRepository
import app.focustasks.data.repo.SessionRepository
import app.focustasks.data.repo.StrictAppRepository
import app.focustasks.data.repo.TagRepository
import app.focustasks.data.repo.TaskObserver
import app.focustasks.data.repo.TaskRepository
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.SettingsRepository
import app.focustasks.data.settings.StoredSettingsRepository
import app.focustasks.domain.timer.FocusController
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.feature.backup.BackupModule
import app.focustasks.feature.habits.HabitsModule
import app.focustasks.feature.reports.ReportsModule
import app.focustasks.feature.rewards.RewardsModule
import app.focustasks.feature.settings.SettingsModule
import app.focustasks.feature.sound.SoundModule
import app.focustasks.feature.strict.StrictModule
import app.focustasks.feature.tasks.TasksModule
import app.focustasks.feature.timer.TimerModule
import app.focustasks.feature.update.UpdateModule
import app.focustasks.feature.widgets.WidgetsModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/** What tests replace. Null means the real thing. */
class ContainerOverrides(
    val time: TimeSource? = null,
    val dispatchers: AppDispatchers = AppDispatchers(),
    val database: ((Context) -> AppDatabase)? = null,
    val stores: JsonStoreFactory? = null,
    val focusController: FocusController? = null,
    /** Length of a "minute" in timers. 1000 makes a 25 minute pomodoro last 25 seconds. */
    val millisPerMinute: Long = 60_000,
    val updateApiBaseUrl: String = BuildConfig.UPDATE_API_BASE_URL,
)

/** The app's singletons. All lazy, so tests only build what they touch. */
class AppContainer(
    val context: Context,
    val overrides: ContainerOverrides = ContainerOverrides(),
) {
    // Core
    val dispatchers: AppDispatchers = overrides.dispatchers

    /** Lives as long as the process. For work that must outlive a screen. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.default)
    val stores: JsonStoreFactory = overrides.stores ?: FileJsonStoreFactory(context, dispatchers)
    val settings: SettingsRepository by lazy {
        StoredSettingsRepository(stores.create("settings", AppSettings.serializer(), AppSettings()))
    }
    val time: TimeSource by lazy {
        overrides.time ?: SystemTimeSource(context) { settings.settings.value.general.dayStartMinutes }
    }

    // Data
    val database: AppDatabase by lazy { overrides.database?.invoke(context) ?: AppDatabase.create(context) }
    val tasks: TaskRepository by lazy { TaskRepository(database, time, { settings.settings.value.general.firstDayOfWeek() }, ::taskObservers) }
    val projects: ProjectRepository by lazy { ProjectRepository(database, time, ::taskObservers) }
    val tags: TagRepository by lazy { TagRepository(database, time) }
    val sessions: SessionRepository by lazy { SessionRepository(database, time) }
    val goals: GoalRepository by lazy { GoalRepository(database, time) }
    val habits: HabitRepository by lazy { HabitRepository(database, time) }
    val rewards: RewardRepository by lazy { RewardRepository(database, time) }
    val strictApps: StrictAppRepository by lazy { StrictAppRepository(database, time) }

    // Features. Each module's own file decides what is in it.
    val tasksModule: TasksModule by lazy { TasksModule(this) }
    val timerModule: TimerModule by lazy { TimerModule(this) }
    val soundModule: SoundModule by lazy { SoundModule(this) }
    val strictModule: StrictModule by lazy { StrictModule(this) }
    val rewardsModule: RewardsModule by lazy { RewardsModule(this) }
    val habitsModule: HabitsModule by lazy { HabitsModule(this) }
    val reportsModule: ReportsModule by lazy { ReportsModule(this) }
    val widgetsModule: WidgetsModule by lazy { WidgetsModule(this) }
    val settingsModule: SettingsModule by lazy { SettingsModule(this) }
    val backupModule: BackupModule by lazy { BackupModule(this) }
    val updateModule: UpdateModule by lazy { UpdateModule(this) }

    /** The timer comes first: on start and boot it restores its state before others look at it. */
    val modules: List<FeatureModule> by lazy {
        listOf(
            timerModule, tasksModule, soundModule, strictModule, rewardsModule, habitsModule, reportsModule,
            widgetsModule, settingsModule, backupModule, updateModule,
        )
    }

    val focusController: FocusController get() = timerModule.controller
    val focusObservers: List<FocusObserver> by lazy { modules.flatMap { it.focusObservers } }
    val taskObservers: List<TaskObserver> by lazy { modules.flatMap { it.taskObservers } }

    suspend fun onAppStart() {
        tasks.purgeDeleted()
        forEachModule { it.onAppStart() }
    }

    suspend fun onSystemEvent(event: SystemEvent) = forEachModule { it.onSystemEvent(event) }

    private suspend fun forEachModule(block: suspend (FeatureModule) -> Unit) = modules.forEach { module ->
        try {
            block(module)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("FocusTasks", "${module::class.simpleName} failed", e)
        }
    }
}
