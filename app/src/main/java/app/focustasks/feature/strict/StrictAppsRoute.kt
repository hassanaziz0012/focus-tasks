@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.strict

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.data.db.AppListType
import app.focustasks.data.repo.StrictAppRepository
import app.focustasks.data.settings.SettingsRepository
import java.text.Normalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

object StrictAppsTags {
    const val SEARCH = "strict_apps_search"
    const val LIST_TYPE = "strict_apps_type"
    const val SELECT_ALL = "strict_apps_all"
    const val CLEAR = "strict_apps_clear"
    fun app(packageName: String): String = "strict_app_$packageName"
}

data class StrictAppsState(
    val type: AppListType = AppListType.BLOCK,
    val query: String = "",
    /** The apps that match [query]; null while loading. */
    val apps: List<InstalledApp>? = null,
    val selected: Set<String> = emptySet(),
) {
    val allSelected: Boolean get() = apps.orEmpty().all { it.packageName in selected }
    val noneSelected: Boolean get() = apps.orEmpty().none { it.packageName in selected }
}

@OptIn(ExperimentalCoroutinesApi::class)
class StrictAppsViewModel(
    private val settings: SettingsRepository,
    private val list: StrictAppRepository,
    installed: suspend () -> List<InstalledApp>,
    private val saveScope: CoroutineScope,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val listed = settings.settings.map { it.strict.listType }.distinctUntilChanged()
        .flatMapLatest { type -> list.observe(type).map { apps -> type to apps.mapTo(mutableSetOf()) { it.packageName } } }

    val state: StateFlow<StrictAppsState> = combine(
        flow { emit(installed()) },
        query,
        listed,
    ) { apps, query, (type, selected) ->
        StrictAppsState(type, query, apps.filter { it.matches(query) }, selected)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StrictAppsState(settings.settings.value.strict.listType))

    fun search(text: String) {
        query.value = text
    }

    fun setType(type: AppListType) {
        saveScope.launch { settings.update { it.copy(strict = it.strict.copy(listType = type)) } }
    }

    fun select(app: InstalledApp, on: Boolean) = select(listOf(app), on)

    /** All apps that are shown, so a search narrows it down. */
    fun selectShown(on: Boolean) = select(state.value.apps.orEmpty(), on)

    private fun select(apps: List<InstalledApp>, on: Boolean) {
        val type = state.value.type
        saveScope.launch { list.setAll(apps.associate { it.packageName to it.label }, type, on) }
    }
}

/** Ignores case and accents. */
internal fun InstalledApp.matches(query: String): Boolean {
    fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
    return label.plain().contains(query.trim().plain(), ignoreCase = true)
}

/** Searchable list of apps to block or allow. */
@Composable
fun StrictAppsRoute(navigator: Navigator) {
    val installed = LocalAppContainer.current.strictModule.installedApps
    val vm = appViewModel { StrictAppsViewModel(it.settings, it.strictApps, it.strictModule.installedApps::load, it.appScope) }
    val state by vm.state.collectAsStateWithLifecycle()
    StrictAppsScreen(
        state = state,
        onType = vm::setType,
        onSearch = vm::search,
        onSelect = vm::select,
        onSelectShown = vm::selectShown,
        onBack = navigator::back,
        icon = { app ->
            val icon by produceState(installed.cachedIcon(app.packageName), app.packageName) { value = installed.icon(app.packageName) }
            AppIconImage(icon)
        },
    )
}

@Composable
fun StrictAppsScreen(
    state: StrictAppsState,
    onType: (AppListType) -> Unit,
    onSearch: (String) -> Unit,
    onSelect: (InstalledApp, Boolean) -> Unit,
    onSelectShown: (Boolean) -> Unit,
    onBack: () -> Unit,
    icon: @Composable (InstalledApp) -> Unit = { AppIconImage(null) },
) = AppScaffold(title = stringResource(R.string.strict_apps_title), onBack = onBack) { padding ->
    val apps = state.apps
    Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = ContentMaxWidth).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item(key = "type") { TypeChoice(state.type, onType) }
            // Typing must not lose the field when it scrolls, so it is an item of its own that stays on top.
            stickyHeader(key = "search") { SearchField(state.query, onSearch) }
            if (apps != null && apps.isNotEmpty()) {
                item(key = "select") { SelectionBar(state, onSelectShown) }
                itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                    AppRow(app, app.packageName in state.selected, index, apps.size, onSelect, icon)
                }
            }
            if (apps == null) item(key = "loading") { LoadingState(Modifier.fillParentMaxHeight(0.5f)) }
            if (apps != null && apps.isEmpty()) {
                item(key = "none") {
                    EmptyState(
                        icon = R.drawable.ic_search,
                        title = stringResource(R.string.strict_apps_none),
                        text = stringResource(R.string.strict_apps_none_text),
                        modifier = Modifier.fillParentMaxHeight(0.6f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TypeChoice(type: AppListType, onType: (AppListType) -> Unit) = Column(Modifier.padding(bottom = 8.dp)) {
    ChoiceGroup(AppListType.entries, type, onType, Modifier.testTag(StrictAppsTags.LIST_TYPE)) {
        stringResource(if (it == AppListType.BLOCK) R.string.strict_type_block else R.string.strict_type_allow)
    }
    Text(
        stringResource(if (type == AppListType.BLOCK) R.string.strict_type_block_text else R.string.strict_type_allow_text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit) = TextField(
    value = query,
    onValueChange = onSearch,
    placeholder = { Text(stringResource(R.string.strict_apps_search)) },
    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
    trailingIcon = {
        if (query.isNotEmpty()) {
            IconButton(onClick = { onSearch("") }, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_clear))
            }
        }
    },
    singleLine = true,
    shape = CircleShape,
    colors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    ),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    modifier = Modifier.fillMaxWidth().testTag(StrictAppsTags.SEARCH),
)

@Composable
private fun SelectionBar(state: StrictAppsState, onSelectShown: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        pluralStringResource(state.type.countText(), state.selected.size, state.selected.size),
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.weight(1f),
    )
    TextButton(
        onClick = { onSelectShown(true) },
        enabled = !state.allSelected,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.testTag(StrictAppsTags.SELECT_ALL),
    ) { Text(stringResource(R.string.strict_select_all)) }
    TextButton(
        onClick = { onSelectShown(false) },
        enabled = !state.noneSelected,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.testTag(StrictAppsTags.CLEAR),
    ) { Text(stringResource(R.string.action_clear)) }
}

@Composable
private fun AppRow(
    app: InstalledApp,
    selected: Boolean,
    index: Int,
    count: Int,
    onSelect: (InstalledApp, Boolean) -> Unit,
    icon: @Composable (InstalledApp) -> Unit,
) = SegmentedListItem(
    checked = selected,
    onCheckedChange = { onSelect(app, it) },
    shapes = ListItemDefaults.segmentedShapes(index, count),
    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    leadingContent = { icon(app) },
    trailingContent = { Checkbox(checked = selected, onCheckedChange = null) },
    modifier = Modifier.testTag(StrictAppsTags.app(app.packageName)),
) { Text(app.label) }

/** Keeps its place while the picture is loading. */
@Composable
fun AppIconImage(icon: ImageBitmap?) = Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
    if (icon != null) {
        Image(icon, contentDescription = null, Modifier.fillMaxSize())
    } else {
        Icon(painterResource(R.drawable.ic_apps), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
