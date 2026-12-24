package app.focustasks.data.settings

import kotlinx.serialization.Serializable

/** Sounds are keys of the catalogue in `feature/sound`. [SILENT] plays nothing. */
@Serializable
data class SoundSettings(
    val focusEndSound: String = "default",
    val breakEndSound: String = "default",
    /** 0..1 */
    val alarmVolume: Float = 0.8f,
    val vibrate: Boolean = true,
    /** White noise during focus; null is off. */
    val ambientSound: String? = null,
    val ambientVolume: Float = 0.5f,
    val ambientDuringBreaks: Boolean = false,
) {
    companion object {
        const val SILENT = "silent"
    }
}
