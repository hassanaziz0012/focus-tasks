package app.focustasks.data.repo

import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.GoalEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

class GoalRepository(db: AppDatabase, private val time: TimeSource) {
    private val dao = db.goalDao()

    /** The whole history, oldest first. See [goalOn]. */
    fun observeGoals(): Flow<List<GoalEntity>> = dao.observeAll()

    /** Applies from today; earlier days keep their goal. [target] 0 switches it off. */
    suspend fun setGoal(metric: GoalMetric, period: GoalPeriod, target: Int, projectId: Long? = null) {
        dao.set(
            GoalEntity(
                metric = metric,
                period = period,
                target = target,
                projectId = projectId,
                effectiveFrom = time.today(),
                createdAt = time.nowMillis(),
            ),
        )
    }
}

/** The target that applied on [day], or null when there was none. */
fun List<GoalEntity>.goalOn(day: LocalDate, metric: GoalMetric, period: GoalPeriod, projectId: Long? = null): Int? =
    filter { it.metric == metric && it.period == period && it.projectId == projectId && !it.effectiveFrom.isAfter(day) }
        .maxByOrNull { it.effectiveFrom }
        ?.target
        ?.takeIf { it > 0 }
