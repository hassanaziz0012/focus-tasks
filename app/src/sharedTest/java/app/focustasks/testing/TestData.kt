package app.focustasks.testing

import app.focustasks.core.AppContainer
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.timer.FocusLink

/** A small believable data set for screen tests, screenshots and end-to-end tests. */
class TestData(
    val workProject: Long,
    val homeProject: Long,
    val folder: Long,
    val urgentTag: Long,
    val reportTask: Long,
    val laundryTask: Long,
)

suspend fun AppContainer.seedTestData(): TestData {
    val today = time.today()
    val folder = projects.createFolder("Studio", ProjectColor.IRIS.argb)
    val work = projects.createProject("Client work", ProjectColor.COBALT.argb, "work", folder)
    val home = projects.createProject("Home", ProjectColor.FERN.argb, "home")
    val urgent = tags.getOrCreate("urgent", ProjectColor.CORAL.argb)
    val report = tasks.create(
        NewTask(
            "Write the quarterly report",
            projectId = work,
            note = "Numbers are in the shared sheet.",
            priority = Priority.HIGH,
            dueDate = today,
            estimatedPomodoros = 4,
            tagIds = listOf(urgent),
            subtasks = listOf("Collect numbers", "Draft", "Review"),
        ),
    )
    val laundry = tasks.create(NewTask("Do the laundry", projectId = home, dueDate = today.minusDays(1), estimatedPomodoros = 1))
    tasks.create(NewTask("Plan the garden", projectId = home, priority = Priority.LOW, dueDate = today.plusDays(1)))
    tasks.create(NewTask("Read chapter 4"))

    val hour = 60 * 60_000L
    val start = time.startOfDay(today) + 8 * hour
    listOf(0L, hour / 2, 2 * hour).forEach { offset ->
        sessions.record(
            FocusSessionEntity(
                startAt = start + offset,
                endAt = start + offset + 25 * 60_000,
                focusedMillis = 25 * 60_000,
                plannedMillis = 25 * 60_000,
                createdAt = start + offset,
            ),
            FocusLink(taskId = report),
        )
    }
    return TestData(work, home, folder, urgent, report, laundry)
}
