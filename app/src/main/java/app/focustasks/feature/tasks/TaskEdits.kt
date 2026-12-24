package app.focustasks.feature.tasks

import app.focustasks.core.AppContainer
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.TaskRepository
import app.focustasks.domain.tasks.shiftReminders
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

suspend fun TaskRepository.getTasks(ids: Set<Long>): List<TaskWithDetails> = ids.mapNotNull { getTask(it) }

/** Moves tasks to another day. Reminders move along; without a date there is no time of day either. */
suspend fun TaskRepository.reschedule(ids: Set<Long>, date: LocalDate?) {
    val before = getTasks(ids)
    updateAll(ids) { it.copy(dueDate = date, startMinute = it.startMinute.takeIf { date != null }) }
    before.filter { it.reminders.isNotEmpty() }.forEach { item ->
        setReminders(item.task.id, shiftReminders(item.reminders.map { it.remindAt }, item.task.dueDate, date))
    }
}

/** Puts back what a bulk edit can change, and nothing else, so later edits of other fields survive an undo. */
suspend fun TaskRepository.restoreFields(before: List<TaskWithDetails>) {
    val old = before.associateBy { it.task.id }
    updateAll(old.keys) { now ->
        val task = old.getValue(now.id).task
        now.copy(
            projectId = task.projectId,
            dueDate = task.dueDate,
            startMinute = task.startMinute,
            priority = task.priority,
            recurrence = task.recurrence,
        )
    }
    before.forEach { item ->
        setTags(item.task.id, item.tags.map { it.id })
        setReminders(item.task.id, item.reminders.map { it.remindAt })
    }
}

/** The user's day, following midnight, the day start setting and clock changes while someone is looking. */
fun AppContainer.todayFlow(): Flow<LocalDate> = flow {
    while (true) {
        emit(time.today())
        delay(20_000)
    }
}.distinctUntilChanged().flowOn(dispatchers.default)
