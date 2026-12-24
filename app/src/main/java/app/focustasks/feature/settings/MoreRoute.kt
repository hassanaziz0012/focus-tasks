package app.focustasks.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.Dest
import app.focustasks.core.nav.ForestDest
import app.focustasks.core.nav.HabitsDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.data.settings.OptionalFeature

object MoreTags {
    const val LIST = "more_list"

    fun entry(dest: Dest): String = "more_${dest::class.simpleName}"
}

/** The More tab: every row comes from the features' `moreEntries`. */
@Composable
fun MoreRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val hidden = settings.general.hiddenFeatures
    val entries = remember(hidden) {
        container.modules.flatMap { it.moreEntries }.filterNot {
            (it.dest == HabitsDest && OptionalFeature.HABITS in hidden) || (it.dest == ForestDest && OptionalFeature.FOREST in hidden)
        }
    }
    MoreScreen(entries, navigator::navigate)
}

@Composable
fun MoreScreen(entries: List<MoreEntry>, onOpen: (Dest) -> Unit) {
    val groups = MoreGroup.entries
        .map { group -> group to entries.filter { it.group == group }.sortedBy { it.order } }
        .filter { it.second.isNotEmpty() }
    AppScaffold(title = stringResource(R.string.more_title)) { padding ->
        val direction = LocalLayoutDirection.current
        LazyColumn(
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().testTag(MoreTags.LIST),
        ) {
            items(groups, key = { it.first }) { (group, rows) ->
                Column(Modifier.widthIn(max = ContentMaxWidth)) {
                    SectionHeader(
                        stringResource(
                            when (group) {
                                MoreGroup.EXTRAS -> R.string.more_group_extras
                                MoreGroup.PREFERENCES -> R.string.more_group_preferences
                                MoreGroup.DATA -> R.string.more_group_data
                            },
                        ),
                    )
                    RowGroup(rows.map { entry -> { position -> EntryRow(position, entry, onOpen) } })
                }
            }
        }
    }
}

@Composable
private fun EntryRow(position: RowPosition, entry: MoreEntry, onOpen: (Dest) -> Unit) {
    LinkRow(
        position = position,
        title = stringResource(entry.title),
        summary = stringResource(entry.summary),
        icon = entry.icon,
        onClick = { onOpen(entry.dest) },
        modifier = Modifier.testTag(MoreTags.entry(entry.dest)),
    )
}
