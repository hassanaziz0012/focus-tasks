package app.focustasks.data.settings

import app.focustasks.core.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SettingsRepository {
    /** `settings.value` is always loaded, so it can be read without suspending. */
    val settings: StateFlow<AppSettings>

    /** Returns once the change is on disk and visible in [settings]. */
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

class StoredSettingsRepository(private val store: JsonStore<AppSettings>) : SettingsRepository {
    private val mutex = Mutex()

    // One small file, needed before the first frame can be themed.
    private val state = MutableStateFlow(runBlocking { store.get() })
    override val settings: StateFlow<AppSettings> = state.asStateFlow()

    override suspend fun update(transform: (AppSettings) -> AppSettings) = mutex.withLock {
        state.value = store.update(transform)
    }
}
