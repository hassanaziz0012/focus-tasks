@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.sound

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.data.settings.SoundSettings

/** Picks the sound that plays during focus. */
@Composable
fun AmbientSoundRoute(navigator: Navigator) {
    val viewModel = appViewModel { SoundViewModel(it.settings, it.soundModule.player) }
    val settings by viewModel.state.collectAsStateWithLifecycle()
    StopPreviewOnLeave(viewModel::stopPreview)
    AmbientSoundScreen(
        sound = settings.sound,
        onBack = navigator::back,
        onSelect = viewModel::setNoise,
        onVolume = viewModel::setNoiseVolume,
        onDuringBreaks = viewModel::setDuringBreaks,
    )
}

@Composable
fun AmbientSoundScreen(
    sound: SoundSettings,
    onBack: () -> Unit,
    onSelect: (Noise?) -> Unit,
    onVolume: (Float) -> Unit,
    onDuringBreaks: (Boolean) -> Unit,
) {
    val selected = Noise.of(sound.ambientSound)
    AppScaffold(
        stringResource(R.string.ambient_sound_title),
        onBack = onBack,
        subtitle = stringResource(selected?.label ?: R.string.noise_off),
    ) { padding ->
        // Wider tiles for large text, so names do not break mid-word.
        val tileWidth = 104.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = tileWidth),
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = ContentMaxWidth).testTag(SoundTags.NOISE_GRID),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val volume = stringResource(R.string.sound_noise_volume)
                    BoxRow(RowPosition(0, 2)) {
                        VolumeSlider(volume, sound.ambientVolume, onVolume, Modifier.testTag(SoundTags.NOISE_VOLUME))
                    }
                    SwitchRow(
                        RowPosition(1, 2),
                        stringResource(R.string.sound_during_breaks),
                        sound.ambientDuringBreaks,
                        onDuringBreaks,
                        Modifier.testTag(SoundTags.DURING_BREAKS),
                    )
                }
            }
            items(listOf<Noise?>(null) + Noise.entries, key = { it?.key ?: "off" }) { noise ->
                NoiseTile(noise, noise == selected, onClick = { onSelect(noise) })
            }
        }
    }
}

/** The chosen tile turns into a filled cookie shape, so the choice does not rely on colour alone. */
@Composable
private fun NoiseTile(noise: Noise?, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (selected) colors.primary else colors.surfaceContainerHighest,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "tile",
    )
    val scale by animateFloatAsState(if (selected) 1f else 0.86f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "scale")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .testTag(SoundTags.noise(noise?.key))
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(container, if (selected) MaterialShapes.Cookie9Sided.toShape() else MaterialShapes.Circle.toShape()),
            )
            Icon(
                painterResource(noise?.icon ?: R.drawable.ic_volume_off),
                contentDescription = null,
                tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            stringResource(noise?.label ?: R.string.noise_off),
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}
