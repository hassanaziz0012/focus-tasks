package app.focustasks.core.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.window.core.layout.WindowSizeClass
import app.focustasks.R
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.LocalSnackbar
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.feature.backup.backupNavGraph
import app.focustasks.feature.habits.habitsNavGraph
import app.focustasks.feature.reports.reportsNavGraph
import app.focustasks.feature.rewards.rewardsNavGraph
import app.focustasks.feature.settings.settingsNavGraph
import app.focustasks.feature.sound.soundNavGraph
import app.focustasks.feature.strict.strictNavGraph
import app.focustasks.feature.tasks.tasksNavGraph
import app.focustasks.feature.timer.MiniTimerBar
import app.focustasks.feature.timer.isMiniTimerVisible
import app.focustasks.feature.timer.timerNavGraph
import app.focustasks.feature.update.UpdatePromptHost
import app.focustasks.feature.update.updateNavGraph
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** The navigation bar items, in order. */
enum class TopLevel(
    val dest: TopLevelDest,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
    val feature: OptionalFeature? = null,
) {
    TASKS(TasksDest, R.string.nav_tasks, R.drawable.ic_task_alt, R.drawable.ic_task_alt_fill),
    CALENDAR(
        CalendarDest,
        R.string.nav_calendar,
        R.drawable.ic_calendar_month,
        R.drawable.ic_calendar_month_fill,
        OptionalFeature.CALENDAR,
    ),
    TIMER(TimerDest, R.string.nav_timer, R.drawable.ic_timer, R.drawable.ic_timer_fill),
    REPORTS(ReportsDest, R.string.nav_reports, R.drawable.ic_bar_chart, R.drawable.ic_bar_chart_fill, OptionalFeature.REPORTS),
    MORE(MoreDest, R.string.nav_more, R.drawable.ic_more_horiz, R.drawable.ic_more_horiz),
    ;

    val testTag: String get() = "nav_${name.lowercase()}"
}

/** Navigation bar on phones, rail on wide windows, the screens, and what floats above every screen. */
@Composable
fun AppShell(
    deepLinks: Flow<DeepLink> = emptyFlow(),
    navController: NavHostController = rememberNavController(),
) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val navigator = remember(navController) { NavControllerNavigator(navController) }
    val snackbar = remember { SnackbarHostState() }

    val entry by navController.currentBackStackEntryAsState()
    val current = entry?.destination
    val currentTab = TopLevel.entries.firstOrNull { current.isAt(it) }
    // Sub-screens keep the tab they were opened from highlighted.
    var lastTab by rememberSaveable { mutableStateOf(TopLevel.TASKS) }
    LaunchedEffect(currentTab) { currentTab?.let { lastTab = it } }

    LaunchedEffect(navigator) { deepLinks.collect { navigator.navigate(it.dest) } }

    val tabs = TopLevel.entries.filter { it.feature == null || it.feature !in settings.general.hiddenFeatures }
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val immersive = current?.hasRoute<FullScreenTimerDest>() == true
    val showBar = !wide && currentTab != null
    val showMiniTimer = !immersive && currentTab != TopLevel.TIMER
    // Whatever is lowest on the screen keeps clear of the system's navigation bar.
    val contentIsLowest = !showBar && !(showMiniTimer && isMiniTimerVisible())

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            if (wide && !immersive) AppRail(tabs, lastTab) { navigator.navigate(it.dest) }
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier
                        .weight(1f)
                        .then(if (contentIsLowest) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars)),
                ) {
                    AppNavHost(navController, navigator)
                    SnackbarHost(
                        snackbar,
                        Modifier.align(Alignment.BottomCenter).imePadding()
                            .then(if (contentIsLowest) Modifier.navigationBarsPadding() else Modifier),
                    )
                }
                if (showMiniTimer) {
                    MiniTimerBar(navigator, Modifier.fillMaxWidth().then(if (showBar) Modifier else Modifier.navigationBarsPadding()))
                }
                AnimatedVisibility(showBar) {
                    AppBar(tabs, currentTab ?: lastTab) { navigator.navigate(it.dest) }
                }
            }
        }
        UpdatePromptHost(navigator)
    }
}

