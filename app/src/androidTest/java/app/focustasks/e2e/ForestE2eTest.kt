package app.focustasks.e2e

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.focustasks.core.nav.ForestDest
import app.focustasks.core.nav.MoreDest
import app.focustasks.core.nav.TopLevel
import app.focustasks.data.db.RewardKind
import app.focustasks.data.repo.NewTask
import app.focustasks.feature.rewards.RewardTags
import app.focustasks.feature.settings.MoreTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ForestE2eTest : E2eTest() {
    private fun await(timeoutMillis: Long = 10_000, condition: suspend () -> Boolean) =
        compose.waitUntil(timeoutMillis) { runBlocking { condition() } }

    private fun openForest() {
        compose.onNodeWithTag(TopLevel.entries.first { it.dest == MoreDest }.testTag).performClick()
        waitForTag(MoreTags.entry(ForestDest))
        compose.onNodeWithTag(MoreTags.entry(ForestDest)).performClick()
        waitForTag(RewardTags.GARDEN)
    }

    private fun collectAll() {
        waitForTag(RewardTags.GARDEN)
        compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.COLLECT_ALL))
        compose.onNodeWithTag(RewardTags.COLLECT_ALL).performClick()
        await { container.rewards.observeUncollected().first().isEmpty() }
    }

    @Test
    fun aCompletedTaskEarnsPointsThatGrowThePlant() {
        runBlocking {
            val id = container.tasks.create(NewTask("Water the plants"))
            container.tasks.setCompleted(setOf(id), true)
        }
        openForest()
        collectAll()
        await { (container.rewards.getGrowingPlant()?.points ?: 0) > 0 }
    }

    @Test
    fun aFinishedPomodoroEarnsPoints() {
        // A test "minute" lasts 200 ms, so this pomodoro takes about five seconds.
        runBlocking { container.focusController.start() }
        await(30_000) { container.rewards.observeLog().first().any { it.kind == RewardKind.FOCUS } }
        openForest()
        collectAll()
    }
}
