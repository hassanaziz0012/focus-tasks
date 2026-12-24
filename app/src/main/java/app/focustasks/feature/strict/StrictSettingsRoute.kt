@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.strict

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.Dest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.PermissionsDest
import app.focustasks.core.nav.StrictAppsDest
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import app.focustasks.feature.settings.isGranted
import app.focustasks.feature.settings.rememberMissingPermissions
import app.focustasks.feature.settings.rememberPermissionRequester

object StrictTags {
    const val MASTER = "strict_master"
    const val APPS = "strict_apps"
    const val PENALTY = "strict_penalty"
    const val GRACE = "strict_grace"
    const val CHIP = "strict_chip"
    const val SHEET = "strict_sheet"
    const val ALL_SETTINGS = "strict_all_settings"
    fun rule(rule: StrictRule): String = "strict_rule_${rule.name.lowercase()}"
    fun missing(permission: AppPermission): String = "strict_missing_${permission.name.lowercase()}"
}

/** Everything the settings screen and the timer's sheet need. */
class StrictControls(
    val state: StrictSettingsState,
    /** Permissions that the rules in force lack. */
    val missing: List<AppPermission>,
    val canFlip: Boolean,
    val onChange: ((StrictSettings) -> StrictSettings) -> Unit,
    val onRequest: (List<AppPermission>) -> Unit,
    val onOpen: (Dest) -> Unit,
) {
    val strict: StrictSettings get() = state.strict

    /** Switches the rule at once and then asks for what it needs. */
    fun setRule(rule: StrictRule, on: Boolean) {
        onChange { it.withRule(rule, on) }
        if (on) onRequest(rule.permissions)
    }

    fun setEnabled(on: Boolean) {
        onChange { it.withEnabled(on) }
        if (on) onRequest(strict.withEnabled(true).rules.flatMap { it.permissions }.distinct())
    }
}

@Composable
fun rememberStrictControls(navigator: Navigator): StrictControls {
    val vm = appViewModel(key = "strict") { StrictSettingsViewModel(it.settings, it.strictApps, it.appScope) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val requester = rememberPermissionRequester()
    val missing = rememberMissingPermissions(state.strict.rules.flatMap { it.permissions }.distinct())
    val canFlip = remember { hasMotionSensor(context) }
    return StrictControls(
        state = state,
        missing = missing,
        canFlip = canFlip,
        onChange = vm::change,
        onRequest = { wanted -> requester.request(wanted.filterNot { it.isGranted(context) }) },
        onOpen = navigator::navigate,
    )
}

private fun hasMotionSensor(context: Context): Boolean {
    val sensors = context.getSystemService<SensorManager>() ?: return false
    return listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER).any { sensors.getDefaultSensor(it) != null }
}

/** Strict mode switches with permission explanations. */
@Composable
fun StrictSettingsRoute(navigator: Navigator) = StrictSettingsScreen(rememberStrictControls(navigator), navigator::back)

@Composable
fun StrictSettingsScreen(controls: StrictControls, onBack: () -> Unit) {
    val strict = controls.strict
    AppScaffold(title = stringResource(R.string.strict_settings_title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = ContentMaxWidth).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MasterSwitch(strict.enabled, controls::setEnabled)
                SectionHeader(stringResource(R.string.strict_section_rules))
                StrictRuleRows(controls)
                SectionHeader(stringResource(R.string.strict_section_slip))
                RowGroup(
                    listOf(
                        { position -> PenaltyRow(position, strict, controls.onChange) },
                        { position -> GraceRow(position, strict, controls.onChange) },
                    ),
                )
                SectionHeader(stringResource(R.string.strict_section_safe))
                RowGroup(
                    listOf(
                        { position ->
                            BoxRow(position) {
                                Text(stringResource(R.string.strict_safe_text), style = MaterialTheme.typography.bodyMedium)
                            }
                        },
                        { position ->
                            LinkRow(
                                position,
                                title = stringResource(R.string.permissions_title),
                                summary = stringResource(R.string.permissions_summary),
                                icon = R.drawable.ic_lock_open,
                                onClick = { controls.onOpen(PermissionsDest) },
                            )
                        },
                    ),
                )
            }
        }
    }
}

