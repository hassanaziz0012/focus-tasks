package app.focustasks.feature.strict

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.StrictSettingsDest

/** App blocking, flip mode and leave detection, all for the running focus only. */
class StrictModule(private val container: AppContainer) : FeatureModule {
    private val world by lazy { AndroidStrictWorld(container.context, container.time, container.dispatchers.main) }
    private val monitor by lazy {
        StrictMonitor(
            controller = container.focusController,
            settings = container.settings.settings,
            listed = container.strictApps::observe,
            world = world,
            effects = StrictNotifier(container.context, container.time),
            time = container.time,
            scope = container.appScope,
        )
    }

    val guard: StrictGuard get() = monitor
    val installedApps: InstalledApps by lazy { InstalledApps(container.context, container.dispatchers.io) }

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.strict_settings_title, R.string.strict_settings_summary, R.drawable.ic_shield, StrictSettingsDest, MoreGroup.PREFERENCES, order = 30),
    )

    /** Also runs when Android restarts the timer's service after process death; the timer is restored by then. */
    override suspend fun onAppStart() {
        world.attach()
        monitor.launch()
    }
}
