package app.focustasks.feature.rewards

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.RewardKind
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.rewards.Species
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.StopReason
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.testing.TestContainer
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RewardsEngineTest {
    private val container = TestContainer()
    private val app = container.app
    private val engine = app.rewardsModule.engine

    @After
    fun tearDown() = container.close()

    private suspend fun log() = app.rewards.observeLog().first()
    private suspend fun points(kind: RewardKind) = log().filter { it.kind == kind }.sumOf { it.points }
    private suspend fun plant() = app.rewards.getGrowingPlant()!!
    private suspend fun forest() = app.rewards.observeForest().first()
    private suspend fun collectAll() = engine.collect(app.rewards.observeUncollected().first())

    private suspend fun focus(minutes: Long) {
        container.timer.start()
        container.clock.advance(Duration.ofMinutes(minutes))
        container.timer.stop(keepTime = true)
    }

    private suspend fun recordPomodoro(runId: String = "run-1", minutes: Long = 25): FocusSessionEntity {
        val start = app.time.nowMillis()
        container.clock.advanceMinutes(minutes)
        val session = FocusSessionEntity(
            runId = runId, startAt = start, endAt = app.time.nowMillis(),
            focusedMillis = minutes * 60_000, plannedMillis = minutes * 60_000, createdAt = start,
        )
        return session.copy(id = app.sessions.record(session, FocusLink.None))
    }

    @Test
    fun aFinishedPomodoroEarnsPointsOnce() = runBlocking {
        container.timer.start()
        container.clock.advanceMinutes(25)
        container.timer.finishPhase()

        assertEquals(30, points(RewardKind.FOCUS))
        assertEquals(5, points(RewardKind.DAILY_USE))
    }

    @Test
    fun aRecordNobodyHeardOfIsAwardedOnceAtStart() = runBlocking {
        recordPomodoro()
        app.rewardsModule.onAppStart()
        app.rewardsModule.onAppStart()
        assertEquals(30, points(RewardKind.FOCUS))
        assertEquals(listOf("first_focus"), app.rewards.observeAchievements().first().map { it.id })
        assertEquals(25, points(RewardKind.ACHIEVEMENT))
    }

    @Test
    fun breaksEarnNothing() = runBlocking {
        container.timer.start(TimerPhase.SHORT_BREAK)
        container.clock.advanceMinutes(5)
        container.timer.finishPhase()
        assertTrue(log().isEmpty())
    }

    @Test
    fun givingUpWithersAPlantAndEarnsNothing() = runBlocking {
        container.timer.start()
        container.clock.advanceMinutes(10)
        container.timer.stop(keepTime = false, reason = StopReason.USER)

        assertTrue(log().isEmpty())
        assertEquals(1, forest().count { it.isWithered })
        assertNotNull(engine.state.get().witheredSpecies)
        container.timer.start()
        assertNull("the next focus starts fresh", engine.state.get().witheredSpecies)
    }

    @Test
    fun aTaskEarnsOnceEvenWhenReopened() = runBlocking {
        val id = app.tasks.create(NewTask("Write"))
        app.tasks.setCompleted(setOf(id), true)
        app.tasks.setCompleted(setOf(id), false)
        app.tasks.setCompleted(setOf(id), true)
        assertEquals(5, points(RewardKind.TASK_COMPLETED))
    }

    @Test
    fun taskPointsStopAfterTenADay() = runBlocking {
        repeat(12) { app.tasks.setCompleted(setOf(app.tasks.create(NewTask("Task $it"))), true) }
        assertEquals(50, points(RewardKind.TASK_COMPLETED))
    }

    @Test
    fun daysInARowEarnAStreakBonus() = runBlocking {
        focus(10)
        assertEquals(0, points(RewardKind.STREAK))
        container.clock.advance(Duration.ofDays(1))
        focus(10)
        assertEquals(4, points(RewardKind.STREAK))
    }

    @Test
    fun reachingTheDailyGoalEarnsABonus() = runBlocking {
        app.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 30)
        recordPomodoro("a", 20)
        engine.reconcile()
        assertEquals(0, points(RewardKind.GOAL))
        recordPomodoro("b", 15)
        engine.reconcile()
        assertEquals(20, points(RewardKind.GOAL))
    }

    @Test
    fun collectingGrowsThePlantAndOverflowStartsTheNext() = runBlocking {
        engine.ensurePlant()
        assertEquals(Species.OAK.key, plant().species)
        app.rewards.award("test", RewardKind.FOCUS, 130)
        val entries = app.rewards.observeUncollected().first()
        engine.collect(entries)
        engine.collect(entries)

        assertEquals(1, forest().size)
        assertEquals(100, forest().single().points)
        assertEquals(Species.SUNFLOWER.key, plant().species)
        // The second collect changed nothing; 30 points carried over, plus nothing from the achievement yet.
        assertEquals(30, plant().points)
        assertTrue(app.rewards.observeAchievements().first().any { it.id == "first_tree" })
    }

    @Test
    fun anEditedOrManualRecordEarnsNothingMore() = runBlocking {
        val session = recordPomodoro()
        engine.reconcile()
        val before = log().size
        app.sessions.update(session.copy(focusedMillis = session.focusedMillis * 3), FocusLink.None)
        app.sessions.record(session.copy(id = 0, runId = null, manual = true), FocusLink.None)
        engine.reconcile()
        assertEquals(before, log().size)
    }

    @Test
    fun aChoiceSwapsAnEmptyPlantButNotAGrowingOne() = runBlocking {
        engine.ensurePlant()
        engine.choose(Species.SUNFLOWER)
        assertEquals(Species.SUNFLOWER.key, plant().species)
        engine.choose(Species.LANTERN)
        assertEquals("locked", Species.SUNFLOWER.key, plant().species)
        app.rewards.award("test", RewardKind.FOCUS, 10)
        collectAll()
        engine.choose(Species.OAK)
        assertEquals(Species.SUNFLOWER.key, plant().species)
    }

    @Test
    fun nothingIsAwardedWhenRewardsAreOff() = runBlocking {
        app.settings.update { it.copy(rewards = it.rewards.copy(enabled = false)) }
        focus(20)
        assertTrue(log().isEmpty())
    }

    /** The timer delivers it again when the process died before everybody had it. */
    @Test
    fun anAbandonedFocusDeliveredTwiceWithersOnePlant() = runBlocking {
        val observer = app.rewardsModule.focusObservers.single()
        val event = FocusEvent.Abandoned(app.time.nowMillis(), TimerState(runId = "run-1"), 5 * 60_000L, reason = StopReason.USER)
        observer.onEvent(event)
        observer.onEvent(event)
        assertEquals(1, forest().size)
        observer.onEvent(event.copy(state = TimerState(runId = "run-2")))
        assertEquals(2, forest().size)
    }
}
