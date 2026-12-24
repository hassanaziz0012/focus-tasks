package app.focustasks.feature.rewards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.dayText
import app.focustasks.data.db.RewardEntryEntity
import java.time.LocalDate

/** What earned each award. */
@Composable
fun RewardLogRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val entries by remember { container.rewards.observeLog() }.collectAsStateWithLifecycle(null)
    RewardLogScreen(entries, container.time.today(), navigator::back)
}

@Composable
fun RewardLogScreen(entries: List<RewardEntryEntity>?, today: LocalDate, onBack: () -> Unit) {
    AppScaffold(title = stringResource(R.string.reward_log_title), onBack = onBack) { padding ->
        if (entries == null) return@AppScaffold
        if (entries.isEmpty()) {
            EmptyState(
                R.drawable.ic_history,
                stringResource(R.string.log_empty_title),
                stringResource(R.string.log_empty_text),
                Modifier.padding(padding),
            )
            return@AppScaffold
        }
        val context = LocalContext.current
        val days = entries.groupBy { it.day }.toList()
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag(RewardTags.LOG),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            days.forEach { (day, rows) ->
                item(key = day.toString()) { SectionHeader(dayText(day, today), Modifier.widthIn(max = ContentMaxWidth)) }
                itemsIndexed(rows, key = { _, it -> it.id }) { index, entry ->
                    val (title, detail) = rewardTitle(context, entry)
                    val waiting = if (entry.collectedAt == null) stringResource(R.string.log_waiting) else null
                    val supporting = listOfNotNull(detail, waiting).joinToString(" · ")
                    SegmentedListItem(
                        onClick = {},
                        shapes = ListItemDefaults.segmentedShapes(index, rows.size),
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.widthIn(max = ContentMaxWidth),
                        leadingContent = { Icon(painterResource(entry.kind.icon), contentDescription = null) },
                        supportingContent = if (supporting.isEmpty()) null else ({ Text(supporting) }),
                        trailingContent = {
                            Text(stringResource(R.string.log_points, entry.points), style = MaterialTheme.typography.titleMediumEmphasized)
                        },
                    ) { Text(title) }
                }
            }
        }
    }
}
