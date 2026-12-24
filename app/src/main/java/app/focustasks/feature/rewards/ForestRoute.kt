package app.focustasks.feature.rewards

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.AchievementsDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.RewardLogDest
import app.focustasks.core.nav.SpeciesDest
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.core.ui.dayText
import app.focustasks.data.db.RewardEntryEntity
import app.focustasks.domain.rewards.GrowthStage
import java.time.format.DateTimeFormatter

/** Growing plant, points to collect and the grown forest. */
@Composable
fun ForestRoute(navigator: Navigator) {
    val viewModel = appViewModel { ForestViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ForestScreen(
        state = state,
        plant = rememberLivePlant(),
        onCollect = viewModel::collect,
        onPeriod = viewModel::selectPeriod,
        onStep = viewModel::step,
        onEnabled = viewModel::setEnabled,
        onSpecies = { navigator.navigate(SpeciesDest) },
        onLog = { navigator.navigate(RewardLogDest) },
        onAchievements = { navigator.navigate(AchievementsDest) },
        onBack = navigator::back,
    )
}

@Composable
fun ForestScreen(
    state: ForestUiState,
    plant: LivePlant,
    onCollect: (List<RewardEntryEntity>) -> Unit,
    onPeriod: (ForestPeriod) -> Unit,
    onStep: (Int) -> Unit,
    onEnabled: (Boolean) -> Unit,
    onSpecies: () -> Unit,
    onLog: () -> Unit,
    onAchievements: () -> Unit,
    onBack: () -> Unit,
) {
    AppScaffold(
        title = stringResource(R.string.forest_title),
        onBack = onBack,
        actions = {
            TopAction(R.drawable.ic_trophy, R.string.achievements_title, RewardTags.OPEN_ACHIEVEMENTS, onAchievements)
            TopAction(R.drawable.ic_history, R.string.reward_log_title, RewardTags.OPEN_LOG, onLog)
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testTag(RewardTags.GARDEN),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item { Constrained { Garden(state, plant) } }
            if (state.pending.isNotEmpty()) item { Constrained { PendingPoints(state.pending, onCollect) } }
            item { Constrained { GrowingCard(plant, state, onSpecies) } }
            item { Constrained { ForestSection(state, onPeriod, onStep) } }
            item {
                Constrained {
                    SwitchRow(
                        position = RowPosition(0, 1),
                        title = stringResource(R.string.garden_enabled),
                        summary = stringResource(R.string.garden_enabled_summary),
                        icon = R.drawable.ic_eco,
                        checked = state.enabled,
                        onCheckedChange = onEnabled,
                        modifier = Modifier.testTag(RewardTags.ENABLED),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopAction(icon: Int, label: Int, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(tag)) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

@Composable
private fun Constrained(content: @Composable () -> Unit) {
    Box(Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth().padding(horizontal = 16.dp)) { content() }
}

/** Short screens get a lower picture, so that the rest stays in reach. */
@Composable
private fun sceneHeight(preferred: Int) = minOf(preferred, LocalConfiguration.current.screenHeightDp * 55 / 100).dp

@Composable
private fun Garden(state: ForestUiState, plant: LivePlant) {
    Box {
        GardenScene(
            plant.species,
            plant.growth,
            Modifier.fillMaxWidth().height(sceneHeight(320)).clip(MaterialTheme.shapes.extraLarge),
            plant.withered,
        )
        Pill(Modifier.align(Alignment.TopStart).padding(12.dp).testTag(RewardTags.LEVEL)) {
            Icon(painterResource(R.drawable.ic_eco), null, Modifier.size(18.dp))
            Text(stringResource(R.string.garden_level, state.level.level), style = MaterialTheme.typography.labelLargeEmphasized)
        }
        if (state.streak > 0) {
            Pill(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                Icon(painterResource(R.drawable.ic_local_fire_department), null, Modifier.size(18.dp))
                Text(stringResource(R.string.garden_streak, state.streak), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}

@Composable
private fun Pill(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingPoints(pending: List<RewardEntryEntity>, onCollect: (List<RewardEntryEntity>) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.largeIncreased) {
        Column(Modifier.fillMaxWidth().padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.garden_waiting), style = MaterialTheme.typography.titleSmallEmphasized)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pending.take(MAX_DROPS).forEach { entry ->
                    val description = pluralStringResource(R.plurals.garden_collect_one, entry.points, entry.points)
                    Button(
                        onClick = { onCollect(listOf(entry)) },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.testTag(RewardTags.drop(entry.id)).semantics { contentDescription = description },
                    ) {
                        Icon(painterResource(entry.kind.icon), null, Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.garden_drop, entry.points),
                            Modifier.padding(start = 6.dp),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                    }
                }
            }
            FilledTonalButton(
                onClick = { onCollect(pending) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().testTag(RewardTags.COLLECT_ALL),
            ) { Text(stringResource(R.string.garden_collect_all, pending.sumOf { it.points })) }
        }
    }
}

private const val MAX_DROPS = 8

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrowingCard(plant: LivePlant, state: ForestUiState, onSpecies: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.largeIncreased) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(stringResource(plant.species.nameRes), style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        stringResource(GrowthStage.of(plant.growth).nameRes) + " · " +
                            stringResource(R.string.garden_points, plant.points, plant.pointsToGrow),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(RewardTags.PLANT_POINTS),
                    )
                }
                AssistChip(
                    onClick = onSpecies,
                    label = { Text(stringResource(R.string.garden_change_plant)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_potted_plant), null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag(RewardTags.OPEN_SPECIES),
                )
            }
            LinearWavyProgressIndicator(progress = { plant.growth }, modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(
                    when {
                        !state.enabled -> R.string.garden_paused
                        plant.withered -> R.string.garden_withered
                        else -> R.string.garden_hint
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(
                    R.string.garden_level_progress,
                    state.level.pointsInLevel,
                    state.level.pointsForNext,
                    state.level.level + 1,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ForestSection(state: ForestUiState, onPeriod: (ForestPeriod) -> Unit, onStep: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader(stringResource(R.string.garden_forest))
        ChoiceGroup(ForestPeriod.entries, state.period, onPeriod) {
            stringResource(
                when (it) {
                    ForestPeriod.DAY -> R.string.period_day
                    ForestPeriod.WEEK -> R.string.period_week
                    ForestPeriod.MONTH -> R.string.period_month
                },
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onStep(1) }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(RewardTags.PREVIOUS)) {
                Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.period_previous))
            }
            Text(
                periodLabel(state),
                style = MaterialTheme.typography.titleMediumEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { onStep(-1) },
                enabled = state.back > 0,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.testTag(RewardTags.NEXT),
            ) { Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.period_next)) }
        }
        val count = if (state.plants.isEmpty()) {
            stringResource(R.string.forest_empty)
        } else {
            stringResource(R.string.forest_count, state.grownCount, state.witheredCount)
        }
        ForestScene(state.plants, count, Modifier.fillMaxWidth().height(sceneHeight(260)).clip(MaterialTheme.shapes.extraLarge))
        Text(count, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(RewardTags.FOREST_COUNT))
    }
}

@Composable
private fun periodLabel(state: ForestUiState): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (state.period) {
        ForestPeriod.DAY -> dayText(state.from, state.today)
        ForestPeriod.WEEK -> if (state.back == 0) {
            stringResource(R.string.period_this_week)
        } else {
            stringResource(R.string.period_week_of, dayText(state.from, state.today))
        }

        ForestPeriod.MONTH -> state.from.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
    }
}
