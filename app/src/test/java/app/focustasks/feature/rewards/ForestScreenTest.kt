package app.focustasks.feature.rewards

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import android.os.Looper
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.nav.SpeciesDest
import app.focustasks.data.db.PlantEntity
import app.focustasks.data.db.RewardKind
import app.focustasks.domain.rewards.Species
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.seedTestData
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ForestScreenTest : ScreenTest() {
    /** A week and a bit of use: trees over several days, one withered, points waiting. */
    private fun seedForest(): Unit = runBlocking {
        container.seedTestData()
        val day = Duration.ofDays(1).toMillis()
        val now = container.time.nowMillis()
        val species = listOf(
            Species.OAK, Species.PINE, Species.CHERRY, Species.SUNFLOWER, Species.BIRCH, Species.OAK,
            Species.MAPLE, Species.WILLOW, Species.PINE, Species.CACTUS, Species.LANTERN, Species.CHERRY,
        )
        species.forEachIndexed { i, kind ->
            val at = now - (i / 4) * day - i
            container.rewards.plant(
                PlantEntity(species = kind.key, points = kind.pointsToGrow, pointsToGrow = kind.pointsToGrow, plantedAt = at, grownAt = at, position = i),
            )
        }
        container.rewards.plant(PlantEntity(species = "oak", points = 0, pointsToGrow = 100, plantedAt = now, grownAt = now))
        container.rewards.plant(PlantEntity(species = "cherry", points = 122, pointsToGrow = 180, plantedAt = now))
        container.rewards.award("a", RewardKind.DAILY_USE, 5, at = now - day)
        container.rewards.award("b", RewardKind.DAILY_USE, 5)
        container.rewards.award("c", RewardKind.FOCUS, 30, "Write the quarterly report")
        container.rewards.award("d", RewardKind.TASK_COMPLETED, 5, "Do the laundry")
        val old = container.rewards.observeUncollected().first().first { it.key == "a" }
        container.rewards.collect(old.id) { plant, _ -> plant }
    }

    /** The database answers on its own threads, which the compose clock does not wait for. */
    private fun await(condition: () -> Boolean): Unit = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun awaitGarden() = await {
        compose.onAllNodesWithContentDescription("Blossom cherry", substring = true).fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithText("2 day streak").fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun tappingPointsCollectsThem() {
        seedForest()
        val navigator = RecordingNavigator()
        show { ForestRoute(navigator) }
        awaitGarden()
        val drop = runBlocking { container.rewards.observeUncollected().first().first { it.key == "c" } }
        compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.drop(drop.id)))
        compose.onNodeWithTag(RewardTags.drop(drop.id)).performClick()
        await { runBlocking { container.rewards.getGrowingPlant()!!.points == 152 } }

        compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.COLLECT_ALL))
        compose.onNodeWithTag(RewardTags.COLLECT_ALL).performClick()
        await { runBlocking { container.rewards.observeUncollected().first().none { it.key in listOf("b", "d") } } }

        compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.OPEN_SPECIES))
        compose.onNodeWithTag(RewardTags.OPEN_SPECIES).performClick()
        assertEquals(listOf(SpeciesDest), navigator.visited)
    }

    @Test
    fun theForestCanShowDaysAndWeeks() {
        seedForest()
        show { ForestRoute(RecordingNavigator()) }
        awaitGarden()
        compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.FOREST_COUNT))
        await { compose.onAllNodesWithText("4 grown, 1 withered").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(RewardTags.PREVIOUS).performClick()
        compose.waitForIdle()
        await { compose.onAllNodesWithText("4 grown, 0 withered").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(RewardTags.NEXT).performClick()
        compose.waitForIdle()
        await { compose.onAllNodesWithText("4 grown, 1 withered").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aRunningSessionGrowsThePlant() {
        seedForest()
        show { SessionPlant() }
        compose.onNodeWithTag(RewardTags.SESSION_PLANT).assertIsDisplayed()
        var live: LivePlant? = null
        show { live = rememberLivePlant() }
        await { live!!.points == 122 }
        val before = live!!.growth
        runBlocking { container.focusController.start() }
        testContainer.clock.advanceMinutes(20)
        runBlocking { container.focusController.pause() }
        await { live!!.growth > before }
        assertEquals(before + 20f / 180, live!!.growth, 0.001f)
        runBlocking { container.focusController.stop() }
        await { live!!.withered }
    }

    @Test
    fun choosingAnUnlockedPlant() {
        show { SpeciesRoute(RecordingNavigator()) }
        compose.onNodeWithTag(RewardTags.species(Species.SUNFLOWER)).performScrollTo().performClick()
        await { container.settings.settings.value.rewards.nextSpecies == "sunflower" }
    }

    @Test
    fun screenshots() {
        seedForest()
        screenshot("rewards_forest", prepare = ::awaitGarden) { ForestRoute(RecordingNavigator()) }
    }

    @Test
    fun screenshotForestWeekAndRest() {
        seedForest()
        screenshot(
            "rewards_forest_week",
            listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark),
            prepare = {
                awaitGarden()
                compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.FOREST_COUNT))
                compose.onNodeWithText("Week").performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.FOREST_COUNT))
            },
        ) { ForestRoute(RecordingNavigator()) }
        screenshot("rewards_species", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)) {
            SpeciesScreen(level = 5, chosen = "cherry", onChoose = {}, onBack = {})
        }
        screenshot(
            "rewards_achievements",
            listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark),
            prepare = { await { compose.onAllNodesWithText("Unlocked").fetchSemanticsNodes().size >= 2 } },
        ) { AchievementsRoute(RecordingNavigator()) }
        screenshot(
            "rewards_log",
            listOf(ScreenVariant.PhoneLight),
            prepare = { await { compose.onAllNodesWithText("Do the laundry", substring = true).fetchSemanticsNodes().isNotEmpty() } },
        ) { RewardLogRoute(RecordingNavigator()) }
    }

    /** Every species at every stage, to judge the art. */
    @Test
    fun screenshotArt() = screenshot("rewards_art", listOf(ScreenVariant("phone_light", "w800dp-h1000dp-port-mdpi"), ScreenVariant("phone_dark", "w800dp-h1000dp-port-mdpi", dark = true))) {
        Column {
            Species.entries.forEach { species ->
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    listOf(0f, 0.15f, 0.35f, 0.65f, 1f).forEach { growth ->
                        PlantPicture(species, growth, Modifier.weight(1f).fillMaxHeight())
                    }
                    PlantPicture(species, 0.9f, Modifier.weight(1f).fillMaxHeight(), withered = species.ordinal % 2 == 0)
                }
            }
        }
    }

}
