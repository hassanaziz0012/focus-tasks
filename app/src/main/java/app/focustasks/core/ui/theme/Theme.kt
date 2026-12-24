package app.focustasks.core.ui.theme

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.focustasks.data.settings.AppearanceSettings
import app.focustasks.data.settings.ThemeMode
import app.focustasks.data.settings.ThemeScheme

/** Whether the current theme is dark, which is not always what the system says. */
val LocalDarkTheme: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
val supportsDynamicColor: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun FocusTasksTheme(
    appearance: AppearanceSettings = AppearanceSettings(dynamicColor = false),
    content: @Composable () -> Unit,
) {
    val dark = appearance.isDark(isSystemInDarkTheme())
    val context = LocalContext.current
    val scheme = when {
        appearance.dynamicColor && supportsDynamicColor ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        else -> appearance.scheme.colors(dark)
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialExpressiveTheme(
            colorScheme = if (dark && appearance.amoledBlack) scheme.onBlack() else scheme,
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            content = content,
        )
    }
}

fun AppearanceSettings.isDark(systemDark: Boolean): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** The fixed colours of a scheme, also for its preview in the theme picker and for widgets. */
fun ThemeScheme.colors(dark: Boolean): ColorScheme = when (this) {
    ThemeScheme.MARIGOLD -> if (dark) MarigoldDark else MarigoldLight
    ThemeScheme.FERN -> if (dark) FernDark else FernLight
    ThemeScheme.LAGOON -> if (dark) LagoonDark else LagoonLight
    ThemeScheme.IRIS -> if (dark) IrisDark else IrisLight
    ThemeScheme.ORCHID -> if (dark) OrchidDark else OrchidLight
    ThemeScheme.GRAPHITE -> if (dark) GraphiteDark else GraphiteLight
}

/** Black background; containers move down one step so that cards still stand out. */
fun ColorScheme.onBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = surfaceContainerLowest,
    surfaceContainer = surfaceContainerLow,
    surfaceContainerHigh = surfaceContainer,
    surfaceContainerHighest = surfaceContainerHigh,
)
