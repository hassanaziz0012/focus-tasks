package app.focustasks.feature.rewards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.domain.rewards.Species
import kotlinx.coroutines.delay

/** A plant at [progress] 0 (seed) to 1 (fully grown), without scenery. For the timer or any small spot. */
@Composable
fun RewardPlant(progress: Float, modifier: Modifier = Modifier, species: Species = Species.OAK, withered: Boolean = false) {
    PlantPicture(species, progress, modifier, withered)
}

/** What the garden shows: the growing plant including the running focus, or the one that just withered. */
data class LivePlant(val species: Species, val growth: Float, val points: Int, val pointsToGrow: Int, val withered: Boolean)

@Composable
fun rememberLivePlant(): LivePlant {
    val container = LocalAppContainer.current
    val engine = container.rewardsModule.engine
    val timer by container.focusController.state.collectAsStateWithLifecycle()
    val plant by remember { container.rewards.observeGrowingPlant() }.collectAsStateWithLifecycle(null)
    val withered by remember { engine.state.data }.collectAsStateWithLifecycle(RewardState())
    var elapsed by remember { mutableLongStateOf(0L) }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val growing = settings.rewards.enabled
    LaunchedEffect(timer, growing) {
        if (!growing || !timer.isActive || !timer.isFocus) {
            elapsed = 0
            return@LaunchedEffect
        }
        while (true) {
            elapsed = timer.elapsedMillis(container.time.stamp())
            if (!timer.isRunning) break
            delay(1_000)
        }
    }

    val points = plant?.points ?: 0
    val dead = withered.witheredSpecies
    if (dead != null && !timer.isActive) {
        val species = Species.of(dead)
        return LivePlant(species, withered.witheredGrowth, points, plant?.pointsToGrow ?: species.pointsToGrow, true)
    }
    val species = Species.of(plant?.species ?: Species.OAK.key)
    val goal = plant?.pointsToGrow ?: species.pointsToGrow
    val minutes = elapsed.toFloat() / container.overrides.millisPerMinute
    return LivePlant(species, ((points + minutes) / goal).coerceIn(0f, 1f), points, goal, false)
}

/** The plant of the running session, ready to drop into a screen. Nothing when the forest is switched off or hidden. */
@Composable
fun SessionPlant(modifier: Modifier = Modifier) {
    val settings by LocalAppContainer.current.settings.settings.collectAsStateWithLifecycle()
    if (!settings.rewards.enabled || OptionalFeature.FOREST in settings.general.hiddenFeatures) return
    val plant = rememberLivePlant()
    RewardPlant(plant.growth, modifier.testTag(RewardTags.SESSION_PLANT), plant.species, plant.withered)
}
