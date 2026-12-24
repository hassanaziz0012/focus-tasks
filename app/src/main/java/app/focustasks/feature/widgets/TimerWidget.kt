package app.focustasks.feature.widgets

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.FilledButton
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.focustasks.R
import app.focustasks.core.TimeStamp
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.ui.formatCountdown
import app.focustasks.core.ui.formatElapsed
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import kotlinx.coroutines.flow.first

/** Remaining time with start and pause. A Chronometer counts, so nothing redraws while it runs. */
class TimerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val data = WidgetData(container)
        val initial = data.timer().first()
        provideContent {
            val revision by container.widgetsModule.revision.collectAsState()
            val state by remember(revision) { data.timer() }.collectAsState(initial)
            val settings by container.settings.settings.collectAsState()
            WidgetTheme(settings.appearance) { TimerWidgetContent(state, container.time.stamp()) }
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val TALL = DpSize(250.dp, 180.dp)
    }
}

class TimerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimerWidget()
}

@Composable
fun TimerWidgetContent(state: TimerWidgetState, now: TimeStamp) {
    val context = LocalContext.current
    val timer = state.timer
    val size = LocalSize.current
    val tall = size.height >= TimerWidget.TALL.height
    val countUp = timer.mode == TimerMode.COUNT_UP && timer.isFocus
    val phase = context.getString(
        when {
            timer.isPaused -> R.string.widget_paused
            countUp -> R.string.widget_stopwatch
            timer.phase == TimerPhase.FOCUS -> R.string.widget_focus
            timer.phase == TimerPhase.SHORT_BREAK -> R.string.widget_short_break
            else -> R.string.widget_long_break
        },
    )
    val label = if (!tall && size.width >= TimerWidget.WIDE.width && state.taskTitle != null) "$phase · ${state.taskTitle}" else phase
    val timeSize = if (tall) 48 else 32
    Column(
        GlanceModifier.widgetCard(padding = if (tall) 8 else 4).clickable(actionStartActivity(DeepLink.Timer.intent(context))),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium))
        if (timer.isRunning) {
            val base = SystemClock.elapsedRealtime() + if (countUp) -timer.elapsedMillis(now) else timer.remainingMillis(now)
            // Without a height the embedded view takes all the space and pushes the button out.
            AndroidRemoteViews(
                chronometer(context, base, countDown = !countUp, timeSize),
                GlanceModifier.fillMaxWidth().height((timeSize * 1.25f * context.resources.configuration.fontScale).dp),
            )
        } else {
            val text = when {
                countUp -> formatElapsed(timer.elapsedMillis(now))
                timer.isPaused -> formatCountdown(timer.remainingMillis(now))
                else -> formatCountdown(state.idleMillis)
            }
            Text(
                text,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = timeSize.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
            )
        }
        if (tall) {
            Text(
                state.taskTitle ?: context.getString(R.string.widget_no_task),
                maxLines = 1,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
            )
        }
        if (tall) Spacer(GlanceModifier.height(8.dp))
        val actionLabel = context.getString(
            when {
                timer.isRunning -> R.string.widget_pause
                timer.isPaused -> R.string.widget_resume
                else -> R.string.widget_start
            },
        )
        val icon = ImageProvider(if (timer.isRunning) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill)
        val action = when {
            timer.isRunning -> actionRunCallback<PauseTimerAction>()
            timer.isPaused -> actionRunCallback<ResumeTimerAction>()
            else -> actionRunCallback<StartTimerAction>()
        }
        if (tall) {
            FilledButton(text = actionLabel, icon = icon, onClick = action)
        } else {
            // A short widget has no room for a labelled button.
            CircleIconButton(
                imageProvider = icon,
                contentDescription = actionLabel,
                onClick = action,
                backgroundColor = GlanceTheme.colors.primary,
                contentColor = GlanceTheme.colors.onPrimary,
                modifier = GlanceModifier.size(36.dp),
            )
        }
    }
}

@Composable
private fun chronometer(context: Context, base: Long, countDown: Boolean, sizeSp: Int): RemoteViews {
    val color = GlanceTheme.colors.onSurface
    val light = color.getColor(context.withNightMode(false)).toArgb()
    val dark = color.getColor(context.withNightMode(true)).toArgb()
    val current = color.getColor(context).toArgb()
    return RemoteViews(context.packageName, R.layout.widget_chronometer).apply {
        val view = R.id.widget_chronometer
        setChronometer(view, base, null, true)
        setChronometerCountDown(view, countDown)
        setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColorInt(view, "setTextColor", light, dark) else setTextColor(view, current)
    }
}
