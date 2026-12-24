package app.focustasks.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.ProjectStatus
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.testing.TestContainer
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectRepositoryTest {
    private val test = TestContainer()
    private val container = test.app
    private val projects = container.projects

    @After
    fun close() = test.close()

    @Test
    fun `the inbox exists and cannot be removed`() = runTest {
        projects.deleteProject(ProjectEntity.INBOX_ID, moveTasksTo = null)
        projects.setStatus(ProjectEntity.INBOX_ID, ProjectStatus.ARCHIVED)
        val inbox = projects.observeProjects().first().single()
        assertTrue(inbox.isInbox)
        assertEquals(ProjectEntity.INBOX_ID, inbox.id)
    }

    @Test
    fun `deleting a project moves its tasks`() = runTest {
        val data = container.seedTestData()
        projects.deleteProject(data.workProject, moveTasksTo = data.homeProject)
        assertEquals(data.homeProject, container.tasks.getTask(data.reportTask)?.task?.projectId)
    }

    @Test
    fun `deleting a project with its tasks keeps the focus records`() = runTest {
        val data = container.seedTestData()
        projects.deleteProject(data.workProject, moveTasksTo = null)
        assertNull(container.tasks.getTask(data.reportTask))
        val sessions = container.sessions.getAll()
        assertEquals(3, sessions.size)
        sessions.forEach {
            assertNull(it.taskId)
            assertNull(it.projectId)
            assertEquals("Write the quarterly report", it.taskTitle)
            assertEquals("Client work", it.projectName)
        }
    }

    @Test
    fun `deleting a folder keeps or deletes its projects`() = runTest {
        val data = container.seedTestData()
        projects.deleteFolder(data.folder, deleteProjects = false)
        assertNull(projects.getProject(data.workProject)?.folderId)

        val folder = projects.createFolder("Temp", 0)
        projects.moveToFolder(data.workProject, folder)
        projects.deleteFolder(folder, deleteProjects = true)
        assertNull(projects.getProject(data.workProject))
        assertNotNull(projects.getProject(data.homeProject))
    }

    @Test
    fun `archived projects leave the smart lists and come back`() = runTest {
        val data = container.seedTestData()
        val all = TaskScope.Smart(SmartList.ALL)
        projects.setStatus(data.homeProject, ProjectStatus.ARCHIVED)
        assertFalse(container.tasks.observe(all).first().any { it.task.projectId == data.homeProject })
        projects.setStatus(data.homeProject, ProjectStatus.ACTIVE)
        assertTrue(container.tasks.observe(all).first().any { it.task.projectId == data.homeProject })
    }

    @Test
    fun `counts separate custom from default lengths`() = runTest {
        val id = projects.createProject("Counted", 0)
        container.tasks.create(NewTask("a", projectId = id, estimatedPomodoros = 2))
        container.tasks.create(NewTask("b", projectId = id, estimatedPomodoros = 3, pomodoroMinutes = 50))
        container.tasks.setCompleted(setOf(container.tasks.create(NewTask("c", projectId = id, estimatedPomodoros = 9))), true)
        val counts = projects.observeCounts().first().single { it.projectId == id }
        assertEquals(2, counts.openTasks)
        assertEquals(1, counts.completedTasks)
        assertEquals(5, counts.estimatedPomodoros)
        assertEquals(150, counts.customLengthMinutes)
        assertEquals(2, counts.defaultLengthPomodoros)
    }
}
