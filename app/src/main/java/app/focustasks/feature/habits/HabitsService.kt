package app.focustasks.feature.habits

import app.focustasks.core.AppContainer
import app.focustasks.data.db.HabitCheckInEntity
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitSchedule
import app.focustasks.domain.habits.HabitRules
import app.focustasks.domain.habits.MINUTES_UNIT
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/** What a tap on a habit adds: one, or five minutes. */
val HabitEntity.step: Int get() = if (unit == MINUTES_UNIT) targetCount.coerceIn(1, 5) else 1

/** A yes or no habit. */
val HabitEntity.isCheck: Boolean get() = unit != MINUTES_UNIT && targetCount <= 1

/** Check-ins, by hand or from focus time, and what follows from them. */
class HabitsService(private val container: AppContainer, private val reminders: HabitReminders) {
    private val habits get() = container.habits
    private val millisPerMinute get() = container.overrides.millisPerMinute

    /** Focus runs already credited, so that none counts twice. */
    private val credited by lazy {
        container.stores.create("habit_focus_runs", ListSerializer(String.serializer()), emptyList())
    }

    private suspend fun checkIn(habitId: Long, date: LocalDate): HabitCheckInEntity? =
        habits.observeCheckIns(habitId).first().firstOrNull { it.date == date }

    suspend fun count(habit: HabitEntity, date: LocalDate): Int =
        HabitRules.dayCount(habit, checkIn(habit.id, date), millisPerMinute)

    /** Sets the day's total. Days ahead cannot be filled in. */
    suspend fun setCount(habitId: Long, date: LocalDate, total: Int) {
        if (date.isAfter(container.time.today())) return
        val habit = habits.getHabit(habitId)?.habit ?: return
        val before = count(habit, date)
        habits.updateCheckIn(habitId, date) {
            it.copy(count = total.coerceAtLeast(0) - HabitRules.focusCount(habit, it, millisPerMinute))
        }
        afterChange(habit, date, before)
    }

    /** One tap: adds a step, or takes one back once the day is done. */
    suspend fun tap(habitId: Long, date: LocalDate) {
        val habit = habits.getHabit(habitId)?.habit ?: return
        val count = count(habit, date)
        val next = if (count >= habit.targetCount) {
            minOf(count, habit.targetCount) - habit.step
        } else {
            minOf(count + habit.step, habit.targetCount)
        }
        setCount(habitId, date, next)
    }

    suspend fun complete(habitId: Long, date: LocalDate) {
        val habit = habits.getHabit(habitId)?.habit ?: return
        setCount(habitId, date, maxOf(count(habit, date), habit.targetCount))
    }

    private suspend fun afterChange(habit: HabitEntity, date: LocalDate, before: Int) {
        val after = count(habit, date)
        if (before < habit.targetCount && after >= habit.targetCount) {
            container.rewardsModule.engine.onHabitDone(habit.id, habit.name, date)
            reminders.dismiss(habit.id)
        }
        reminders.sync()
    }

    /** Adds a kept focus session to every habit that is linked to it. */
    suspend fun onFocus(runKey: String, startAt: Long, focusedMillis: Long, link: FocusLink) {
        if (runKey in credited.data.first()) return
        credited.update { (it + runKey).takeLast(REMEMBERED_RUNS) }
        val date = container.time.dayOf(startAt)
        val task = link.taskId?.let { container.tasks.getTask(it) }
        val projectId = task?.task?.projectId ?: link.projectId
        val tags = task?.tags.orEmpty().map { it.id }.toSet()
        habits.observeActive().first().map { it.habit }.filter { habit ->
            when (habit.focusLink) {
                HabitFocusLink.NONE -> false
                HabitFocusLink.ANY -> true
                HabitFocusLink.PROJECT -> habit.linkedProjectId != null && habit.linkedProjectId == projectId
                HabitFocusLink.TASK -> habit.linkedTaskId != null && habit.linkedTaskId == link.taskId
                HabitFocusLink.TAG -> habit.linkedTagId in tags
            }
        }.forEach { habit ->
            val before = count(habit, date)
            habits.updateCheckIn(habit.id, date) { it.copy(focusMillis = it.focusMillis + focusedMillis) }
            afterChange(habit, date, before)
        }
    }

    /** What a focus started from [habit] is credited to. */
    suspend fun focusLink(habit: HabitEntity): FocusLink = when (habit.focusLink) {
        HabitFocusLink.PROJECT -> FocusLink(projectId = habit.linkedProjectId)
        HabitFocusLink.TASK -> FocusLink(taskId = habit.linkedTaskId)
        HabitFocusLink.TAG -> FocusLink(
            taskId = habit.linkedTagId?.let { tag ->
                container.tasks.observe(TaskScope.Tag(tag)).first()
                    .firstOrNull { it.task.completedAt == null }?.task?.id
            },
        )

        HabitFocusLink.ANY, HabitFocusLink.NONE -> FocusLink.None
    }

    /** Starts focusing for [habit]; a focus that is already running is left alone. */
    suspend fun startFocus(habit: HabitEntity) {
        val controller = container.focusController
        if (!controller.state.value.isActive) controller.startFocus(focusLink(habit))
    }

    /** A reminder time came: notify unless there is nothing left to do. */
    suspend fun onReminder(habitId: Long) {
        val habit = habits.getHabit(habitId)?.habit ?: return
        val today = container.time.today()
        if (habit.archivedAt != null || !HabitRules.isScheduled(habit, today)) return
        if (count(habit, today) >= habit.targetCount) return
        if (habit.schedule == HabitSchedule.TIMES_PER_WEEK) {
            val done = HabitRules.doneDays(habit, habits.observeCheckIns(habit.id).first(), millisPerMinute)
            val weekStart = container.settings.settings.value.general.firstDayOfWeek()
            if (HabitRules.doneInWeek(done, today, weekStart) >= habit.timesPerWeek) return
        }
        reminders.show(habit)
    }

    suspend fun save(habit: HabitEntity, reminderMinutes: List<Int>): Long =
        habits.save(habit, reminderMinutes).also { reminders.sync() }

    suspend fun setArchived(habitId: Long, archived: Boolean) {
        habits.setArchived(habitId, archived)
        if (archived) reminders.dismiss(habitId)
        reminders.sync()
    }

    suspend fun delete(habitId: Long) {
        habits.delete(habitId)
        reminders.dismiss(habitId)
        reminders.sync()
    }

    private companion object {
        const val REMEMBERED_RUNS = 100
    }
}
