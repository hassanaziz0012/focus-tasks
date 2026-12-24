package app.focustasks.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.focustasks.R

/**
 * A group of settings rows with the expressive segmented look. Build the rows first, so each knows its place:
 * `RowGroup(listOf({ SwitchRow(it, ...) }, { LinkRow(it, ...) }))`.
 */
@Composable
fun RowGroup(rows: List<@Composable (RowPosition) -> Unit>, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        rows.forEachIndexed { index, row -> row(RowPosition(index, rows.size)) }
    }
}

/** Place in a [RowGroup]; decides which corners are round. */
data class RowPosition(val index: Int, val count: Int)

/** The whole row is the switch: one touch target and one announcement. */
@Composable
fun SwitchRow(
    position: RowPosition,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = ListItemDefaults.segmentedShapes(position.index, position.count),
        // The switch already shows the state; do not also recolour the row.
        colors = rowColors(),
        modifier = modifier,
        enabled = enabled,
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) { Text(title) }
}

/** Opens a screen or a dialog. [value] shows the current choice at the end of the row. */
@Composable
fun LinkRow(
    position: RowPosition,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(position.index, position.count),
        colors = rowColors(),
        modifier = modifier,
        enabled = enabled,
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = {
            if (value != null) {
                Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = 160.dp))
            } else {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
            }
        },
    ) { Text(title) }
}

@Composable
private fun rowColors() = MaterialTheme.colorScheme.let { colors ->
    ListItemDefaults.segmentedColors(
        containerColor = colors.surfaceContainer,
        selectedContainerColor = colors.surfaceContainer,
        selectedContentColor = colors.onSurface,
        selectedLeadingContentColor = colors.onSurfaceVariant,
        selectedTrailingContentColor = colors.onSurfaceVariant,
        selectedSupportingContentColor = colors.onSurfaceVariant,
    )
}

/** Content that is not a list row (a slider, a picker) on the same surface as the rows. */
@Composable
fun BoxRow(position: RowPosition, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = ListItemDefaults.segmentedShapes(position.index, position.count).shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}
