package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.FocusTotals
import app.focustasks.domain.reports.ReportCalendar
import app.focustasks.domain.reports.ReportData
import app.focustasks.domain.reports.dailyTotals
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Focus records: written by the timer, corrected by hand, read by reports. */
class SessionRepository(private val db: AppDatabase, private val time: TimeSource) {
    private val dao = db.sessionDao()

    /** Everything overlapping [from, to), including breaks and abandoned sessions. */
    fun observe(from: Long, to: Long): Flow<List<FocusSessionEntity>> = dao.observeOverlapping(from, to)
    fun observeDays(from: LocalDate, toInclusive: LocalDate): Flow<List<FocusSessionEntity>> =
        dao.observeOverlapping(time.startOfDay(from), time.startOfDay(toInclusive.plusDays(1)))

    /** Kept focus time and pomodoros. Like the reports: a session past the end of the day is shared between both, its pomodoro belongs to the first. */
    fun observeTotals(from: LocalDate, toInclusive: LocalDate): Flow<FocusTotals> = observeDays(from, toInclusive).map { sessions ->
        val calendar = ReportCalendar(time.zone(), time.dayStartMinutes())
        val days = dailyTotals(ReportData(sessions), calendar).filterKeys { it in from..toInclusive }.values
        FocusTotals(days.sumOf { it.focusedMillis }, days.sumOf { it.pomodoros })
    }

    fun observeRecent(limit: Int): Flow<List<FocusSessionEntity>> = dao.observeRecent(limit)
    fun observeByTask(taskId: Long): Flow<List<FocusSessionEntity>> = dao.observeByTask(taskId)
    fun observeSession(id: Long): Flow<FocusSessionEntity?> = dao.observe(id)
    suspend fun get(id: Long): FocusSessionEntity? = dao.get(id)
    suspend fun getAll(): List<FocusSessionEntity> = dao.getAll()
    suspend fun firstStart(): Long? = dao.firstStart()

    /**
     * Stores a session linked to [link], filling in the ids and the snapshot names. Recording a runId again
     * changes nothing and returns the id of the first record.
     */
    suspend fun record(session: FocusSessionEntity, link: FocusLink): Long = db.withTransaction {
        val id = dao.insertIgnore(session.linkedTo(link))
        if (id != -1L) id else checkNotNull(session.runId?.let { dao.getByRunId(it) }).id
    }

    /** Saves an edited record, linked to [link]. */
    suspend fun update(session: FocusSessionEntity, link: FocusLink) = db.withTransaction {
        dao.update(session.linkedTo(link).copy(updatedAt = time.nowMillis()))
    }

    /** Saves an edited record without touching what it is linked to, so names of deleted tasks survive. */
    suspend fun updateKeepingLink(session: FocusSessionEntity) = dao.update(session.copy(updatedAt = time.nowMillis()))

    suspend fun delete(id: Long) = dao.delete(id)

    /** Ids of rows that no longer exist are dropped; without a live link the old snapshot names stay. */
    private suspend fun FocusSessionEntity.linkedTo(link: FocusLink): FocusSessionEntity {
        val subtask = link.subtaskId?.let { db.taskDao().getSubtask(it) }
        val task = (subtask?.taskId ?: link.taskId)?.let { db.taskDao().get(it) }
        val project = (task?.projectId ?: link.projectId)?.let { db.projectDao().get(it) }
        if (task == null && project == null && link != FocusLink.None) {
            return copy(taskId = null, subtaskId = null, projectId = null)
        }
        return copy(
            taskId = task?.id,
            subtaskId = subtask?.id,
            projectId = project?.id,
            taskTitle = task?.title,
            subtaskTitle = subtask?.title,
            projectName = project?.name,
            projectColor = project?.color,
        )
    }
}
