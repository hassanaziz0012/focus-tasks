package app.focustasks.feature.rewards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.domain.rewards.LevelProgress
import app.focustasks.domain.rewards.Species
import kotlinx.coroutines.launch

/** All species and what unlocks them. */
@Composable
fun SpeciesRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val points by remember { container.rewards.observeCollectedPoints() }.collectAsStateWithLifecycle(0)
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SpeciesScreen(
        level = LevelProgress.of(points).level,
        chosen = settings.rewards.nextSpecies,
        onChoose = { scope.launch { container.rewardsModule.engine.choose(it) } },
        onBack = navigator::back,
    )
}

@Composable
fun SpeciesScreen(level: Int, chosen: String?, onChoose: (Species) -> Unit, onBack: () -> Unit) {
    AppScaffold(title = stringResource(R.string.species_title), subtitle = stringResource(R.string.garden_level, level), onBack = onBack) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding() + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.species_hint), style = MaterialTheme.typography.bodyMedium)
            }
            items(Species.entries, key = { it.key }) { species ->
                val locked = species.unlockLevel > level
                val selected = species.key == chosen
                val colors = MaterialTheme.colorScheme
                Surface(
                    color = if (selected) colors.primaryContainer else colors.surfaceContainer,
                    shape = if (selected) MaterialTheme.shapes.extraLargeIncreased else MaterialTheme.shapes.large,
                    modifier = Modifier
                        .testTag(RewardTags.species(species))
                        .clip(MaterialTheme.shapes.large)
                        .selectable(selected, enabled = !locked, role = Role.RadioButton) { onChoose(species) },
                ) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        PlantPicture(
                            species,
                            1f,
                            Modifier.fillMaxWidth().aspectRatio(1f),
                            silhouette = if (locked) colors.outlineVariant else null,
                        )
                        Text(
                            stringResource(species.nameRes),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            when {
                                locked -> stringResource(R.string.species_locked, species.unlockLevel)
                                selected -> stringResource(R.string.species_next)
                                else -> stringResource(R.string.species_cost, species.pointsToGrow)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
