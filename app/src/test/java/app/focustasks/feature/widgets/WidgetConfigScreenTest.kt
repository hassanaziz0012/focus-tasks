package app.focustasks.feature.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focustasks.core.appContainer
import app.focustasks.data.db.ProjectEntity
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.feature.reports.awaitTag
import app.focustasks.testing.ScreenTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetConfigScreenTest : ScreenTest() {
    private val projects = listOf(ProjectEntity(id = 5, name = "Client work", color = 0, icon = "work", createdAt = 0))

    @Test
    fun todayOrAProjectCanBeChosen() {
        val picked = mutableListOf<String>()
        show { WidgetConfigScreen(projects) { picked += it } }
        compose.onNodeWithTag(WidgetConfigTags.choice(DefaultScope)).performClick()
        compose.onNodeWithTag(WidgetConfigTags.choice(TaskScope.Project(5).key)).performClick()
        assertEquals(listOf(DefaultScope, "project:5"), picked)
    }

    @Test
    fun theRealScreenListsTheProjectsInTheApp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val garden = runBlocking { context.appContainer.projects.createProject("Garden", 0) }
        val intent = Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 7)
        ActivityScenario.launch<WidgetConfigActivity>(intent).use {
            compose.awaitTag(WidgetConfigTags.choice(TaskScope.Project(garden).key))
            compose.awaitTag(WidgetConfigTags.choice(TaskScope.Project(ProjectEntity.INBOX_ID).key))
            compose.awaitTag(WidgetConfigTags.choice(DefaultScope))
        }
    }
}
