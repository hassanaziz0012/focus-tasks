package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.FolderEntity
import app.focustasks.data.db.FolderWithProjects
import app.focustasks.data.db.ProjectCounts
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.ProjectStatus
import app.focustasks.domain.tasks.TaskScope
import kotlinx.coroutines.flow.Flow

/** Projects and folders. */
class ProjectRepository(
    private val db: AppDatabase,
    private val time: TimeSource,
    private val observers: () -> List<TaskObserver>,
) {
    private val dao = db.projectDao()
    private val taskDao = db.taskDao()

    fun observeProjects(status: ProjectStatus = ProjectStatus.ACTIVE): Flow<List<ProjectEntity>> = dao.observeByStatus(status)
    fun observeAllProjects(): Flow<List<ProjectEntity>> = dao.observeAll()
    fun observeProject(id: Long): Flow<ProjectEntity?> = dao.observe(id)
    fun observeCounts(): Flow<List<ProjectCounts>> = dao.observeCounts()
    fun observeFolders(): Flow<List<FolderEntity>> = dao.observeFolders()
    fun observeFoldersWithProjects(): Flow<List<FolderWithProjects>> = dao.observeFoldersWithProjects()
    suspend fun getProject(id: Long): ProjectEntity? = dao.get(id)
    suspend fun getFolder(id: Long): FolderEntity? = dao.getFolder(id)

    suspend fun createProject(name: String, color: Int, icon: String = "folder", folderId: Long? = null): Long =
        db.withTransaction {
            dao.insert(
                ProjectEntity(
                    name = name.trim(),
                    color = color,
                    icon = icon,
                    folderId = folderId,
                    sortOrder = dao.nextSortOrder(),
                    createdAt = time.nowMillis(),
                ),
            )
        }

    suspend fun updateProject(id: Long, transform: (ProjectEntity) -> ProjectEntity) = db.withTransaction {
        dao.get(id)?.let { dao.update(transform(it).copy(id = it.id, isInbox = it.isInbox)) }
    }

    /** Completed and archived projects disappear from smart lists; their tasks and history stay. */
    suspend fun setStatus(id: Long, status: ProjectStatus) {
        dao.setStatus(id, status, time.nowMillis())
        observers().notifyEach { it.onTasksChanged(emptySet()) }
    }

    /** Moves the tasks to [moveTasksTo], or deletes them with the project when it is null. The inbox is never deleted. */
    suspend fun deleteProject(id: Long, moveTasksTo: Long?) {
        if (id == ProjectEntity.INBOX_ID) return
        db.withTransaction {
            if (moveTasksTo != null) taskDao.moveProject(id, moveTasksTo, time.nowMillis())
            dao.delete(id)
            taskDao.deleteViewPrefs(TaskScope.Project(id).key)
        }
        observers().notifyEach { it.onTasksChanged(emptySet()) }
    }

    suspend fun reorderProjects(idsInOrder: List<Long>) = db.withTransaction {
        idsInOrder.forEachIndexed { index, id -> dao.setSortOrder(id, index + 1L) }
    }

    suspend fun moveToFolder(projectId: Long, folderId: Long?) = dao.setFolder(projectId, folderId)

    suspend fun createFolder(name: String, color: Int): Long = db.withTransaction {
        dao.insertFolder(
            FolderEntity(name = name.trim(), color = color, sortOrder = dao.nextFolderSortOrder(), createdAt = time.nowMillis()),
        )
    }

    suspend fun updateFolder(id: Long, transform: (FolderEntity) -> FolderEntity) = db.withTransaction {
        dao.getFolder(id)?.let { dao.updateFolder(transform(it).copy(id = it.id)) }
    }

    suspend fun setCollapsed(folderId: Long, collapsed: Boolean) = dao.setCollapsed(folderId, collapsed)

    suspend fun reorderFolders(idsInOrder: List<Long>) = db.withTransaction {
        idsInOrder.forEachIndexed { index, id -> dao.setFolderSortOrder(id, index + 1L) }
    }

    /** Keeps the projects without a folder, or deletes them and their tasks too. */
    suspend fun deleteFolder(id: Long, deleteProjects: Boolean) {
        db.withTransaction {
            if (deleteProjects) dao.deleteInFolder(id)
            dao.deleteFolder(id)
            taskDao.deleteViewPrefs(TaskScope.Folder(id).key)
        }
        observers().notifyEach { it.onTasksChanged(emptySet()) }
    }
}
