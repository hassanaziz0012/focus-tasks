package app.focustasks.feature.widgets

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.focustasks.data.db.ProjectEntity
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.testing.ScreenTest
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
}
