package app.focustasks.data.settings

import kotlinx.serialization.Serializable

@Serializable
data class RewardSettings(
    val enabled: Boolean = true,
    /** Species to plant when the current plant is grown; null picks one. */
    val nextSpecies: String? = null,
)
