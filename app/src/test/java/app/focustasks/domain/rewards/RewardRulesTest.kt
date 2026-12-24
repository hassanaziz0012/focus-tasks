package app.focustasks.domain.rewards

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardRulesTest {
    private val day = LocalDate.of(2026, 1, 14)

    @Test
    fun aPointPerMinuteAndABonusForAWholePomodoro() {
        assertEquals(30, RewardRules.focusPoints(25 * 60_000L, 60_000, fullPomodoro = true))
        assertEquals(12, RewardRules.focusPoints(12 * 60_000L + 59_000, 60_000, fullPomodoro = false))
        assertEquals(0, RewardRules.focusPoints(59_000, 60_000, fullPomodoro = true))
    }

    @Test
    fun streaksSurviveUntilTheDayAfter() {
        val days = listOf(day, day.minusDays(1), day.minusDays(2), day.minusDays(5))
        assertEquals(3, RewardRules.currentStreak(days, day))
        assertEquals(3, RewardRules.currentStreak(days, day.plusDays(1)))
        assertEquals(0, RewardRules.currentStreak(days, day.plusDays(2)))
        assertEquals(3, RewardRules.longestStreak(days + day))
    }

    @Test
    fun streakBonusRisesForAWeek() {
        assertEquals(listOf(0, 4, 14, 14), listOf(1, 2, 7, 30).map(RewardRules::streakBonus))
    }

    @Test
    fun levelsNeedMoreEachTime() {
        assertEquals(LevelProgress(1, 0, 60), LevelProgress.of(0))
        assertEquals(LevelProgress(1, 59, 60), LevelProgress.of(59))
        assertEquals(LevelProgress(2, 0, 90), LevelProgress.of(60))
        assertEquals(3, LevelProgress.of(150).level)
    }

    @Test
    fun speciesUnlockByLevelAndTakeTurns() {
        assertEquals(listOf(Species.OAK, Species.SUNFLOWER), Species.unlockedAt(1))
        assertEquals(Species.entries, Species.unlockedAt(9))
        assertEquals(Species.SUNFLOWER, Species.next(null, 1, 1))
        assertEquals(Species.OAK, Species.next(null, 1, 2))
        assertEquals(Species.PINE, Species.next("pine", 2, 0))
        assertEquals("locked choices are ignored", Species.OAK, Species.next("lantern", 2, 0))
        assertEquals(Species.OAK, Species.of("from-a-newer-version"))
    }

    @Test
    fun growthHasVisibleStages() {
        assertEquals(
            listOf(GrowthStage.SEED, GrowthStage.SPROUT, GrowthStage.SAPLING, GrowthStage.YOUNG, GrowthStage.GROWN),
            listOf(0f, 0.1f, 0.3f, 0.6f, 1f).map(GrowthStage::of),
        )
    }

    @Test
    fun achievementsReportProgress() {
        val stats = AchievementStats(pomodoros = 40, focusMinutes = 11 * 60)
        assertTrue(Achievement.POMODOROS_25.isReached(stats))
        assertEquals(40, Achievement.POMODOROS_100.progress(stats))
        assertTrue(Achievement.HOURS_10.isReached(stats))
        assertEquals(11, Achievement.HOURS_100.progress(stats))
        assertEquals(Achievement.entries.size, Achievement.entries.map { it.id }.distinct().size)
    }
}
