package app.focustasks.feature.widgets

import android.app.Application
import androidx.compose.ui.unit.DpSize
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.hasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescriptionEqualTo
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.TimeStamp
import app.focustasks.data.db.GoalMetric
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import java.time.LocalDate
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetContentTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val day = LocalDate.of(2026, 1, 14)
    private val now = TimeStamp(0, 0, 1)
    private val scope = TaskScope.Smart(SmartList.TODAY)
    private val task = WidgetTask(7, "Water the plants", Priority.HIGH, "Home", day.minusDays(1), overdue = true)

    @Test
    fun taskRowsOfferTickPlayAddAndOpen() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(TasksWidget.LARGE)
        provideComposable { TasksWidgetContent(TasksWidgetState(scope, null, day, listOf(task), 1)) }

        val id = actionParametersOf(TaskIdKey to 7L)
        onNode(hasTextEqualTo("Water the plants")).assertExists()
        onNode(hasTextEqualTo("High priority · Overdue, Yesterday · Home")).assertExists()
        onNode(hasTextEqualTo("1 task left")).assertExists()
        onNode(hasRunCallbackClickAction<FocusTaskAction>(id)).assertExists()
        onNode(hasContentDescriptionEqualTo("Add a task")).assertExists()
    }

    @Test
    fun emptyAndMissingListsSaySo() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(TasksWidget.MEDIUM)
        provideComposable { TasksWidgetContent(TasksWidgetState(scope, null, day, emptyList(), 0)) }
        onNode(hasTextEqualTo("Nothing left for today")).assertExists()
    }

    @Test
    fun anIdleTimerOffersStart() = timer(TimerState(), "Focus", "25:00") {
        onNode(hasRunCallbackClickAction<StartTimerAction>()).assertExists()
    }

    @Test
    fun aPausedTimerShowsWhatIsLeft() = timer(
        TimerState(status = TimerStatus.PAUSED, targetMillis = 25 * 60_000, accumulatedMillis = 10 * 60_000),
        "Paused",
        "15:00",
    ) { onNode(hasRunCallbackClickAction<ResumeTimerAction>()).assertExists() }

    private fun timer(
        state: TimerState,
        label: String,
        time: String,
        check: androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(TimerWidget.SMALL)
        provideComposable { TimerWidgetContent(TimerWidgetState(state, null, 25 * 60_000), now) }
        onNode(hasTextEqualTo(label)).assertExists()
        onNode(hasTextEqualTo(time)).assertExists()
        check()
    }

    @Test
    fun statsShowTimeAndGoal() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(StatsWidget.TALL.width, StatsWidget.TALL.height))
        provideComposable {
            StatsWidgetContent(StatsWidgetState(75 * 60_000, 3, 12 * 3_600_000, GoalProgress(GoalMetric.FOCUS_MINUTES, 75, 120)))
        }
        onNode(hasTextEqualTo("1 h 15 min")).assertExists()
        onNode(hasTextEqualTo("3 pomodoros")).assertExists()
        onNode(hasTextEqualTo("75 of 120 min goal")).assertExists()
        onNode(hasTextEqualTo("This month: 12 h")).assertExists()
    }
}
