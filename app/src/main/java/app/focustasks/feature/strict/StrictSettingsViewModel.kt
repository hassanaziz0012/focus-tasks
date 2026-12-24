package app.focustasks.feature.strict

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.R
import app.focustasks.data.db.AppListType
import app.focustasks.data.repo.StrictAppRepository
import app.focustasks.data.settings.SettingsRepository
import app.focustasks.data.settings.StrictSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StrictSettingsState(
    val strict: StrictSettings = StrictSettings(),
    /** Apps on the list in use; null while loading. */
    val listedApps: Int? = null,
)

/** For the settings screen and the sheet on the timer screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class StrictSettingsViewModel(
    private val settings: SettingsRepository,
    apps: StrictAppRepository,
    /** Changes are saved even when the screen closes at once. */
    private val saveScope: CoroutineScope,
) : ViewModel() {
    private val strict = settings.settings.map { it.strict }.distinctUntilChanged()

    val state: StateFlow<StrictSettingsState> = combine(
        strict,
        strict.map { it.listType }.distinctUntilChanged().flatMapLatest(apps::observe),
    ) { strict, listed -> StrictSettingsState(strict, listed.size) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StrictSettingsState(settings.settings.value.strict))

    fun change(transform: (StrictSettings) -> StrictSettings) {
        saveScope.launch { settings.update { it.copy(strict = transform(it.strict)) } }
    }
}

/** "3 apps blocked" or "3 apps allowed". */
fun AppListType.countText(): Int = when (this) {
    AppListType.BLOCK -> R.plurals.strict_apps_blocked
    AppListType.ALLOW -> R.plurals.strict_apps_allowed
}
