@file:OptIn(ExperimentalMaterial3Api::class)

package app.focustasks.feature.strict

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.StrictSettingsDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.strict.ViolationKind

/**
 * Strict mode on the timer screen: shows what is on, turns into the countdown while a rule is broken, and opens the quick
 * settings. Needs nothing but a place: `StrictModeChip(navigator)`.
 */
@Composable
fun StrictModeChip(navigator: Navigator, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val status by container.strictModule.guard.status.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    StrictModeChip(settings.strict, status, onClick = { open = true }, modifier)
    if (open) {
        val sheet = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = sheet) {
            val controls = rememberStrictControls(navigator)
            StrictModeSheet(
                StrictControls(
                    controls.state,
                    controls.missing,
                    controls.canFlip,
                    controls.onChange,
                    controls.onRequest,
                    onOpen = {
                        open = false
                        controls.onOpen(it)
                    },
                ),
            )
        }
    }
}

@Composable
fun StrictModeChip(strict: StrictSettings, status: StrictStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val broken = status.violation
    val rules = strict.rules
    val label = when {
        broken != null -> {
            val problem = stringResource(
                when (broken) {
                    ViolationKind.PHONE_LIFTED -> R.string.strict_chip_flip
                    ViolationKind.LEFT_APP, ViolationKind.BLOCKED_APP -> R.string.strict_chip_back
                },
            )
            status.graceSecondsLeft?.let { stringResource(R.string.strict_chip_countdown, problem, it) } ?: problem
        }
        rules.isEmpty() -> stringResource(R.string.strict_chip_off)
        rules.size == 1 -> stringResource(rules.single().chipLabel)
        else -> stringResource(R.string.strict_chip_on)
    }
    val alarmed = MaterialTheme.colorScheme.let {
        FilterChipDefaults.filterChipColors(
            selectedContainerColor = it.errorContainer,
            selectedLabelColor = it.onErrorContainer,
            selectedLeadingIconColor = it.onErrorContainer,
        )
    }
    FilterChip(
        selected = rules.isNotEmpty(),
        onClick = onClick,
        label = {
            // Announce the warning once, not every second of the countdown.
            Text(label, Modifier.semantics { if (broken != null && status.graceSecondsLeft == null) liveRegion = LiveRegionMode.Polite })
        },
        leadingIcon = {
            Icon(
                painterResource(
                    when {
                        broken != null -> R.drawable.ic_warning
                        rules.isEmpty() -> R.drawable.ic_shield
                        else -> R.drawable.ic_shield_fill
                    },
                ),
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        colors = if (broken != null) alarmed else FilterChipDefaults.filterChipColors(),
        modifier = modifier.testTag(StrictTags.CHIP),
    )
}

private val StrictRule.chipLabel: Int
    get() = when (this) {
        StrictRule.BLOCK_APPS -> R.string.strict_chip_block
        StrictRule.FLIP_PHONE -> R.string.strict_chip_flip_on
        StrictRule.STAY_IN_APP -> R.string.strict_chip_stay
    }

/** Off, the three rules, and the way to everything else. */
@Composable
fun StrictModeSheet(controls: StrictControls) = Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp).testTag(StrictTags.SHEET),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    MasterSwitch(controls.strict.enabled, controls::setEnabled)
    StrictRuleRows(controls)
    TextButton(
        onClick = { controls.onOpen(StrictSettingsDest) },
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.align(Alignment.CenterHorizontally).testTag(StrictTags.ALL_SETTINGS),
    ) { Text(stringResource(R.string.strict_all_settings)) }
}
