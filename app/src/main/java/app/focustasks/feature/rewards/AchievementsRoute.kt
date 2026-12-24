@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.rewards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.domain.rewards.Achievement
import app.focustasks.domain.rewards.AchievementStats

/** Badges. */
@Composable
fun AchievementsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val state by produceState(AchievementStats() to emptySet<String>()) {
        val engine = container.rewardsModule.engine
        engine.checkAchievements()
        container.rewards.observeAchievements().collect { unlocked ->
            value = engine.stats() to unlocked.mapTo(mutableSetOf()) { it.id }
        }
    }
    AchievementsScreen(state.first, state.second, navigator::back)
}

@Composable
fun AchievementsScreen(stats: AchievementStats, unlocked: Set<String>, onBack: () -> Unit) {
    AppScaffold(
        title = stringResource(R.string.achievements_title),
        subtitle = stringResource(R.string.achievements_count, unlocked.size, Achievement.entries.size),
        onBack = onBack,
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp, padding.calculateTopPadding(), 12.dp, padding.calculateBottomPadding() + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(Achievement.entries, key = { it.id }) { achievement ->
                val done = achievement.id in unlocked
                val colors = MaterialTheme.colorScheme
                Column(
                    Modifier.semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier.size(80.dp).background(
                            if (done) colors.primaryContainer else colors.surfaceContainerHigh,
                            if (done) MaterialShapes.Cookie9Sided.toShape() else MaterialShapes.Circle.toShape(),
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(achievement.icon),
                            contentDescription = null,
                            tint = if (done) colors.onPrimaryContainer else colors.outline,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    Text(
                        stringResource(achievement.nameRes),
                        style = if (done) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        if (done) {
                            stringResource(R.string.achievement_done)
                        } else {
                            stringResource(R.string.achievement_progress, achievement.progress(stats), achievement.target)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
