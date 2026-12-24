package app.focustasks.feature.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.focustasks.R
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.ui.formatDuration
import app.focustasks.data.db.GoalMetric
import kotlinx.coroutines.flow.first

/** Focus time today and this month, and progress towards the daily goal. */
class StatsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val data = WidgetData(container)
        val initial = data.stats().first()
        provideContent {
            val revision by container.widgetsModule.revision.collectAsState()
            val state by remember(revision) { data.stats() }.collectAsState(initial)
            val settings by container.settings.settings.collectAsState()
            WidgetTheme(settings.appearance) { StatsWidgetContent(state) }
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val TALL = DpSize(250.dp, 180.dp)
    }
}

class StatsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatsWidget()
}

@Composable
fun StatsWidgetContent(state: StatsWidgetState) {
    val context = LocalContext.current
    val size = LocalSize.current
    val tall = size.height >= StatsWidget.TALL.height
    val wide = size.width >= StatsWidget.WIDE.width
    val muted = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)
    Column(
        GlanceModifier.widgetCard(padding = if (tall) 16 else 10).clickable(actionStartActivity(DeepLink.Reports.intent(context))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            context.getString(R.string.widget_focused_today),
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
        )
        Text(
            formatDuration(context, state.todayMillis),
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (tall) 36.sp else if (wide) 28.sp else 18.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        val goalLine = state.goal?.let { goal ->
            val text = when (goal.metric) {
                GoalMetric.FOCUS_MINUTES -> R.string.widget_goal_minutes
                GoalMetric.POMODOROS -> R.string.widget_goal_pomodoros
                GoalMetric.TASKS -> R.string.widget_goal_tasks
            }
            if (goal.done >= goal.target) context.getString(R.string.widget_goal_met) else context.getString(text, goal.done, goal.target)
        }
        val count = if (state.todayMillis == 0L && state.monthMillis == 0L) {
            context.getString(R.string.widget_no_focus)
        } else {
            context.resources.getQuantityString(R.plurals.widget_pomodoros, state.todayPomodoros, state.todayPomodoros)
        }
        // Short widgets put the goal next to the count, tall ones under the bar. Small ones have the bar only.
        Text(if (wide && !tall && goalLine != null) "$count · $goalLine" else count, maxLines = 2, style = muted)
        state.goal?.let { goal ->
            Spacer(GlanceModifier.height(if (tall) 12.dp else 4.dp))
            LinearProgressIndicator(
                progress = goal.fraction,
                modifier = GlanceModifier.fillMaxWidth().height(8.dp).cornerRadius(4.dp),
                color = GlanceTheme.colors.primary,
                backgroundColor = GlanceTheme.colors.secondaryContainer,
            )
            if (tall && goalLine != null) Text(goalLine, maxLines = 1, style = muted, modifier = GlanceModifier.padding(top = 2.dp))
        }
        if (wide && (tall || state.goal == null)) {
            Spacer(GlanceModifier.height(if (tall) 12.dp else 4.dp))
            Text(
                context.getString(R.string.widget_this_month, formatDuration(context, state.monthMillis)),
                maxLines = 1,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
        }
    }
}