/** The one loud element: on is a bold primary card with a spiky shield, off is calm. */
@Composable
fun MasterSwitch(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(if (on) colors.primary else colors.surfaceContainerHigh, effects)
    val content by animateColorAsState(if (on) colors.onPrimary else colors.onSurface, effects)
    val badge by animateColorAsState(if (on) colors.primaryContainer else colors.surfaceContainerHighest, effects)
    val badgeContent by animateColorAsState(if (on) colors.onPrimaryContainer else colors.onSurfaceVariant, effects)
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(StrictTags.MASTER)
            .toggleable(on, role = Role.Switch, onValueChange = onChange),
    ) {
        Row(
            Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(56.dp).background(badge, (if (on) MaterialShapes.Cookie12Sided else MaterialShapes.Circle).toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (on) R.drawable.ic_shield_fill else R.drawable.ic_shield),
                    contentDescription = null,
                    tint = badgeContent,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (on) R.string.strict_on_title else R.string.strict_off_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                Text(
                    stringResource(if (on) R.string.strict_on_text else R.string.strict_off_text),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            // The usual track would vanish on the primary card.
            Switch(
                checked = on,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedTrackColor = colors.primaryContainer, checkedThumbColor = colors.onPrimaryContainer),
            )
        }
    }
}

/** The three rules, the app list while blocking, and what does not work for lack of a permission. */
@Composable
fun StrictRuleRows(controls: StrictControls) {
    val strict = controls.strict
    val rows = buildList<@Composable (RowPosition) -> Unit> {
        StrictRule.entries.forEach { rule ->
            val possible = rule != StrictRule.FLIP_PHONE || controls.canFlip
            add { position ->
                SwitchRow(
                    position = position,
                    title = stringResource(rule.title),
                    summary = stringResource(if (possible) rule.summary else R.string.strict_no_sensor),
                    icon = rule.icon,
                    checked = rule in strict.rules,
                    enabled = possible,
                    onCheckedChange = { controls.setRule(rule, it) },
                    modifier = Modifier.testTag(StrictTags.rule(rule)),
                )
            }
            if (rule == StrictRule.BLOCK_APPS && rule in strict.rules) {
                add { position ->
                    LinkRow(
                        position = position,
                        title = stringResource(R.string.strict_choose_apps),
                        value = controls.state.listedApps?.let { pluralStringResource(strict.listType.countText(), it, it) },
                        icon = R.drawable.ic_apps,
                        onClick = { controls.onOpen(StrictAppsDest) },
                        modifier = Modifier.testTag(StrictTags.APPS),
                    )
                }
            }
        }
    }
    RowGroup(rows)
    if (controls.missing.isNotEmpty()) MissingPermissions(controls.missing) { controls.onRequest(listOf(it)) }
}

@Composable
private fun MissingPermissions(missing: List<AppPermission>, onFix: (AppPermission) -> Unit) =
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        missing.forEach { permission ->
            Surface(
                onClick = { onFix(permission) },
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().testTag(StrictTags.missing(permission)),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_warning), contentDescription = null)
                    Text(stringResource(missingText(permission)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
                }
            }
        }
    }

@Composable
private fun PenaltyRow(position: RowPosition, strict: StrictSettings, onChange: ((StrictSettings) -> StrictSettings) -> Unit) =
    BoxRow(position) {
        ChoiceGroup(
            options = StrictPenalty.entries,
            selected = strict.penalty,
            onSelect = { penalty -> onChange { it.copy(penalty = penalty) } },
            modifier = Modifier.testTag(StrictTags.PENALTY),
        ) {
            stringResource(
                when (it) {
                    StrictPenalty.WARN -> R.string.strict_penalty_warn
                    StrictPenalty.PAUSE -> R.string.strict_penalty_pause
                    StrictPenalty.FAIL -> R.string.strict_penalty_fail
                },
            )
        }
        Text(
            stringResource(
                when (strict.penalty) {
                    StrictPenalty.WARN -> R.string.strict_penalty_warn_text
                    StrictPenalty.PAUSE -> R.string.strict_penalty_pause_text
                    StrictPenalty.FAIL -> R.string.strict_penalty_fail_text
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

@Composable
private fun GraceRow(position: RowPosition, strict: StrictSettings, onChange: ((StrictSettings) -> StrictSettings) -> Unit) =
    BoxRow(position) {
        val label = stringResource(R.string.strict_grace)
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.strict_grace_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NumberStepper(
            value = strict.gracePeriodSeconds,
            onValueChange = { seconds -> onChange { it.copy(gracePeriodSeconds = seconds) } },
            range = 5..60,
            step = 5,
            label = label,
            valueText = stringResource(R.string.strict_seconds, strict.gracePeriodSeconds),
            modifier = Modifier.align(Alignment.End).testTag(StrictTags.GRACE),
        )
    }
