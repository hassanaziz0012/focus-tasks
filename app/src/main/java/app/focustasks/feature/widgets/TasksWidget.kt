package app.focustasks.feature.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.CheckboxDefaults
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.focustasks.R
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.ui.formatDay
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import kotlinx.coroutines.flow.first

/** Which list a task widget shows: a `TaskScope.key`. */
internal val ScopeKey = stringPreferencesKey("scope")
internal val DefaultScope = TaskScope.Smart(SmartList.TODAY).key

/** Today or one project as a checklist. */
class TasksWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val data = WidgetData(container)
        val stored = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[ScopeKey] ?: DefaultScope
        val initial = data.tasks(stored).first()
        provideContent {
            val scope = currentState<Preferences>()[ScopeKey] ?: DefaultScope
            val revision by container.widgetsModule.revision.collectAsState()
            val state by remember(scope, revision) { data.tasks(scope) }.collectAsState(initial)
            val settings by container.settings.settings.collectAsState()
            WidgetTheme(settings.appearance) { TasksWidgetContent(state) }
        }
    }

    companion object {
        val SMALL = DpSize(180.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 180.dp)
        val LARGE = DpSize(320.dp, 300.dp)
    }
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}

/** [scrollable] is false only in screenshot tests, where no launcher fills a scrolling list. */
@Composable
fun TasksWidgetContent(state: TasksWidgetState, scrollable: Boolean = true) {
    val context = LocalContext.current
    val wide = LocalSize.current.width >= TasksWidget.MEDIUM.width
    val title = state.projectName ?: context.getString(R.string.day_today)
    val open = actionStartActivity(DeepLink.TaskList(state.scope.key).intent(context))
    Column(GlanceModifier.widgetCard(padding = 8)) {
        Row(GlanceModifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight().clickable(open)) {
                Text(
                    title,
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold),
                )
                if (!state.missing && state.total > 0) {
                    Text(
                        context.resources.getQuantityString(R.plurals.widget_tasks_left, state.total, state.total),
                        maxLines = 1,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                    )
                }
            }
            if (!state.missing) {
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_add),
                    contentDescription = context.getString(R.string.widget_add_task),
                    onClick = actionStartActivity(DeepLink.QuickAdd(state.scope.key).intent(context)),
                    backgroundColor = GlanceTheme.colors.primary,
                    contentColor = GlanceTheme.colors.onPrimary,
                )
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        if (state.tasks.isEmpty()) {
            Column(
                GlanceModifier.fillMaxSize().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    context.getString(
                        when {
                            state.missing -> R.string.widget_project_missing
                            state.projectName == null -> R.string.widget_empty_today
                            else -> R.string.widget_empty_project
                        },
                    ),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center),
                )
            }
        } else if (!scrollable) {
            // A Column takes at most ten children.
            Column(GlanceModifier.fillMaxSize()) { state.tasks.take(10).forEach { TaskRow(context, state, it, wide) } }
        } else {
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(state.tasks, itemId = { it.id }) { task -> TaskRow(context, state, task, wide) }
            }
        }
    }
}

@Composable
private fun TaskRow(context: Context, state: TasksWidgetState, task: WidgetTask, wide: Boolean) {
    // Lazy items cannot be spaced by the list, so each row brings its own gap.
    Column(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            GlanceModifier.fillMaxWidth()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(16.dp)
                .padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CheckBox(
                checked = false,
                modifier = GlanceModifier.semantics { contentDescription = context.getString(R.string.widget_complete, task.title) },
                onCheckedChange = actionRunCallback<CompleteTaskAction>(actionParametersOf(TaskIdKey to task.id)),
                colors = CheckboxDefaults.colors(
                    checkedColor = dayNight(context, GlanceTheme.colors.primary),
                    uncheckedColor = dayNight(context, priorityProvider(task.priority)),
                ),
            )
            Column(
                GlanceModifier.defaultWeight()
                    .padding(vertical = 6.dp)
                    .clickable(actionStartActivity(DeepLink.Task(task.id).intent(context))),
            ) {
                Text(task.title, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp))
                // Words, not only colour: high priority and lateness are spelled out.
                val details = listOfNotNull(
                    if (task.priority == Priority.HIGH) context.getString(R.string.widget_priority_high) else null,
                    when {
                        task.overdue -> context.getString(R.string.widget_overdue, formatDay(context, task.dueDate!!, state.today))
                        state.projectName != null && task.dueDate != null -> formatDay(context, task.dueDate, state.today)
                        else -> null
                    },
                    if (state.projectName == null) task.projectName else null,
                ).joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(
                        details,
                        maxLines = 1,
                        style = TextStyle(
                            color = if (task.overdue) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp,
                        ),
                    )
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(4.dp))
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_play_arrow_fill),
                    contentDescription = context.getString(R.string.widget_focus_on, task.title),
                    onClick = actionRunCallback<FocusTaskAction>(actionParametersOf(TaskIdKey to task.id)),
                    backgroundColor = null,
                    contentColor = GlanceTheme.colors.primary,
                )
            }
        }
    }
}

@Composable
private fun priorityProvider(priority: Priority): ColorProvider = when (priority) {
    Priority.NONE -> GlanceTheme.colors.outline
    Priority.LOW -> GlanceTheme.colors.primary
    Priority.MEDIUM -> GlanceTheme.colors.tertiary
    Priority.HIGH -> GlanceTheme.colors.error
}

/** Checkboxes do not take resource colours, only a fixed pair for light and dark. */
private fun dayNight(context: Context, color: ColorProvider): ColorProvider = ColorProvider(
    day = color.getColor(context.withNightMode(false)),
    night = color.getColor(context.withNightMode(true)),
)
