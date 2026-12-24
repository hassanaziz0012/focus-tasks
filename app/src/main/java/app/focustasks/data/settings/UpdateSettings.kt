package app.focustasks.data.settings

import kotlinx.serialization.Serializable

@Serializable
data class UpdateSettings(
    val autoCheck: Boolean = true,
    val skippedVersion: String? = null,
)
