package app.focustasks.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.core.ui.theme.tabularDigits

/** Pick one of 2 to 5 short options: a connected button group. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ChoiceGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (T) -> String,
) {
    if (LocalDensity.current.fontScale > 1.3f) {
        // Large text needs the words whole more than the buttons in one row.
        FlowRow(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { option ->
                ToggleButton(
                    checked = option == selected,
                    onCheckedChange = { onSelect(option) },
                    shapes = ToggleButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.semantics { role = Role.RadioButton },
                ) { Text(label(option)) }
            }
        }
        return
    }
    Row(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) { Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** A swatch grid. The chosen colour changes shape and gets a check mark, so it does not rely on colour alone. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ColorPicker(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ProjectColor.entries.forEach { color ->
            val isSelected = color.argb == selected
            val name = stringResource(color.label)
            Swatch(isSelected, name, onClick = { onSelect(color.argb) }) {
                Box(
                    Modifier
                        .size(40.dp)
                        .background(Color(color.argb), if (isSelected) MaterialShapes.Cookie9Sided.toShape() else CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White)
                }
            }
        }
    }
}

/** Icons for projects and habits, by `AppIcon.key`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconPicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AppIcon.entries.forEach { icon ->
            val isSelected = icon.key == selected
            Swatch(isSelected, stringResource(icon.label), onClick = { onSelect(icon.key) }) {
                Box(
                    Modifier.size(40.dp).background(
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        if (isSelected) MaterialTheme.shapes.medium else CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(icon.drawable),
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Swatch(selected: Boolean, name: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .size(48.dp)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Minus and plus around a number. [valueText] is shown and announced, e.g. "25 min". */
@Composable
fun NumberStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    label: String,
    modifier: Modifier = Modifier,
    step: Int = 1,
    valueText: String = value.toString(),
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalIconButton(
            onClick = { onValueChange((value - step).coerceIn(range)) },
            enabled = value > range.first,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.action_decrease, label)) }
        Text(
            valueText,
            style = MaterialTheme.typography.titleMedium.tabularDigits(),
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 64.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        FilledTonalIconButton(
            onClick = { onValueChange((value + step).coerceIn(range)) },
            enabled = value < range.last,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.action_increase, label)) }
    }
}
