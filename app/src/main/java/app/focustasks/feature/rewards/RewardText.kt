package app.focustasks.feature.rewards

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.focustasks.R
import app.focustasks.data.db.RewardEntryEntity
import app.focustasks.data.db.RewardKind
import app.focustasks.domain.rewards.Achievement
import app.focustasks.domain.rewards.GrowthStage
import app.focustasks.domain.rewards.Species

val Species.nameRes: Int
    @StringRes get() = when (this) {
        Species.OAK -> R.string.species_oak
        Species.SUNFLOWER -> R.string.species_sunflower
        Species.PINE -> R.string.species_pine
        Species.CACTUS -> R.string.species_cactus
        Species.BIRCH -> R.string.species_birch
        Species.CHERRY -> R.string.species_cherry
        Species.MAPLE -> R.string.species_maple
        Species.WILLOW -> R.string.species_willow
        Species.LANTERN -> R.string.species_lantern
    }

val GrowthStage.nameRes: Int
    @StringRes get() = when (this) {
        GrowthStage.SEED -> R.string.stage_seed
        GrowthStage.SPROUT -> R.string.stage_sprout
        GrowthStage.SAPLING -> R.string.stage_sapling
        GrowthStage.YOUNG -> R.string.stage_young
        GrowthStage.GROWN -> R.string.stage_grown
    }

internal fun plantDescription(context: Context, species: Species, growth: Float, withered: Boolean): String {
    val name = context.getString(species.nameRes)
    return if (withered) {
        context.getString(R.string.plant_withered_description, name)
    } else {
        context.getString(R.string.plant_description, name, context.getString(GrowthStage.of(growth).nameRes))
    }
}

val Achievement.nameRes: Int
    @StringRes get() = when (this) {
        Achievement.FIRST_FOCUS -> R.string.achievement_first_focus
        Achievement.POMODOROS_25 -> R.string.achievement_pomodoros_25
        Achievement.POMODOROS_100 -> R.string.achievement_pomodoros_100
        Achievement.HOURS_10 -> R.string.achievement_hours_10
        Achievement.HOURS_100 -> R.string.achievement_hours_100
        Achievement.TASKS_10 -> R.string.achievement_tasks_10
        Achievement.TASKS_100 -> R.string.achievement_tasks_100
        Achievement.STREAK_3 -> R.string.achievement_streak_3
        Achievement.STREAK_7 -> R.string.achievement_streak_7
        Achievement.STREAK_30 -> R.string.achievement_streak_30
        Achievement.FIRST_TREE -> R.string.achievement_first_tree
        Achievement.TREES_10 -> R.string.achievement_trees_10
        Achievement.SPECIES_5 -> R.string.achievement_species_5
        Achievement.HABITS_30 -> R.string.achievement_habits_30
    }

val Achievement.icon: Int
    @DrawableRes get() = when (this) {
        Achievement.FIRST_FOCUS -> R.drawable.ic_timer
        Achievement.POMODOROS_25, Achievement.POMODOROS_100 -> R.drawable.ic_bolt
        Achievement.HOURS_10, Achievement.HOURS_100 -> R.drawable.ic_hourglass_top
        Achievement.TASKS_10, Achievement.TASKS_100 -> R.drawable.ic_task_alt
        Achievement.STREAK_3, Achievement.STREAK_7, Achievement.STREAK_30 -> R.drawable.ic_local_fire_department
        Achievement.FIRST_TREE -> R.drawable.ic_park
        Achievement.TREES_10 -> R.drawable.ic_forest
        Achievement.SPECIES_5 -> R.drawable.ic_eco
        Achievement.HABITS_30 -> R.drawable.ic_repeat
    }

val RewardKind.icon: Int
    @DrawableRes get() = when (this) {
        RewardKind.FOCUS -> R.drawable.ic_timer
        RewardKind.TASK_COMPLETED -> R.drawable.ic_task_alt
        RewardKind.DAILY_USE -> R.drawable.ic_wb_sunny
        RewardKind.STREAK -> R.drawable.ic_local_fire_department
        RewardKind.GOAL -> R.drawable.ic_target
        RewardKind.HABIT -> R.drawable.ic_repeat
        RewardKind.ACHIEVEMENT -> R.drawable.ic_trophy
    }

/** "Focus session", "3 days in a row"... and what it was for, if anything. */
fun rewardTitle(context: Context, entry: RewardEntryEntity): Pair<String, String?> {
    val detail = entry.label.takeIf { it.isNotBlank() }
    return when (entry.kind) {
        RewardKind.FOCUS -> context.getString(R.string.reward_focus) to detail
        RewardKind.TASK_COMPLETED -> context.getString(R.string.reward_task) to detail
        RewardKind.DAILY_USE -> context.getString(R.string.reward_daily) to null
        RewardKind.STREAK -> context.getString(R.string.reward_streak, entry.label.toIntOrNull() ?: 0) to null
        RewardKind.GOAL -> context.getString(R.string.reward_goal) to null
        RewardKind.HABIT -> context.getString(R.string.reward_habit) to detail
        RewardKind.ACHIEVEMENT -> context.getString(R.string.reward_achievement) to
            Achievement.entries.firstOrNull { it.id == entry.label }?.let { context.getString(it.nameRes) }
    }
}
