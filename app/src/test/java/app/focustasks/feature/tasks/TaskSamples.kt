package app.focustasks.feature.tasks

import app.focustasks.core.AppContainer
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.timer.FocusLink
import java.time.LocalTime

class TaskSamples(val study: Long, val client: Long, val home: Long, val folder: Long, val essay: Long, val call: Long)

/** A busy but believable week for pictures. Today is Wednesday 14 January 2026, 10:00. */
suspend fun AppContainer.seedBusyWeek(): TaskSamples {
    val today = time.today()
    val folder = projects.createFolder("Studio", ProjectColor.IRIS.argb)
    val client = projects.createProject("Client website", ProjectColor.COBALT.argb, "code", folder)
    projects.createProject("Portfolio", ProjectColor.ORCHID.argb, "brush", folder)
    val study = projects.createProject("Biology course", ProjectColor.FERN.argb, "school")
    val home = projects.createProject("Home", ProjectColor.CLAY.argb, "home")
    val deep = tags.getOrCreate("deep-work", ProjectColor.PLUM.argb)
    val errand = tags.getOrCreate("errand", ProjectColor.TEAL.argb)
    val calls = tags.getOrCreate("calls", ProjectColor.SKY.argb)
    val essay = tasks.create(
        NewTask(
            "Write the essay on cell division", study, note = "Around 1200 words.\nUse the figures from chapter 6.", priority = Priority.HIGH,
            dueDate = today, startMinute = 11 * 60, durationMinutes = 90, estimatedPomodoros = 4, tagIds = listOf(deep),
            subtasks = listOf("Collect sources", "Outline", "First draft", "Proofread"),
            reminders = listOf(today.atTime(LocalTime.of(10, 50))),
        ),
    )
    tasks.getTask(essay)!!.subtasks.minBy { it.sortOrder }.let { tasks.setSubtaskCompleted(it.id, true) }
    val call = tasks.create(NewTask("Call Mara about the launch date", client, priority = Priority.MEDIUM, dueDate = today, startMinute = 14 * 60 + 30, tagIds = listOf(calls)))
    tasks.create(NewTask("Fix the checkout form on small screens", client, dueDate = today, estimatedPomodoros = 2, pomodoroMinutes = 50))
    tasks.create(NewTask("Water the plants", home, dueDate = today, recurrence = RecurrenceRule.Weekly))
    tasks.create(NewTask("Send the January invoice", client, priority = Priority.HIGH, dueDate = today.minusDays(2)))
    tasks.create(NewTask("Buy printer paper", home, dueDate = today.minusDays(1), tagIds = listOf(errand)))
    tasks.create(NewTask("Read chapter 7", study, dueDate = today.plusDays(1), estimatedPomodoros = 2))
    tasks.create(NewTask("Book the dentist", home, priority = Priority.LOW, dueDate = today.plusDays(1), tagIds = listOf(calls)))
    tasks.create(NewTask("Prepare lab notes", study, dueDate = today.plusDays(3), estimatedPomodoros = 1))
    tasks.create(NewTask("Dinner with Sam", home, dueDate = today.plusDays(3), startMinute = 19 * 60))
    tasks.create(NewTask("Renew the domain", client, dueDate = today.plusDays(9)))
    tasks.create(NewTask("Learn to make ravioli"))
    tasks.create(NewTask("Sort the photo archive", home))
    val done = listOf("Reply to the landlord" to home, "Review the sitemap" to client, "Flash cards, set 3" to study)
        .map { (title, project) -> tasks.create(NewTask(title, project, dueDate = today)) }
    tasks.setCompleted(done.toSet(), true)
    val eight = time.startOfDay(today) + 8 * 3_600_000L
    fun session(minute: Int, length: Int) = FocusSessionEntity(
        startAt = eight + minute * 60_000L,
        endAt = eight + (minute + length) * 60_000L,
        focusedMillis = length * 60_000L,
        plannedMillis = length * 60_000L,
        createdAt = eight,
    )
    sessions.record(session(0, 25), FocusLink(taskId = essay))
    sessions.record(session(30, 25), FocusLink(taskId = essay))
    sessions.record(session(70, 40), FocusLink(taskId = done[1]))
    return TaskSamples(study, client, home, folder, essay, call)
}
