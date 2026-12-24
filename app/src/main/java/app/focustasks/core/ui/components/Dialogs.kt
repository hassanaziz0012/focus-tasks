@file:OptIn(ExperimentalMaterial3Api::class)

package app.focustasks.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.focustasks.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Asks before something is lost. [confirmLabel] is the verb ("Delete"), never "OK". */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = stringResource(R.string.action_cancel),
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag(CommonTags.CONFIRM),
            ) { Text(confirmLabel) }
        },
        dismissButton = { DismissButton(dismissLabel, onDismiss) },
    )
}

@Composable
private fun ConfirmButton(onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.testTag(CommonTags.CONFIRM),
    ) { Text(stringResource(R.string.action_done)) }
}

@Composable
private fun DismissButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(CommonTags.DISMISS)) { Text(label) }
}

/** [onClear] adds a button that removes the date. */
@Composable
fun AppDatePickerDialog(
    initial: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
) {
    // The picker works in UTC days whatever the device's zone is.
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            ConfirmButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()) }
                },
            )
        },
        dismissButton = {
            // The dialog stacks what it gets here, so the two buttons need a row of their own.
            Row {
                if (onClear != null) {
                    TextButton(onClick = onClear, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_clear)) }
                }
                DismissButton(stringResource(R.string.action_cancel), onDismiss)
            }
        },
    ) { DatePicker(state) }
}

/** Picks a time as minutes after midnight, in the device's 12 or 24 hour format. */
@Composable
fun AppTimePickerDialog(
    title: String,
    initialMinuteOfDay: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initialMinuteOfDay / 60,
        initialMinute = initialMinuteOfDay % 60,
        is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current),
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.labelLarge) },
        confirmButton = { ConfirmButton({ onPick(state.hour * 60 + state.minute) }) },
        dismissButton = { DismissButton(stringResource(R.string.action_cancel), onDismiss) },
    ) { TimePicker(state) }
}

/** Picks a number of minutes: presets for the common values, a stepper for the rest. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DurationPickerDialog(
    title: String,
    initialMinutes: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    range: IntRange = 1..240,
    presets: List<Int> = listOf(5, 10, 15, 25, 30, 45, 50, 60, 90),
) {
    var minutes by rememberSaveable { mutableIntStateOf(initialMinutes.coerceIn(range)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NumberStepper(
                    value = minutes,
                    onValueChange = { minutes = it },
                    range = range,
                    label = title,
                    valueText = stringResource(R.string.duration_minutes, minutes),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.filter { it in range }.forEach { preset ->
                        FilterChip(
                            selected = preset == minutes,
                            onClick = { minutes = preset },
                            label = { Text(stringResource(R.string.duration_minutes, preset)) },
                        )
                    }
                }
            }
        },
        confirmButton = { ConfirmButton({ onPick(minutes) }) },
        dismissButton = { DismissButton(stringResource(R.string.action_cancel), onDismiss) },
    )
}

/**
 * Our own explanation, shown before Android's prompt or settings page. Say what the feature needs, and in
 * [ifDenied] what still works without it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PermissionExplainerSheet(
    @DrawableRes icon: Int,
    title: String,
    why: String,
    ifDenied: String,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
    continueLabel: String = stringResource(R.string.action_continue),
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        PermissionExplainer(icon, title, why, ifDenied, onContinue, onDismiss, continueLabel)
    }
}

/** The sheet's content, without the sheet, for full-screen explanations and screenshots. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PermissionExplainer(
    @DrawableRes icon: Int,
    title: String,
    why: String,
    ifDenied: String,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
    continueLabel: String = stringResource(R.string.action_continue),
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(80.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie6Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
            )
        }
        Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.semantics { heading() })
        Text(why, style = MaterialTheme.typography.bodyLarge)
        Text(ifDenied, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            onClick = onContinue,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().testTag(CommonTags.CONFIRM),
        ) { Text(continueLabel) }
        TextButton(
            onClick = onDismiss,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().testTag(CommonTags.DISMISS),
        ) { Text(stringResource(R.string.action_not_now)) }
    }
}
