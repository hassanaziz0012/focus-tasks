package app.focustasks.feature.widgets

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.background
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import app.focustasks.R
import app.focustasks.core.ui.theme.colors
import app.focustasks.core.ui.theme.onBlack
import app.focustasks.core.ui.theme.supportsDynamicColor
import app.focustasks.data.settings.AppearanceSettings
import app.focustasks.data.settings.ThemeMode

/** The app's colours: wallpaper colours or the chosen scheme, following the app's light / dark / system choice. */
@Composable
fun WidgetTheme(appearance: AppearanceSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamic = appearance.dynamicColor && supportsDynamicColor
    if (dynamic && appearance.themeMode == ThemeMode.SYSTEM && !appearance.amoledBlack) {
        // Resource colours: they follow the wallpaper without a redraw.
        GlanceTheme(content = content)
    } else {
        val light = scheme(context, appearance, dark = appearance.themeMode == ThemeMode.DARK)
        val dark = scheme(context, appearance, dark = appearance.themeMode != ThemeMode.LIGHT)
        GlanceTheme(colors = ColorProviders(light = light, dark = dark), content = content)
    }
}

private fun scheme(context: Context, appearance: AppearanceSettings, dark: Boolean): ColorScheme {
    val base = if (appearance.dynamicColor && supportsDynamicColor) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        appearance.scheme.colors(dark)
    }
    return if (dark && appearance.amoledBlack) base.onBlack() else base
}

/** The rounded card every widget sits on. A tinted shape, so the corners are round on old Android too. */
@Composable
internal fun GlanceModifier.widgetCard(padding: Int = 12): GlanceModifier = fillMaxSize()
    .appWidgetBackground()
    .background(ImageProvider(R.drawable.widget_background), colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground))
    .padding(padding.dp)

internal fun Context.withNightMode(night: Boolean): Context {
    val config = Configuration(resources.configuration)
    val mode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
    return createConfigurationContext(config)
}
