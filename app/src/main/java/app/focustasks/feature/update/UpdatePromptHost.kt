package app.focustasks.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.UpdatesDest
import app.focustasks.core.ui.LocalAppContainer

/** Sits above every screen: checks at launch and shows the "new version" dialog when there is one. */
@Composable
fun UpdatePromptHost(navigator: Navigator) {
    val updater = LocalAppContainer.current.updateModule.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val prompt by updater.prompt.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { updater.checkOnLaunch() }

    if (prompt && state.release != null) {
        UpdateDialog(
            state = state,
            callbacks = UpdateCallbacks(
                download = {
                    updater.startDownload()
                    navigator.navigate(UpdatesDest)
                },
                install = {
                    updater.install()
                    navigator.navigate(UpdatesDest)
                },
                later = updater::later,
                skip = updater::skip,
            ),
        )
    }
}

/** The changelog and the choice: download now, later, or never for this version. */
@Composable
fun UpdateDialog(state: UpdateState, callbacks: UpdateCallbacks) {
    val release = state.release ?: return
    val ready = state.stage == UpdateStage.READY
    AlertDialog(
        onDismissRequest = callbacks.later,
        modifier = Modifier.testTag(UpdateTags.PROMPT),
        icon = { Icon(painterResource(R.drawable.ic_system_update), contentDescription = null) },
        title = { Text(stringResource(R.string.updates_available, release.version)) },
        text = {
            MarkdownText(
                release.notes,
                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).testTag(UpdateTags.CHANGELOG),
            )
        },
        confirmButton = {
            Button(
                onClick = if (ready) callbacks.install else callbacks.download,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.testTag(if (ready) UpdateTags.INSTALL else UpdateTags.DOWNLOAD),
            ) { Text(stringResource(if (ready) R.string.updates_install else R.string.updates_download)) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = callbacks.skip, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(UpdateTags.SKIP)) {
                    Text(stringResource(R.string.updates_skip))
                }
                TextButton(onClick = callbacks.later, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(UpdateTags.LATER)) {
                    Text(stringResource(R.string.updates_later))
                }
            }
        },
    )
}
