package app.focustasks.feature.widgets

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.focustasks.core.appContainer
import app.focustasks.core.runAsync

/** The alarm at the start of a new day. */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.appContainer
        runAsync(container.appScope) { container.widgetsModule.refreshNow() }
    }
}
