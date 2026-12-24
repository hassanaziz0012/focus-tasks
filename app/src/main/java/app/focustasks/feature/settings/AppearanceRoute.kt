package app.focustasks.feature.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.core.ui.theme.LocalDarkTheme
import app.focustasks.core.ui.theme.colors
import app.focustasks.core.ui.theme.supportsDynamicColor
import app.focustasks.data.settings.AppearanceSettings
import app.focustasks.data.settings.ThemeMode
import app.focustasks.data.settings.ThemeScheme
import kotlinx.coroutines.launch

/** Theme mode, colour scheme, dynamic colour. */
@Composable
fun AppearanceRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    AppearanceScreen(
        appearance = settings.appearance,
        onChange = { transform ->
            container.appScope.launch { container.settings.update { it.copy(appearance = transform(it.appearance)) } }
        },
        onBack = navigator::back,
    )
}

@Composable
fun AppearanceScreen(
    appearance: AppearanceSettings,
    onChange: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    onBack: () -> Unit,
    dynamicAvailable: Boolean = supportsDynamicColor,
) {
    AppScaffold(title = stringResource(R.string.appearance_title), onBack = onBack) { padding ->
        SettingsColumn(padding) {
            ThemePreview()
            SectionHeader(stringResource(R.string.appearance_mode))
            val modeNames = mapOf(
                ThemeMode.SYSTEM to stringResource(R.string.appearance_mode_system),
                ThemeMode.LIGHT to stringResource(R.string.appearance_mode_light),
                ThemeMode.DARK to stringResource(R.string.appearance_mode_dark),
            )
            ChoiceGroup(
                options = ThemeMode.entries,
                selected = appearance.themeMode,
                onSelect = { mode -> onChange { it.copy(themeMode = mode) } },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { modeNames.getValue(it) }

            SectionHeader(stringResource(R.string.appearance_colors))
            val dynamic = appearance.dynamicColor && dynamicAvailable
            SchemeGrid(
                selected = if (dynamic) null else appearance.scheme,
                onSelect = { scheme -> onChange { it.copy(scheme = scheme, dynamicColor = false) } },
            )
            RowGroup(
                buildList {
                    if (dynamicAvailable) {
                        add { position ->
                            SwitchRow(
                                position = position,
                                title = stringResource(R.string.appearance_dynamic),
                                summary = stringResource(R.string.appearance_dynamic_summary),
                                icon = R.drawable.ic_wallpaper,
                                checked = appearance.dynamicColor,
                                onCheckedChange = { on -> onChange { it.copy(dynamicColor = on) } },
                                modifier = Modifier.testTag(SettingsTags.DYNAMIC_COLOR),
                            )
                        }
                    }
                    add { position ->
                        SwitchRow(
                            position = position,
                            title = stringResource(R.string.appearance_amoled),
                            summary = stringResource(R.string.appearance_amoled_summary),
                            icon = R.drawable.ic_contrast,
                            checked = appearance.amoledBlack,
                            onCheckedChange = { on -> onChange { it.copy(amoledBlack = on) } },
                            enabled = appearance.themeMode != ThemeMode.LIGHT,
                            modifier = Modifier.testTag(SettingsTags.AMOLED),
                        )
                    }
                },
            )
        }
    }
}

/** A small piece of the app in the current theme, so a change is seen at once. Decoration for TalkBack. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemePreview() {
    val description = stringResource(R.string.appearance_preview)
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag(SettingsTags.PREVIEW)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.day_today), style = MaterialTheme.typography.headlineSmallEmphasized)
                listOf(R.string.appearance_preview_one to true, R.string.appearance_preview_two to false).forEach { (text, done) ->
                    Surface(color = colors.surfaceContainerHighest, shape = MaterialTheme.shapes.large) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painterResource(if (done) R.drawable.ic_check_circle_fill else R.drawable.ic_radio_button_unchecked),
                                contentDescription = null,
                                tint = if (done) colors.primary else colors.outline,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    CircularWavyProgressIndicator(progress = { 0.65f }, modifier = Modifier.size(80.dp))
                    Icon(painterResource(R.drawable.ic_timer_fill), contentDescription = null, tint = colors.primary)
                }
                Box(
                    Modifier.size(48.dp).background(colors.tertiaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = colors.onTertiaryContainer) }
            }
        }
    }
}

private val ThemeScheme.label: Int
    get() = when (this) {
        ThemeScheme.MARIGOLD -> R.string.color_marigold
        ThemeScheme.FERN -> R.string.color_fern
        ThemeScheme.LAGOON -> R.string.color_lagoon
        ThemeScheme.IRIS -> R.string.color_iris
        ThemeScheme.ORCHID -> R.string.color_orchid
        ThemeScheme.GRAPHITE -> R.string.appearance_graphite
    }

@Composable
private fun SchemeGrid(selected: ThemeScheme?, onSelect: (ThemeScheme) -> Unit) {
    val perRow = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = perRow,
    ) {
        ThemeScheme.entries.forEach { scheme ->
            SchemeCard(scheme, scheme == selected, { onSelect(scheme) }, Modifier.weight(1f))
        }
    }
}

/** A sample in the scheme's own colours. The chosen one is squarer, outlined and ticked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SchemeCard(scheme: ThemeScheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = scheme.colors(LocalDarkTheme.current)
    val corner by animateDpAsState(if (selected) 16.dp else 32.dp, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "corner")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Column(
        modifier
            .clip(shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .testTag(SettingsTags.scheme(scheme.name))
            .background(colors.surfaceContainerHigh, shape)
            .then(if (selected) Modifier.border(3.dp, colors.primary, shape) else Modifier)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).background(colors.primary, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(20.dp))
                }
            }
            Box(Modifier.size(20.dp).background(colors.tertiary, CircleShape))
        }
        Box(Modifier.width(48.dp).height(8.dp).background(colors.secondaryContainer, CircleShape))
        Text(
            stringResource(scheme.label),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
