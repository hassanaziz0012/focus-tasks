package app.focustasks.data.settings

import kotlinx.serialization.Serializable

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class ThemeScheme { MARIGOLD, FERN, LAGOON, IRIS, ORCHID, GRAPHITE }

@Serializable
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Pure black surfaces in dark mode. */
    val amoledBlack: Boolean = false,
    /** Wallpaper colours on Android 12+. Wins over [scheme]; choosing a scheme turns it off. */
    val dynamicColor: Boolean = true,
    val scheme: ThemeScheme = ThemeScheme.MARIGOLD,
)
