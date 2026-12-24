package app.focustasks.feature.widgets

import android.app.Application
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.TimeStamp
import app.focustasks.core.nav.DeepLink
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.settings.AppearanceSettings
import app.focustasks.data.settings.ThemeScheme
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Turns each widget into real views, at its sizes, in light and dark. */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@RunWith(AndroidJUnit4::class)
class WidgetScreenshotTest {
    private val day = LocalDate.of(2026, 1, 14)
    private val scope = TaskScope.Smart(SmartList.TODAY)
    private val tasks = listOf(
        WidgetTask(1, "Do the laundry", Priority.NONE, "Home", day.minusDays(1), overdue = true),
        WidgetTask(2, "Write the quarterly report", Priority.HIGH, "Client work", day, overdue = false),
        WidgetTask(3, "Call the dentist", Priority.LOW, "Tasks", day, overdue = false),
        WidgetTask(4, "Read chapter 4", Priority.MEDIUM, "Studio", day, overdue = false),
    )

    @Test
    fun tasksWidget() = render(
        "widgets_tasks",
        listOf(TasksWidget.SMALL, TasksWidget.MEDIUM, TasksWidget.LARGE),
    ) { TasksWidgetContent(TasksWidgetState(scope, null, day, tasks, tasks.size), scrollable = false) }

    @Test
    fun theAddButtonAndTheTitleOpenTheApp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val views = runBlocking {
                    GlanceRemoteViews().compose(activity, TasksWidget.MEDIUM) {
                        TasksWidgetContent(TasksWidgetState(scope, null, day, emptyList(), 0))
                    }.remoteViews
                }
                val frame = FrameLayout(activity)
                frame.addView(views.apply(activity, frame))
                activity.setContentView(frame)
                shadowOf(activity.mainLooper).idle()

                val found = arrayListOf<View>()
                frame.findViewsWithText(found, "Add a task", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                var target: View = found.single()
                while (!target.hasOnClickListeners()) target = target.parent as View
                target.performClick()
                shadowOf(activity.mainLooper).idle()
                assertEquals(DeepLink.QuickAdd(scope.key), DeepLink.from(shadowOf(context).nextStartedActivity))
            }
        }
    }

    /** Android 12 brought real checkboxes to widgets; Glance draws them on older versions. */
    @Test
    @Config(sdk = [29, 36])
    fun theCheckboxSaysWhatItCompletes() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val views = runBlocking {
                    GlanceRemoteViews().compose(activity, TasksWidget.MEDIUM) {
                        TasksWidgetContent(TasksWidgetState(scope, null, day, tasks.take(1), 1), scrollable = false)
                    }.remoteViews
                }
                val frame = FrameLayout(activity)
                frame.addView(views.apply(activity, frame))
                val found = arrayListOf<View>()
                frame.findViewsWithText(found, "Complete Do the laundry", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                assertEquals(1, found.size)
                // The real checkbox sits inside what has the name; the drawn one is it.
                val named = found.single()
                assertTrue(named.hasOnClickListeners() || (named as ViewGroup).getChildAt(0) is CompoundButton)
            }
        }
    }

    @Test
    fun emptyTasksWidget() = render("widgets_tasks_empty", listOf(TasksWidget.MEDIUM)) {
        TasksWidgetContent(TasksWidgetState(scope, null, day, emptyList(), 0))
    }

    @Test
    fun timerWidget() {
        val idle = TimerWidgetState(TimerState(), "Write the quarterly report", 25 * 60_000)
        val paused = idle.copy(
            timer = TimerState(status = TimerStatus.PAUSED, targetMillis = 25 * 60_000, accumulatedMillis = 7 * 60_000),
        )
        val running = idle.copy(
            timer = TimerState(
                status = TimerStatus.RUNNING,
                targetMillis = 25 * 60_000,
                segmentStartWall = 0,
                segmentStartElapsed = 0,
            ),
        )
        val sizes = listOf(TimerWidget.SMALL, TimerWidget.WIDE, TimerWidget.TALL)
        listOf("idle" to idle, "paused" to paused, "running" to running).forEach { (name, state) ->
            render("widgets_timer_$name", sizes) { TimerWidgetContent(state, TimeStamp(60_000, 60_000, 0)) }
        }
    }

    @Test
    fun statsWidget() {
        val sizes = listOf(StatsWidget.SMALL, StatsWidget.WIDE, StatsWidget.TALL)
        render("widgets_stats", sizes) {
            StatsWidgetContent(StatsWidgetState(75 * 60_000, 3, 12 * 3_600_000, GoalProgress(GoalMetric.FOCUS_MINUTES, 75, 120)))
        }
        render("widgets_stats_empty", sizes) { StatsWidgetContent(StatsWidgetState(0, 0, 0, null)) }
    }

    private fun render(name: String, sizes: List<DpSize>, content: @Composable () -> Unit) {
        val appearance = AppearanceSettings(dynamicColor = false, scheme = ThemeScheme.MARIGOLD)
        listOf("light" to "notnight", "dark" to "night").forEach { (variant, night) ->
            RuntimeEnvironment.setQualifiers("+$night")
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val density = activity.resources.displayMetrics.density
                    fun px(dp: Float) = (dp * density).toInt()
                    val column = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundColor(if (variant == "dark") Color.rgb(40, 50, 70) else Color.rgb(150, 175, 205))
                        setPadding(px(12f), px(12f), px(12f), 0)
                    }
                    sizes.forEach { size ->
                        val views = runBlocking {
                            GlanceRemoteViews().compose(activity, size) { WidgetTheme(appearance, content) }.remoteViews
                        }
                        val frame = FrameLayout(activity)
                        frame.addView(views.apply(activity, frame), FrameLayout.LayoutParams(-1, -1))
                        column.addView(
                            frame,
                            LinearLayout.LayoutParams(px(size.width.value), px(size.height.value)).apply { bottomMargin = px(12f) },
                        )
                    }
                    activity.setContentView(column, ViewGroup.LayoutParams(-1, -1))
                    shadowOf(activity.mainLooper).idle()
                    column.captureRoboImage(File(System.getProperty("screenshots.dir")!!, "${name}_$variant.png").path)
                }
            }
        }
    }
}
