package app.focustasks.e2e

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import app.focustasks.core.nav.AppearanceDest
import app.focustasks.core.nav.GeneralSettingsDest
import app.focustasks.data.repo.NewTask
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.data.settings.ThemeMode
import app.focustasks.feature.settings.SettingsTags
import app.focustasks.feature.widgets.TasksWidgetReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetsSettingsE2eTest : E2eTest() {
    private var taskId = 0L

    override suspend fun prepare() {
        taskId = container.tasks.create(NewTask("Water the plants", dueDate = container.time.today()))
    }

    @Test
    fun appearanceAndGeneralChoicesStick() {
        openFromMore(AppearanceDest)
        waitForTag("back")
        compose.onNodeWithText("Dark").performClick()
        compose.waitUntil(15_000) { container.settings.settings.value.appearance.themeMode == ThemeMode.DARK }

        compose.onNodeWithTag("back").performClick()
        openFromMore(GeneralSettingsDest)
        waitForTag(SettingsTags.feature(OptionalFeature.FOREST.name))
        compose.onNodeWithTag(SettingsTags.feature(OptionalFeature.FOREST.name)).performScrollTo().performClick()
        compose.waitUntil(15_000) { OptionalFeature.FOREST in container.settings.settings.value.general.hiddenFeatures }
    }

    /** Binds a real widget, as a launcher would, and ticks the task in it. */
    @Test
    fun taskWidgetShowsAndCompletesATask() {
        shell("appwidget grantbind --package ${context.packageName} --user 0")
        val manager = AppWidgetManager.getInstance(context)
        val host = AppWidgetHost(context, 1)
        val id = host.allocateAppWidgetId()
        try {
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, TasksWidgetReceiver::class.java)))
            lateinit var view: AppWidgetHostView
            compose.activityRule.scenario.onActivity { activity ->
                host.startListening()
                view = host.createView(activity, id, manager.getAppWidgetInfo(id))
                activity.addContentView(view, ViewGroup.LayoutParams(900, 900))
            }
            runBlocking { container.widgetsModule.refreshNow() }

            waitForView(view) { it is TextView && it.text.toString() == "Water the plants" }
            // Before Android 12 widgets cannot hold a real checkbox, so Glance draws one.
            val drawn = context.resources.getIdentifier("checkBoxIcon", "id", context.packageName)
            var box = waitForView(view) { it is CompoundButton || it.id == drawn }
            while (!box.hasOnClickListeners()) box = box.parent as View
            InstrumentationRegistry.getInstrumentation().runOnMainSync { box.performClick() }
            compose.waitUntil(20_000) { runBlocking { container.tasks.getTask(taskId)?.task?.isCompleted == true } }
        } finally {
            host.stopListening()
            host.deleteAppWidgetId(id)
        }
    }

    private fun waitForView(root: View, matches: (View) -> Boolean): View {
        var found: View? = null
        compose.waitUntil(30_000) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { found = root.find(matches) }
            found != null
        }
        return found!!
    }

    private fun View.find(matches: (View) -> Boolean): View? = when {
        matches(this) -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).find(matches) }
        else -> null
    }

    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
