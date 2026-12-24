package app.focustasks.feature.rewards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.core.AppContainer
import app.focustasks.core.todayFlow
import app.focustasks.data.db.PlantEntity
import app.focustasks.data.db.RewardEntryEntity
import app.focustasks.data.db.RewardKind
import app.focustasks.domain.rewards.LevelProgress
import app.focustasks.domain.rewards.RewardRules
import app.focustasks.domain.rewards.Species
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ForestPeriod { DAY, WEEK, MONTH }

/** The days of the period that is [back] periods before the one with [today]. */
fun ForestPeriod.range(today: LocalDate, back: Int, weekStart: DayOfWeek): Pair<LocalDate, LocalDate> = when (this) {
    ForestPeriod.DAY -> today.minusDays(back.toLong()).let { it to it }
    ForestPeriod.WEEK -> today.with(TemporalAdjusters.previousOrSame(weekStart)).minusWeeks(back.toLong()).let { it to it.plusDays(6) }
    ForestPeriod.MONTH -> today.withDayOfMonth(1).minusMonths(back.toLong()).let { it to it.plusMonths(1).minusDays(1) }
}

data class ForestUiState(
    /** Whether new points are earned. */
    val enabled: Boolean = true,
    val level: LevelProgress = LevelProgress.of(0),
    val streak: Int = 0,
    val pending: List<RewardEntryEntity> = emptyList(),
    val period: ForestPeriod = ForestPeriod.DAY,
    val back: Int = 0,
    val today: LocalDate = LocalDate.of(2000, 1, 1),
    val from: LocalDate = today,
    val plants: List<ScenePlant> = emptyList(),
) {
    val grownCount: Int get() = plants.count { !it.withered }
    val witheredCount: Int get() = plants.count { it.withered }
}

fun PlantEntity.toScene() = ScenePlant(id, Species.of(species), isWithered)

class ForestViewModel(private val container: AppContainer) : ViewModel() {
    private val engine = container.rewardsModule.engine
    private val rewards = container.rewards
    private val selection = MutableStateFlow(ForestPeriod.DAY to 0)

    val state = combine(
        rewards.observeCollectedPoints(),
        rewards.observeUncollected(),
        rewards.observeLog(2_000),
        rewards.observeForest(),
        combine(selection, container.settings.settings, container.todayFlow(), ::Triple),
    ) { points, pending, log, forest, (selected, settings, today) ->
        val (period, back) = selected
        val time = container.time
        val weekStart = settings.general.firstDayOfWeek()
        val (from, to) = period.range(today, back, weekStart)
        ForestUiState(
            enabled = settings.rewards.enabled,
            level = LevelProgress.of(points),
            streak = RewardRules.currentStreak(log.filter { it.kind == RewardKind.DAILY_USE }.map { it.day }, today),
            pending = pending,
            period = period,
            back = back,
            today = today,
            from = from,
            plants = forest.filter { plant -> plant.grownAt?.let { time.dayOf(it) in from..to } == true }
                .sortedBy { it.grownAt }
                .map { it.toScene() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForestUiState(today = container.time.today()))

    init {
        viewModelScope.launch {
            if (container.settings.settings.value.rewards.enabled) engine.ensurePlant()
        }
    }

    fun selectPeriod(period: ForestPeriod) = selection.update { period to 0 }
    fun step(periods: Int) = selection.update { (period, back) -> period to (back + periods).coerceAtLeast(0) }

    fun setEnabled(on: Boolean) {
        container.appScope.launch {
            container.settings.update { it.copy(rewards = it.rewards.copy(enabled = on)) }
            if (on) engine.ensurePlant()
        }
    }

    fun collect(entries: List<RewardEntryEntity>) {
        // Not in viewModelScope: leaving the screen must not lose a tap.
        container.appScope.launch { engine.collect(entries) }
    }
}