@Composable
private fun AppBar(tabs: List<TopLevel>, selected: TopLevel, onSelect: (TopLevel) -> Unit) {
    ShortNavigationBar {
        tabs.forEach { tab ->
            ShortNavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, tab == selected) },
                label = { TabLabel(tab) },
                modifier = Modifier.testTag(tab.testTag),
            )
        }
    }
}

@Composable
private fun AppRail(tabs: List<TopLevel>, selected: TopLevel, onSelect: (TopLevel) -> Unit) {
    val window = currentWindowAdaptiveInfoV2().windowSizeClass
    // A phone in landscape is wide too, but has no room to spare.
    val tall = window.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val roomy = tall && window.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val state = rememberWideNavigationRailState(
        if (roomy) WideNavigationRailValue.Expanded else WideNavigationRailValue.Collapsed,
    )
    val expanded = state.targetValue == WideNavigationRailValue.Expanded
    val scope = rememberCoroutineScope()
    WideNavigationRail(
        state = state,
        header = if (!tall) null else ({
            IconButton(
                onClick = { scope.launch { state.toggle() } },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.padding(start = 24.dp),
            ) {
                Icon(
                    painterResource(if (expanded) R.drawable.ic_menu_open else R.drawable.ic_menu),
                    stringResource(if (expanded) R.string.nav_collapse else R.string.nav_expand),
                )
            }
        }),
    ) {
        tabs.forEach { tab ->
            WideNavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, tab == selected) },
                label = { TabLabel(tab) },
                railExpanded = expanded,
                modifier = Modifier.testTag(tab.testTag),
            )
        }
    }
}

/** All labels have to fit side by side (or below each other in landscape), so they stop growing at 130%. */
@Composable
private fun TabLabel(tab: TopLevel) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Text(stringResource(tab.label), maxLines = 1)
    }
}

@Composable
private fun TabIcon(tab: TopLevel, selected: Boolean) {
    Icon(painterResource(if (selected) tab.selectedIcon else tab.icon), contentDescription = null)
}

private fun NavDestination?.isAt(tab: TopLevel): Boolean = this != null && hasRoute(tab.dest::class)

/** Every feature adds its own screens in its `XNavGraph.kt`. */
@Composable
private fun AppNavHost(controller: NavHostController, navigator: Navigator) {
    val move: FiniteAnimationSpec<IntOffset> = MaterialTheme.motionScheme.defaultSpatialSpec()
    val fade: FiniteAnimationSpec<Float> = MaterialTheme.motionScheme.defaultEffectsSpec()

    // Tabs cross-fade; deeper screens slide in a little.
    fun betweenTabs(from: NavDestination, to: NavDestination) =
        TopLevel.entries.any { from.isAt(it) } && TopLevel.entries.any { to.isAt(it) }

    fun enter(tabs: Boolean, direction: Int): EnterTransition =
        fadeIn(fade) + if (tabs) EnterTransition.None else slideInHorizontally(move) { it / 8 * direction }

    fun exit(tabs: Boolean, direction: Int): ExitTransition =
        fadeOut(fade) + if (tabs) ExitTransition.None else slideOutHorizontally(move) { it / 8 * direction }

    NavHost(
        navController = controller,
        startDestination = TasksDest,
        modifier = Modifier.fillMaxSize(),
        enterTransition = { enter(betweenTabs(initialState.destination, targetState.destination), 1) },
        exitTransition = { exit(betweenTabs(initialState.destination, targetState.destination), -1) },
        popEnterTransition = { enter(betweenTabs(initialState.destination, targetState.destination), -1) },
        popExitTransition = { exit(betweenTabs(initialState.destination, targetState.destination), 1) },
    ) {
        tasksNavGraph(navigator)
        timerNavGraph(navigator)
        soundNavGraph(navigator)
        strictNavGraph(navigator)
        rewardsNavGraph(navigator)
        habitsNavGraph(navigator)
        reportsNavGraph(navigator)
        settingsNavGraph(navigator)
        backupNavGraph(navigator)
        updateNavGraph(navigator)
    }
}
