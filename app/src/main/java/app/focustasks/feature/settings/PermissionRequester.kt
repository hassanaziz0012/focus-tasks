package app.focustasks.feature.settings

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.PermissionExplainerSheet
import app.focustasks.feature.strict.openOutside

/** Asks for permissions one after the other, each explained first. "Not now" ends the round. */
@Stable
class PermissionRequester internal constructor(queue: List<AppPermission>) {
    internal var queue by mutableStateOf(queue)
        private set
    private var onFinished: () -> Unit = {}

    /**
     * Also explains permissions that are granted; filter them out when that is not wanted. [onFinished] runs when the
     * round is over, whatever the answers were.
     */
    fun request(permissions: List<AppPermission>, onFinished: () -> Unit = {}) {
        this.onFinished = onFinished
        advance(permissions)
    }

    internal fun advance(rest: List<AppPermission>) {
        queue = rest
        if (rest.isNotEmpty()) return
        val done = onFinished
        onFinished = {}
        done()
    }

    internal companion object {
        val Saver: Saver<PermissionRequester, Any> = Saver(
            save = { requester -> ArrayList(requester.queue.map { it.name }) },
            restore = { saved -> PermissionRequester((saved as List<*>).map { AppPermission.valueOf(it as String) }) },
        )
    }
}

@Composable
fun rememberPermissionRequester(): PermissionRequester {
    val context = LocalContext.current
    val guard = LocalAppContainer.current.strictModule.guard
    val requester = rememberSaveable(saver = PermissionRequester.Saver) { PermissionRequester(emptyList()) }
    val current = requester.queue.firstOrNull()
    var askedAt by remember { mutableLongStateOf(0) }

    fun finished() {
        val asked = requester.queue.firstOrNull() ?: return
        requester.advance(if (asked.isGranted(context)) requester.queue.drop(1).filterNot { it.isGranted(context) } else emptyList())
    }

    val settings = rememberLauncherForActivityResult(StartActivityForResult()) { finished() }

    fun openSettings(permission: AppPermission) {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        val page = if (permission == AppPermission.BATTERY_UNRESTRICTED && permission.isGranted(context)) {
            // The usual page only asks to allow it; this list can take it back.
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        } else {
            permission.settingsIntent(context)
        }
        for (intent in listOf(page, details)) {
            // Some devices lack the page: then try the next one.
            if (guard.openOutside { settings.launch(intent) }) return
        }
        requester.advance(emptyList())
    }

    val runtime = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        // Android answers at once, without a dialog, after the user refused twice. Then only the settings help.
        val silent = SystemClock.elapsedRealtime() - askedAt < SILENT_MILLIS
        if (!granted && silent) requester.queue.firstOrNull()?.let(::openSettings) else finished()
    }

    if (current != null) {
        val info = current.info
        var opened by remember(current) { mutableStateOf(false) }
        if (!opened) {
            PermissionExplainerSheet(
                icon = info.icon,
                title = stringResource(info.title),
                why = stringResource(info.why),
                ifDenied = stringResource(info.ifDenied) +
                    if (current.mayBeRestricted) "\n\n" + stringResource(R.string.permission_restricted_hint) else "",
                continueLabel = stringResource(if (current.runtimePermission == null) R.string.permission_open_settings else R.string.action_continue),
                onContinue = {
                    opened = true
                    val permission = current.runtimePermission
                    if (permission == null || current.isGranted(context)) {
                        openSettings(current)
                    } else {
                        askedAt = SystemClock.elapsedRealtime()
                        runtime.launch(permission)
                    }
                },
                onDismiss = { requester.advance(emptyList()) },
            )
        }
    }
    return requester
}

/** The permissions among [permissions] that are missing. Looks again whenever the user returns to the screen. */
@Composable
fun rememberMissingPermissions(permissions: List<AppPermission>): List<AppPermission> {
    val context = LocalContext.current
    var looks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        looks++
        onPauseOrDispose {}
    }
    return remember(looks, permissions) { permissions.filterNot { it.isGranted(context) } }
}

private const val SILENT_MILLIS = 400
