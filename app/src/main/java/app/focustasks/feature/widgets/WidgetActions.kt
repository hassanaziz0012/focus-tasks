package app.focustasks.feature.widgets

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import app.focustasks.core.appContainer
import app.focustasks.domain.timer.FocusLink

internal val TaskIdKey = ActionParameters.Key<Long>("taskId")

/** Ticks a task off from the task widget. */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        val container = context.appContainer
        container.tasks.setCompleted(setOf(id), true)
        container.widgetsModule.refreshNow()
    }
}

/** The play button of a task row. */
class FocusTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        val container = context.appContainer
        container.focusController.startFocus(FocusLink(taskId = id))
        container.widgetsModule.refreshNow()
    }
}

class StartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.appContainer.focusController.start()
        context.appContainer.widgetsModule.refreshNow()
    }
}

class PauseTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.appContainer.focusController.pause()
        context.appContainer.widgetsModule.refreshNow()
    }
}

class ResumeTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.appContainer.focusController.resume()
        context.appContainer.widgetsModule.refreshNow()
    }
}
