package app.focustasks.core

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.focustasks.core.nav.Dest
import app.focustasks.data.repo.TaskObserver
import app.focustasks.domain.timer.FocusObserver

/** System changes that invalidate alarms, widgets and computed dates. */
enum class SystemEvent {
    BOOT,
    APP_UPDATED,
    TIME_CHANGED,
    EXACT_ALARM_ALLOWED,

    /** A backup is about to replace all data. Cancel alarms and notifications while the old rows can still be read. */
    BEFORE_RESTORE,

    /** The data and settings were replaced (or a restore failed). Schedule and refresh everything again. */
    DATA_RESTORED,
}

enum class MoreGroup { EXTRAS, PREFERENCES, DATA }

/** A row on the More tab. Lower [order] comes first within its [group]. */
data class MoreEntry(
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    @param:DrawableRes val icon: Int,
    val dest: Dest,
    val group: MoreGroup,
    val order: Int,
)

/**
 * What a feature plugs into the app. Each feature owns its module file (`feature/x/XModule.kt`), so adding a
 * service or an observer never touches [AppContainer]. Modules are created lazily and live as long as the process.
 */
interface FeatureModule {
    val focusObservers: List<FocusObserver> get() = emptyList()
    val taskObservers: List<TaskObserver> get() = emptyList()
    val moreEntries: List<MoreEntry> get() = emptyList()

    /** Once per process start, on a background dispatcher, whatever started it (activity, alarm, widget). */
    suspend fun onAppStart() {}

    /** From `SystemEventReceiver`, on a background dispatcher. Has about ten seconds. */
    suspend fun onSystemEvent(event: SystemEvent) {}
}
