package app.focustasks.domain.rewards

import java.time.LocalDate

/** A plant that can grow in the forest. [key] is stored with the plant: never change one. */
enum class Species(val key: String, val pointsToGrow: Int, val unlockLevel: Int) {
    OAK("oak", 100, 1),
    SUNFLOWER("sunflower", 60, 1),
    PINE("pine", 120, 2),
    CACTUS("cactus", 90, 3),
    BIRCH("birch", 150, 4),
    CHERRY("cherry", 180, 5),
    MAPLE("maple", 220, 6),
    WILLOW("willow", 260, 7),
    LANTERN("lantern", 320, 9),
    ;

    companion object {
        fun of(key: String): Species = entries.firstOrNull { it.key == key } ?: OAK

        fun unlockedAt(level: Int): List<Species> = entries.filter { it.unlockLevel <= level }

        /** The plant after [grown] finished ones: the chosen one if unlocked, else they take turns. */
        fun next(chosen: String?, level: Int, grown: Int): Species {
            val unlocked = unlockedAt(level)
            return unlocked.firstOrNull { it.key == chosen } ?: unlocked[grown % unlocked.size]
        }
    }
}

enum class GrowthStage {
    SEED,
    SPROUT,
    SAPLING,
    YOUNG,
    GROWN,
    ;

    companion object {
        fun of(growth: Float): GrowthStage = when {
            growth >= 1f -> GROWN
            growth >= 0.55f -> YOUNG
            growth >= 0.25f -> SAPLING
            growth >= 0.08f -> SPROUT
            else -> SEED
        }
    }
}

/** Levels come from all collected points. Each level needs 30 points more than the one before. */
data class LevelProgress(val level: Int, val pointsInLevel: Int, val pointsForNext: Int) {
    val fraction: Float get() = pointsInLevel.toFloat() / pointsForNext

    companion object {
        /** Points needed in total to reach [level]. */
        fun threshold(level: Int): Int = 15 * (level - 1) * (level + 2)

        fun of(points: Int): LevelProgress {
            var level = 1
            while (points >= threshold(level + 1)) level++
            return LevelProgress(level, points - threshold(level), threshold(level + 1) - threshold(level))
        }
    }
}

object RewardRules {
    const val FULL_POMODORO_BONUS = 5
    const val TASK_POINTS = 5
    const val TASK_DAILY_LIMIT = 10
    const val DAILY_POINTS = 5
    const val GOAL_POINTS = 20
    const val HABIT_POINTS = 3
    const val ACHIEVEMENT_POINTS = 25

    /** A point per focused minute, and a little more for seeing a pomodoro through. */
    fun focusPoints(focusedMillis: Long, millisPerMinute: Long, fullPomodoro: Boolean): Int {
        val minutes = (focusedMillis / millisPerMinute).toInt()
        return if (minutes <= 0) 0 else minutes + if (fullPomodoro) FULL_POMODORO_BONUS else 0
    }

    /** Bonus for using the app [days] days in a row; nothing on the first. Stops rising after a week. */
    fun streakBonus(days: Int): Int = if (days < 2) 0 else days.coerceAtMost(7) * 2

    /** Days in a row up to today. A streak that ran until yesterday is still alive. */
    fun currentStreak(days: Collection<LocalDate>, today: LocalDate): Int {
        val set = days.toHashSet()
        var day = if (today in set) today else today.minusDays(1)
        var count = 0
        while (day in set) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    fun longestStreak(days: Collection<LocalDate>): Int {
        var best = 0
        var run = 0
        var previous: LocalDate? = null
        days.distinct().sorted().forEach { day ->
            run = if (previous?.plusDays(1) == day) run + 1 else 1
            best = maxOf(best, run)
            previous = day
        }
        return best
    }
}

/** Totals that achievements look at. */
data class AchievementStats(
    val pomodoros: Int = 0,
    val focusMinutes: Long = 0,
    val tasks: Int = 0,
    val bestStreak: Int = 0,
    val trees: Int = 0,
    val speciesGrown: Int = 0,
    val habitDays: Int = 0,
)

/** [id] is stored once unlocked: never change one. */
enum class Achievement(val id: String, val target: Int, private val value: (AchievementStats) -> Long) {
    FIRST_FOCUS("first_focus", 1, { it.pomodoros.toLong() }),
    POMODOROS_25("pomodoros_25", 25, { it.pomodoros.toLong() }),
    POMODOROS_100("pomodoros_100", 100, { it.pomodoros.toLong() }),
    HOURS_10("hours_10", 10, { it.focusMinutes / 60 }),
    HOURS_100("hours_100", 100, { it.focusMinutes / 60 }),
    TASKS_10("tasks_10", 10, { it.tasks.toLong() }),
    TASKS_100("tasks_100", 100, { it.tasks.toLong() }),
    STREAK_3("streak_3", 3, { it.bestStreak.toLong() }),
    STREAK_7("streak_7", 7, { it.bestStreak.toLong() }),
    STREAK_30("streak_30", 30, { it.bestStreak.toLong() }),
    FIRST_TREE("first_tree", 1, { it.trees.toLong() }),
    TREES_10("trees_10", 10, { it.trees.toLong() }),
    SPECIES_5("species_5", 5, { it.speciesGrown.toLong() }),
    HABITS_30("habits_30", 30, { it.habitDays.toLong() }),
    ;

    fun progress(stats: AchievementStats): Int = value(stats).coerceAtMost(target.toLong()).toInt()
    fun isReached(stats: AchievementStats): Boolean = value(stats) >= target
}
