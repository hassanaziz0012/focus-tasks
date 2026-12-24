package app.focustasks.feature.rewards

import androidx.room.withTransaction
import app.focustasks.core.AppContainer
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.PlantEntity
import app.focustasks.data.db.RewardEntryEntity
import app.focustasks.data.db.RewardKind
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.repo.goalOn
import app.focustasks.domain.rewards.Achievement
import app.focustasks.domain.rewards.AchievementStats
import app.focustasks.domain.rewards.LevelProgress
import app.focustasks.domain.rewards.RewardRules
import app.focustasks.domain.rewards.Species
import app.focustasks.domain.timer.TimerPhase
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** Not a preference: what the garden remembers about the last given-up session. */
@Serializable
data class RewardState(
    /** Shown until the next focus starts. */
    val witheredSpecies: String? = null,
    val witheredGrowth: Float = 0f,
)

/** A plant with [PlantEntity.points] 0 in the forest is one that withered. */
val PlantEntity.isWithered: Boolean get() = grownAt != null && points == 0

/** Applies the reward rules to what happens in the app. Every award has a ledger key, so nothing counts twice. */
class RewardsEngine(private val container: AppContainer) {
    private val rewards get() = container.rewards
    private val time get() = container.time
    private val millisPerMinute get() = container.overrides.millisPerMinute
    private val enabled get() = container.settings.settings.value.rewards.enabled
    private val mutex = Mutex()

    val state by lazy { container.stores.create("rewards_state", RewardState.serializer(), RewardState()) }

    /** A focus phase was kept, whether it ran to its end or was finished early. */
    suspend fun onFocusKept(key: String, focusedMillis: Long, fullPomodoro: Boolean, label: String, at: Long, startedAt: Long = at) {
        if (!enabled) return
        val points = RewardRules.focusPoints(focusedMillis, millisPerMinute, fullPomodoro)
        if (points == 0) return
        if (rewards.award("focus:$key", RewardKind.FOCUS, points, label, at)) {
            awardActivity(at)
            // The session may have met the goal of the day it began on.
            setOf(time.dayOf(startedAt), time.dayOf(at)).forEach { checkGoal(it) }
            checkAchievements()
        }
    }

    /** A focus was given up: no points, and a withered plant stays behind. */
    suspend fun onFocusAbandoned(key: String, focusedMillis: Long) {
        if (!enabled || focusedMillis < millisPerMinute) return
        val plant = ensurePlant()
        val minutes = focusedMillis.toFloat() / millisPerMinute
        val now = time.nowMillis()
        val withered = PlantEntity(species = plant.species, points = 0, pointsToGrow = plant.pointsToGrow, plantedAt = now, grownAt = now)
        // Delivered twice when the process died before everybody had it.
        if (!rewards.wither(key, withered)) return
        state.update {
            RewardState(plant.species, ((plant.points + minutes) / plant.pointsToGrow).coerceIn(0.3f, 1f))
        }
    }

    suspend fun onFocusStarted() {
        forgetWithered()
        if (enabled) ensurePlant()
    }

    suspend fun forgetWithered() {
        if (state.data.first().witheredSpecies != null) state.update { RewardState() }
    }

    suspend fun onTaskCompleted(task: TaskEntity) {
        if (!enabled) return
        val now = time.nowMillis()
        val today = time.dayOf(now)
        val todays = rewards.observeLog(LOG_ALL).first().count { it.kind == RewardKind.TASK_COMPLETED && it.day == today }
        if (todays >= RewardRules.TASK_DAILY_LIMIT) return
        if (rewards.award("task:${task.id}", RewardKind.TASK_COMPLETED, RewardRules.TASK_POINTS, task.title, now)) {
            awardActivity(now)
            checkGoal(today)
            checkAchievements()
        }
    }

    suspend fun onHabitDone(habitId: Long, name: String, day: LocalDate) {
        if (!enabled || day.isAfter(time.today())) return
        if (rewards.award("habit:$habitId:$day", RewardKind.HABIT, RewardRules.HABIT_POINTS, name)) checkAchievements()
    }

    /** Once a day for doing something, plus a bonus that grows with the days in a row. */
    private suspend fun awardActivity(at: Long) {
        val day = time.dayOf(at)
        if (!rewards.award("daily:$day", RewardKind.DAILY_USE, RewardRules.DAILY_POINTS, at = at)) return
        val streak = RewardRules.currentStreak(rewards.daysWith(RewardKind.DAILY_USE), day)
        val bonus = RewardRules.streakBonus(streak)
        if (bonus > 0) rewards.award("streak:$day", RewardKind.STREAK, bonus, streak.toString(), at)
    }

