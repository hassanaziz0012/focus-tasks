package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.QuickAddDest
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.appViewModel
import java.time.LocalDate

/** Month and week calendar with the day's tasks and timeline. */
@Composable
fun CalendarRoute(navigator: Navigator) {
    val vm = appViewModel { CalendarViewModel(it) }
    val actions = rememberTaskActions()
    val state by vm.state.collectAsStateWithLifecycle()
    val callbacks = remember(vm, actions, navigator) {
        object : CalendarCallbacks {
            override fun onOpen(id: Long) = navigator.navigate(TaskDetailDest(id))
            override fun onCheck(id: Long, completed: Boolean) = actions.setCompleted(setOf(id), completed)
            override fun onPlay(id: Long, subtaskId: Long?) {
                actions.startFocus(id, subtaskId)
                navigator.navigate(TimerDest)
            }
            override fun onExpand(id: Long) = vm.toggle(id)
            override fun onCheckSubtask(id: Long, completed: Boolean) = actions.setSubtaskCompleted(id, completed)
            override fun onSelectDay(day: LocalDate) = vm.select(day)
            override fun onMode(mode: CalendarMode) = vm.setMode(mode)
            override fun onStep(by: Long) = vm.step(by)
            override fun onAdd(day: LocalDate, startMinute: Int?) =
                navigator.navigate(QuickAddDest(date = day.toString(), startMinute = startMinute))
        }
    }
    CalendarScreen(state, callbacks)
}
