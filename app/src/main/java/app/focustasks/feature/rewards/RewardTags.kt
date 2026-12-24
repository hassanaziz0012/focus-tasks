package app.focustasks.feature.rewards

import app.focustasks.domain.rewards.Species

object RewardTags {
    const val GARDEN = "garden_list"
    const val COLLECT_ALL = "garden_collect_all"
    const val SESSION_PLANT = "session_plant"
    const val LEVEL = "garden_level"
    const val PLANT_POINTS = "garden_points"
    const val FOREST_COUNT = "forest_count"
    const val PREVIOUS = "forest_previous"
    const val NEXT = "forest_next"
    const val OPEN_SPECIES = "open_species"
    const val OPEN_LOG = "open_reward_log"
    const val OPEN_ACHIEVEMENTS = "open_achievements"
    const val ENABLED = "garden_enabled"
    const val LOG = "reward_log"
    fun drop(entryId: Long) = "drop_$entryId"
    fun species(species: Species) = "species_${species.key}"
}
