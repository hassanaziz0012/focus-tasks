package app.focustasks.feature.habits

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.AppContainer
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.Weekdays
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitSchedule
import app.focustasks.domain.habits.MINUTES_UNIT
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How a day of a habit is measured. */
enum class HabitGoal { CHECK, COUNT, MINUTES }

/** Something focus time can be linked to. */
data class LinkChoice(val id: Long, val name: String)

data class HabitForm(
    val name: String = "",
    val note: String = "",
    val icon: String = "star",
    val color: Int = ProjectColor.FERN.argb,
    val schedule: HabitSchedule = HabitSchedule.DAILY,
    val weekdays: Weekdays = Weekdays.Workdays,
    val timesPerWeek: Int = 3,
    val goal: HabitGoal = HabitGoal.CHECK,
    val count: Int = 8,
    val minutes: Int = 30,
    val unit: String = "",
    val reminders: List<Int> = emptyList(),
    val focusLink: HabitFocusLink = HabitFocusLink.NONE,
    val linkedId: Long? = null,
    val minutesPerCount: Int = 25,
) {
    val canSave: Boolean
        get() = name.isNotBlank() &&
            (focusLink == HabitFocusLink.NONE || focusLink == HabitFocusLink.ANY || linkedId != null)

    fun toEntity(base: HabitEntity): HabitEntity = base.copy(
        name = name.trim(),
        note = note.trim(),
        icon = icon,
        color = color,
        schedule = schedule,
        weekdays = weekdays,
        timesPerWeek = timesPerWeek,
        targetCount = when (goal) {
            HabitGoal.CHECK -> 1
            HabitGoal.COUNT -> count
            HabitGoal.MINUTES -> minutes
        },
        unit = when (goal) {
            HabitGoal.CHECK -> ""
            HabitGoal.COUNT -> unit.trim().takeUnless { it == MINUTES_UNIT }.orEmpty()
            HabitGoal.MINUTES -> MINUTES_UNIT
        },
        focusLink = focusLink,
        linkedProjectId = linkedId.takeIf { focusLink == HabitFocusLink.PROJECT },
        linkedTaskId = linkedId.takeIf { focusLink == HabitFocusLink.TASK },
        linkedTagId = linkedId.takeIf { focusLink == HabitFocusLink.TAG },
        // A minutes habit counts every focused minute; others add one per block of focus.
        focusMinutesPerCount = if (goal == HabitGoal.MINUTES) 1 else minutesPerCount,
    )

    companion object {
        fun of(habit: HabitEntity, reminders: List<Int>): HabitForm {
            val goal = when {
                habit.unit == MINUTES_UNIT -> HabitGoal.MINUTES
                habit.targetCount > 1 -> HabitGoal.COUNT
                else -> HabitGoal.CHECK
            }
            return HabitForm(
                name = habit.name,
                note = habit.note,
                icon = habit.icon,
                color = habit.color,
                schedule = habit.schedule,
                weekdays = if (habit.schedule == HabitSchedule.WEEKDAYS) habit.weekdays else Weekdays.Workdays,
                timesPerWeek = habit.timesPerWeek,
                goal = goal,
                count = if (goal == HabitGoal.COUNT) habit.targetCount else 8,
                minutes = if (goal == HabitGoal.MINUTES) habit.targetCount else 30,
                unit = if (goal == HabitGoal.COUNT) habit.unit else "",
                reminders = reminders.sorted(),
                focusLink = habit.focusLink,
                linkedId = habit.linkedProjectId ?: habit.linkedTaskId ?: habit.linkedTagId,
                minutesPerCount = if (goal == HabitGoal.MINUTES) 25 else habit.focusMinutesPerCount,
            )
        }
    }
}

class HabitEditorViewModel(private val container: AppContainer, private val habitId: Long?) : ViewModel() {
    var form by mutableStateOf(HabitForm())
        private set

    /** Choices per kind of link. */
    var choices by mutableStateOf(emptyMap<HabitFocusLink, List<LinkChoice>>())
        private set

    private var original: HabitEntity? = null

    init {
        viewModelScope.launch {
            habitId?.let { container.habits.getHabit(it) }?.let { found ->
                original = found.habit
                form = HabitForm.of(found.habit, found.reminders.map { it.minuteOfDay })
            }
            choices = mapOf(
                HabitFocusLink.PROJECT to container.projects.observeProjects().first().map { LinkChoice(it.id, it.name) },
                HabitFocusLink.TASK to container.tasks.observe(TaskScope.Smart(SmartList.ALL)).first()
                    .map { LinkChoice(it.task.id, it.task.title) },
                HabitFocusLink.TAG to container.tags.observeTags().first().map { LinkChoice(it.id, it.name) },
            )
        }
    }

    fun edit(change: HabitForm) {
        form = if (change.focusLink != form.focusLink) change.copy(linkedId = null) else change
    }

    fun save(then: () -> Unit) {
        if (!form.canSave) return
        val snapshot = form
        val base = original
            ?: HabitEntity(name = "", color = snapshot.color, startDate = container.time.today(), createdAt = container.time.nowMillis())
        original = base
        viewModelScope.launch {
            container.habitsModule.service.save(snapshot.toEntity(base), snapshot.reminders)
            then()
        }
    }
}
