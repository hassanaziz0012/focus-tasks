@file:OptIn(ExperimentalMaterial3Api::class)

package app.focustasks.feature.sound

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.AmbientSoundDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.SoundSettings
import app.focustasks.domain.timer.TimerPhase

/** Alarm sounds, volume, vibration and spoken time. */
@Composable
fun SoundSettingsRoute(navigator: Navigator) {
    val viewModel = appViewModel { SoundViewModel(it.settings, it.soundModule.player) }
    val settings by viewModel.state.collectAsStateWithLifecycle()
    StopPreviewOnLeave(viewModel::stopPreview)
    SoundSettingsScreen(
        settings = settings,
        onBack = navigator::back,
        onAlarm = viewModel::setAlarm,
        onAlarmVolume = {
            viewModel.setAlarmVolume(it)
            viewModel.previewAlarmVolume(it)
        },
        onVibrate = viewModel::setVibrate,
        onWhiteNoise = {
            viewModel.stopPreview()
            navigator.navigate(AmbientSoundDest)
        },
        onSpeak = viewModel::setSpeak,
        onSpeakEvery = viewModel::setSpeakEvery,
        onPickerClosed = viewModel::stopPreview,
    )
}

@Composable
fun SoundSettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onAlarm: (forBreak: Boolean, key: String) -> Unit,
    onAlarmVolume: (Float) -> Unit,
    onVibrate: (Boolean) -> Unit,
    onWhiteNoise: () -> Unit,
    onSpeak: (Boolean) -> Unit,
    onSpeakEvery: (Int) -> Unit,
    onPickerClosed: () -> Unit,
) {
    val sound = settings.sound
    // null: closed, false: after focus, true: after a break.
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    AppScaffold(stringResource(R.string.sound_settings_title), onBack = onBack) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .wrapContentWidth()
                .widthIn(max = ContentMaxWidth)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader(stringResource(R.string.sound_section_alarm))
            val focusName = alarmName(sound.focusEndSound, TimerPhase.FOCUS)
            val breakName = alarmName(sound.breakEndSound, TimerPhase.SHORT_BREAK)
            val focusTitle = stringResource(R.string.sound_focus_end)
            val breakTitle = stringResource(R.string.sound_break_end)
            val volumeTitle = stringResource(R.string.sound_alarm_volume)
            val vibrateTitle = stringResource(R.string.sound_vibrate)
            RowGroup(
                listOf(
                    { LinkRow(it, focusTitle, { picking = false }, Modifier.testTag(SoundTags.FOCUS_ALARM), value = focusName) },
                    { LinkRow(it, breakTitle, { picking = true }, Modifier.testTag(SoundTags.BREAK_ALARM), value = breakName) },
                    { BoxRow(it) { VolumeSlider(volumeTitle, sound.alarmVolume, onAlarmVolume, Modifier.testTag(SoundTags.ALARM_VOLUME)) } },
                    { SwitchRow(it, vibrateTitle, sound.vibrate, onVibrate, Modifier.testTag(SoundTags.VIBRATE), icon = R.drawable.ic_vibration) },
                ),
            )
            SectionHeader(stringResource(R.string.ambient_sound_title))
            val noiseTitle = stringResource(R.string.sound_during_focus)
            val noiseName = stringResource(Noise.of(sound.ambientSound)?.label ?: R.string.noise_off)
            RowGroup(
                listOf({ LinkRow(it, noiseTitle, onWhiteNoise, Modifier.testTag(SoundTags.WHITE_NOISE), value = noiseName) }),
            )
            SectionHeader(stringResource(R.string.sound_section_speech))
            val speakTitle = stringResource(R.string.sound_speak)
            val speakSummary = stringResource(R.string.sound_speak_summary)
            val every = settings.timer.speakEveryMinutes
            val everyTitle = stringResource(R.string.sound_speak_every)
            val everyText = pluralStringResource(R.plurals.minutes_short, every, every)
            RowGroup(
                listOfNotNull<@Composable (RowPosition) -> Unit>(
                    {
                        SwitchRow(
                            it, speakTitle, settings.timer.speakRemaining, onSpeak, Modifier.testTag(SoundTags.SPEAK),
                            summary = speakSummary, icon = R.drawable.ic_record_voice_over,
                        )
                    },
                    if (settings.timer.speakRemaining) {
                        {
                            BoxRow(it) {
                                Text(everyTitle, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.height(8.dp))
                                NumberStepper(every, onSpeakEvery, 1..30, everyTitle, valueText = everyText)
                            }
                        }
                    } else {
                        null
                    },
                ),
            )
        }
    }
    picking?.let { forBreak ->
        val close = {
            picking = null
            onPickerClosed()
        }
        ModalBottomSheet(onDismissRequest = close) {
            AlarmSoundList(
                title = stringResource(if (forBreak) R.string.sound_break_end else R.string.sound_focus_end),
                selected = selectedKey(sound, forBreak),
                onSelect = { onAlarm(forBreak, it) },
            )
        }
    }
}

private fun selectedKey(sound: SoundSettings, forBreak: Boolean): String {
    val key = if (forBreak) sound.breakEndSound else sound.focusEndSound
    return Alarm.resolve(key, if (forBreak) TimerPhase.SHORT_BREAK else TimerPhase.FOCUS)?.key ?: SoundSettings.SILENT
}

@Composable
private fun alarmName(key: String, phase: TimerPhase): String =
    stringResource(Alarm.resolve(key, phase)?.label ?: R.string.alarm_silent)

/** The content of the sound picker: silent first, then every alarm. Tapping one saves and plays it. */
@Composable
fun AlarmSoundList(title: String, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(SoundSettings.SILENT to R.string.alarm_silent) + Alarm.entries.map { it.key to it.label }
    Column(
        modifier
            .fillMaxWidth()
            .testTag(SoundTags.ALARM_LIST)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
        )
        options.forEachIndexed { index, (key, label) ->
            val isSelected = key == selected
            SegmentedListItem(
                selected = isSelected,
                onClick = { onSelect(key) },
                shapes = ListItemDefaults.segmentedShapes(index, options.size),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                leadingContent = {
                    Icon(
                        painterResource(
                            when {
                                isSelected -> R.drawable.ic_check_circle_fill
                                key == SoundSettings.SILENT -> R.drawable.ic_volume_off
                                else -> R.drawable.ic_music_note
                            },
                        ),
                        contentDescription = null,
                    )
                },
                modifier = Modifier.testTag(SoundTags.alarm(key)),
            ) { Text(stringResource(label)) }
        }
    }
}
