package app.focustasks.feature.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.PermissionExplainerSheet
import kotlinx.coroutines.launch

/** Installed version, manual check, changelog, download and install. */
@Composable
fun UpdatesRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val updater = container.updateModule.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var askedSettings by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        updater.hidePrompt()
        updater.restore()
    }
    LifecycleResumeEffect(Unit) {
        askedSettings = false
        updater.onResume()
        onPauseOrDispose {}
    }

    UpdatesScreen(
        state = state,
        autoCheck = settings.update.autoCheck,
        callbacks = UpdateCallbacks(
            check = { scope.launch { updater.check(manual = true) } },
            download = { updater.startDownload() },
            cancel = updater::cancelDownload,
            install = { updater.install() },
            later = {
                updater.later()
                navigator.back()
            },
            skip = {
                updater.skip()
                navigator.back()
            },
            setAutoCheck = { enabled ->
                container.appScope.launch {
                    container.settings.update { it.copy(update = it.update.copy(autoCheck = enabled)) }
                    UpdateWorker.schedule(container.context, enabled)
                }
            },
        ),
        onBack = navigator::back,
    )

    if (state.stage == UpdateStage.NEEDS_PERMISSION && !askedSettings) {
        PermissionExplainerSheet(
            icon = R.drawable.ic_install_mobile,
            title = stringResource(R.string.updates_permission_title),
            why = stringResource(R.string.updates_permission_why),
            ifDenied = stringResource(R.string.updates_permission_denied),
            onContinue = {
                askedSettings = true
                container.strictModule.guard.excuseLeaving()
                val page = AppPermission.INSTALL_UPDATES.settingsIntent(context)
                try {
                    context.startActivity(page)
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }
            },
            onDismiss = updater::dismissPermission,
        )
    }
}
