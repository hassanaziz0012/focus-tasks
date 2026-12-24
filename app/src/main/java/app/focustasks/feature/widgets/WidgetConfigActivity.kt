package app.focustasks.feature.widgets

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.focustasks.R
import app.focustasks.core.appContainer
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.theme.FocusTasksTheme
import app.focustasks.data.db.ProjectEntity
import app.focustasks.domain.tasks.TaskScope
import kotlinx.coroutines.launch

object WidgetConfigTags {
    fun choice(scope: String) = "widget_scope_$scope"
}

/** Chooses what a task widget shows, when it is added or reconfigured. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        // Leaving without a choice does not add the widget.
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val container = appContainer
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val projects by remember { container.projects.observeProjects() }.collectAsStateWithLifecycle(emptyList())
            FocusTasksTheme(settings.appearance) {
                WidgetConfigScreen(projects) { scope ->
                    lifecycleScope.launch {
                        val id = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(widgetId)
                        updateAppWidgetState(this@WidgetConfigActivity, id) { it[ScopeKey] = scope }
                        TasksWidget().update(this@WidgetConfigActivity, id)
                        setResult(RESULT_OK, result)
                        finish()
                    }
                }
            }
        }
    }
}

@Composable
fun WidgetConfigScreen(projects: List<ProjectEntity>, onPick: (String) -> Unit) {
    AppScaffold(title = stringResource(R.string.widget_config_title)) { padding ->
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .fillMaxWidth()
                .wrapContentWidth()
                .widthIn(max = ContentMaxWidth)
                .padding(bottom = 24.dp),
        ) {
            val today: @Composable (RowPosition) -> Unit = { position ->
                LinkRow(
                    position = position,
                    title = stringResource(R.string.day_today),
                    summary = stringResource(R.string.widget_config_today),
                    icon = R.drawable.ic_today,
                    onClick = { onPick(DefaultScope) },
                    modifier = Modifier.testTag(WidgetConfigTags.choice(DefaultScope)),
                )
            }
            val rows = projects.map<ProjectEntity, @Composable (RowPosition) -> Unit> { project ->
                { position ->
                    val scope = TaskScope.Project(project.id).key
                    LinkRow(
                        position = position,
                        title = project.name,
                        icon = AppIcon.entries.firstOrNull { it.key == project.icon }?.drawable ?: R.drawable.ic_folder,
                        onClick = { onPick(scope) },
                        modifier = Modifier.testTag(WidgetConfigTags.choice(scope)),
                    )
                }
            }
            RowGroup(listOf(today) + rows)
        }
    }
}