    private suspend fun checkGoal(day: LocalDate) {
        val goals = container.goals.observeGoals().first()
        val from = time.startOfDay(day)
        val until = time.startOfDay(day.plusDays(1))
        val totals = container.sessions.observeTotals(day, day).first()
        val reached = GoalMetric.entries.any { metric ->
            val target = goals.goalOn(day, metric, GoalPeriod.DAY) ?: return@any false
            val value = when (metric) {
                GoalMetric.FOCUS_MINUTES -> totals.focusedMillis / millisPerMinute
                GoalMetric.POMODOROS -> totals.pomodoros.toLong()
                GoalMetric.TASKS -> container.tasks.observeCompletedCount(from, until).first().toLong()
            }
            value >= target
        }
        if (reached) rewards.award("goal:$day", RewardKind.GOAL, RewardRules.GOAL_POINTS)
    }

    suspend fun stats(): AchievementStats {
        // Records typed in by hand are not proof of anything.
        val sessions = container.sessions.getAll().filter { !it.manual && it.countsAsFocus() }
        val forest = rewards.observeForest().first().filterNot { it.isWithered }
        return AchievementStats(
            pomodoros = sessions.count { it.isPomodoro },
            focusMinutes = sessions.sumOf { it.focusedMillis } / millisPerMinute,
            tasks = container.tasks.observeCompletedCount(0, Long.MAX_VALUE).first(),
            bestStreak = RewardRules.longestStreak(rewards.daysWith(RewardKind.DAILY_USE)),
            trees = forest.size,
            speciesGrown = forest.map { it.species }.distinct().size,
            habitDays = rewards.observeLog(LOG_ALL).first().count { it.kind == RewardKind.HABIT },
        )
    }

    suspend fun checkAchievements() {
        if (!enabled) return
        val stats = stats()
        val unlocked = rewards.observeAchievements().first().mapTo(mutableSetOf()) { it.id }
        Achievement.entries.filter { it.id !in unlocked && it.isReached(stats) }.forEach {
            rewards.unlock(it.id)
            rewards.award("achievement:${it.id}", RewardKind.ACHIEVEMENT, RewardRules.ACHIEVEMENT_POINTS, it.id)
        }
    }

    /** The plant that is growing, planting one if there is none. */
    suspend fun ensurePlant(): PlantEntity = mutex.withLock { container.database.withTransaction { currentPlant() } }

    private suspend fun currentPlant(points: Int = 0): PlantEntity {
        rewards.getGrowingPlant()?.let { return it }
        val level = LevelProgress.of(rewards.observeCollectedPoints().first()).level
        val grown = rewards.observeForest().first().count { !it.isWithered }
        val species = Species.next(container.settings.settings.value.rewards.nextSpecies, level, grown)
        val plant = PlantEntity(species = species.key, points = points, pointsToGrow = species.pointsToGrow, plantedAt = time.nowMillis())
        return plant.copy(id = rewards.plant(plant))
    }

    /** Puts waiting points into the plant. A full plant moves to the forest and the rest starts the next one. */
    suspend fun collect(entries: List<RewardEntryEntity>) {
        mutex.withLock {
            container.database.withTransaction {
                entries.forEach { entry ->
                    currentPlant()
                    rewards.collect(entry.id) { plant, points -> plant.copy(points = plant.points + points) }
                    finishFullPlants()
                }
            }
        }
        checkAchievements()
    }

    private suspend fun finishFullPlants() {
        var plant = rewards.getGrowingPlant() ?: return
        while (plant.points >= plant.pointsToGrow) {
            val rest = plant.points - plant.pointsToGrow
            val position = rewards.observeForest().first().size
            rewards.updatePlant(plant.copy(points = plant.pointsToGrow, grownAt = time.nowMillis(), position = position))
            plant = currentPlant(rest)
        }
    }

    /** Plants [species] next; a plant that has no points yet is swapped at once. */
    suspend fun choose(species: Species) {
        val level = LevelProgress.of(rewards.observeCollectedPoints().first()).level
        if (species.unlockLevel > level) return
        container.settings.update { it.copy(rewards = it.rewards.copy(nextSpecies = species.key)) }
        mutex.withLock {
            container.database.withTransaction {
                val plant = rewards.getGrowingPlant()
                if (plant != null && plant.points == 0) {
                    rewards.updatePlant(plant.copy(species = species.key, pointsToGrow = species.pointsToGrow))
                }
            }
        }
    }

    /** Awards what was recorded while nobody listened (the process died right after saving). */
    suspend fun reconcile() {
        if (!enabled) return
        val now = time.nowMillis()
        container.sessions.observe(now - RECONCILE_MILLIS, now).first()
            .filter { !it.manual && it.runId != null && it.countsAsFocus() }
            .forEach { session ->
                onFocusKept(session.runId!!, session.focusedMillis, session.isPomodoro, session.label(), session.endAt, session.startAt)
            }
    }

    private fun FocusSessionEntity.countsAsFocus() = kind == TimerPhase.FOCUS && status != SessionStatus.ABANDONED

    private companion object {
        const val LOG_ALL = 100_000
        const val RECONCILE_MILLIS = 3L * 24 * 60 * 60 * 1000
    }
}

fun FocusSessionEntity.label(): String = taskTitle ?: projectName ?: ""
