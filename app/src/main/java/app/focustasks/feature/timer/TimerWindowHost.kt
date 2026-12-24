package app.focustasks.feature.timer

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.domain.timer.TimerState
import app.focustasks.feature.timer.engine.TimerAction
import app.focustasks.feature.timer.engine.TimerActionReceiver

/** What the timer does to the whole window: keeps the screen on, and becomes a small window when the app is left. */
@Composable
fun TimerWindowHost(content: @Composable () -> Unit) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val timer by container.focusController.state.collectAsStateWithLifecycle()

    val view = LocalView.current
    val keepOn = settings.timer.keepScreenOn && timer.isActive
    DisposableEffect(view, keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    val small = rememberPictureInPicture(timer, wanted = settings.timer.pictureInPicture && timer.isActive)
    Box(Modifier.fillMaxSize()) {
        // Stays composed below, so nothing is lost when the window grows again.
        content()
        if (small) PictureInPictureTimer(timer)
    }
}

/** Returns whether the app is a small window right now. */
@Composable
private fun rememberPictureInPicture(timer: TimerState, wanted: Boolean): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    val supported = remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    if (!supported) return false
    var small by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    val params = remember(timer.status, timer.phase, wanted) { pictureInPictureParams(activity, timer, autoEnter = wanted) }
    val latest by rememberUpdatedState(params.takeIf { wanted })

    LaunchedEffect(params) { runCatchingPip { activity.setPictureInPictureParams(params) } }
    DisposableEffect(activity) {
        val onMode = Consumer<PictureInPictureModeChangedInfo> { small = it.isInPictureInPictureMode }
        // From Android 12 the system does this itself, also for the back-to-home gesture.
        val onLeave = Runnable {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) latest?.let { runCatchingPip { activity.enterPictureInPictureMode(it) } }
        }
        activity.addOnPictureInPictureModeChangedListener(onMode)
        activity.addOnUserLeaveHintListener(onLeave)
        onDispose {
            activity.removeOnPictureInPictureModeChangedListener(onMode)
            activity.removeOnUserLeaveHintListener(onLeave)
        }
    }
    return small
}

/** The user can forbid picture-in-picture per app, which shows as an exception. */
private fun runCatchingPip(block: () -> Unit) {
    try {
        block()
    } catch (e: IllegalStateException) {
        Log.w("FocusTimer", "No picture-in-picture", e)
    }
}

internal fun pictureInPictureParams(context: Context, timer: TimerState, autoEnter: Boolean): PictureInPictureParams {
    fun action(icon: Int, label: Int, action: TimerAction): RemoteAction {
        val text = context.getString(label)
        val intent: PendingIntent = TimerActionReceiver.pendingIntent(context, action)
        return RemoteAction(Icon.createWithResource(context, icon), text, text, intent)
    }
    val actions = buildList {
        when {
            timer.isRunning -> add(action(R.drawable.ic_pause_fill, R.string.timer_pause, TimerAction.PAUSE))
            timer.isPaused -> add(action(R.drawable.ic_play_arrow_fill, R.string.timer_resume, TimerAction.RESUME))
            timer.isFocus -> add(action(R.drawable.ic_play_arrow_fill, R.string.timer_start_focus, TimerAction.START_NEXT))
            else -> add(action(R.drawable.ic_play_arrow_fill, R.string.timer_start_break, TimerAction.START_NEXT))
        }
        if (!timer.isFocus) add(action(R.drawable.ic_skip_next_fill, R.string.timer_skip_break, TimerAction.SKIP))
    }
    return PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .setActions(actions)
        .apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setAutoEnterEnabled(autoEnter)
                setSeamlessResizeEnabled(false)
            }
        }
        .build()
}

@Composable
fun PictureInPictureTimer(timer: TimerState) {
    val colors = phaseColors(timer.phase)
    val reading = timer.reading(rememberNow(timer))
    Surface(Modifier.fillMaxSize().testTag(TimerTags.PIP), color = colors.container, contentColor = colors.onContainer) {
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val width = maxWidth
            val height = maxHeight
            val labelSize = with(LocalDensity.current) { (height * 0.13f).toSp() }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(timer.headline), style = MaterialTheme.typography.titleMedium.copy(fontSize = labelSize, lineHeight = labelSize), maxLines = 1)
                if (timer.isActive) Digits(reading.text, colors.onContainer, width = width * 0.8f, maxHeight = height * 0.55f)
            }
        }
    }
}
