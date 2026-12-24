package app.focustasks.feature.update

import androidx.annotation.VisibleForTesting
import app.focustasks.BuildConfig
import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.SystemEvent
import app.focustasks.core.nav.UpdatesDest
import app.focustasks.feature.strict.openOutside
import java.io.File

/** Finds, verifies and installs new releases from GitHub. */
class UpdateModule(private val container: AppContainer) : FeatureModule {
    /**
     * End-to-end tests run a debug build, whose package and version no release matches. These pretend otherwise
     * about the installed app. Ignored in release builds; the checks on the downloaded file are never changed.
     */
    @VisibleForTesting
    var testInstalled: ApkInfo? = null

    /** Lets a test reach the installer hand-off without the system permission. Ignored in release builds. */
    @VisibleForTesting
    var testInstallAllowed: Boolean = false

    private val inspector by lazy {
        val real = AndroidApkInspector(container.context)
        object : ApkInspector by real {
            override fun installed(): ApkInfo = (if (BuildConfig.DEBUG) testInstalled else null) ?: real.installed()
        }
    }

    private val installer by lazy {
        val real = AndroidApkInstaller(container.context)
        object : ApkInstaller by real {
            override fun allowed(): Boolean = (BuildConfig.DEBUG && testInstallAllowed) || real.allowed()

            override fun install(file: File): Boolean {
                var opened = false
                return container.strictModule.guard.openOutside { opened = real.install(file) } && opened
            }
        }
    }

    val updater: UpdateManager by lazy {
        UpdateManager(
            apiBaseUrl = container.overrides.updateApiBaseUrl,
            repo = BuildConfig.UPDATE_REPO,
            directory = File(container.context.cacheDir, "updates"),
            http = UpdateHttp(UrlPolicy(allowLoopbackHttp = BuildConfig.DEBUG)),
            inspector = inspector,
            installer = installer,
            store = container.stores.create("updater", UpdaterData.serializer(), UpdaterData()),
            settings = container.settings,
            time = container.time,
            scope = container.appScope,
            dispatchers = container.dispatchers,
            debugBuild = { BuildConfig.DEBUG && testInstalled == null },
        )
    }

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.updates_title, R.string.updates_summary, R.drawable.ic_system_update, UpdatesDest, MoreGroup.DATA, order = 20),
    )

    override suspend fun onAppStart() {
        UpdateWorker.schedule(container.context, container.settings.settings.value.update.autoCheck)
        updater.restore()
    }

    /** The backup may bring another choice for the daily check. */
    override suspend fun onSystemEvent(event: SystemEvent) {
        if (event == SystemEvent.DATA_RESTORED) UpdateWorker.schedule(container.context, container.settings.settings.value.update.autoCheck)
    }
}
