package app.focustasks.feature.timer

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.core.view.WindowCompat
import app.focustasks.R
import app.focustasks.core.ui.theme.LocalDarkTheme
import app.focustasks.core.ui.theme.colors
import app.focustasks.data.settings.ThemeScheme
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Backgrounds of the timer, all drawn here. Each brings the colour scheme that reads well on it. [key] is stored in the
 * settings: never change it.
 */
enum class TimerBackground(
    val key: String,
    @param:StringRes val label: Int,
    val scheme: ThemeScheme,
    val dark: Boolean,
    internal val draw: DrawScope.() -> Unit,
) {
    DAWN("dawn", R.string.timer_background_dawn, ThemeScheme.ORCHID, dark = false, { drawDawn() }),
    DUSK("dusk", R.string.timer_background_dusk, ThemeScheme.ORCHID, dark = true, { drawDusk() }),
    AURORA("aurora", R.string.timer_background_aurora, ThemeScheme.FERN, dark = true, { drawAurora() }),
    HILLS("hills", R.string.timer_background_hills, ThemeScheme.FERN, dark = false, { drawHills() }),
    SEA("sea", R.string.timer_background_sea, ThemeScheme.LAGOON, dark = true, { drawSea() }),
    DUNES("dunes", R.string.timer_background_dunes, ThemeScheme.MARIGOLD, dark = false, { drawDunes() }),
    ;

    companion object {
        /** Null for "none" and for keys of a newer version. */
        fun of(key: String): TimerBackground? = entries.firstOrNull { it.key == key }
    }
}

/** Puts [content] on the chosen background, in colours that fit it. "none" keeps the app's theme. */
@Composable
fun TimerBackdrop(key: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val background = TimerBackground.of(key)
    if (background == null) {
        Surface(modifier, color = MaterialTheme.colorScheme.surface, content = content)
        return
    }
    val scheme = background.scheme.colors(background.dark)
    SystemBarIcons(light = background.dark)
    CompositionLocalProvider(LocalDarkTheme provides background.dark) {
        MaterialTheme(
            // Bars and scaffolds let the picture through; cards and dialogs keep their own surface.
            colorScheme = scheme.copy(background = Color.Transparent, surface = Color.Transparent),
        ) {
            Box(modifier) {
                BackgroundPicture(background, Modifier.fillMaxSize())
                CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onSurface, content = content)
            }
        }
    }
}

@Composable
fun BackgroundPicture(background: TimerBackground, modifier: Modifier = Modifier) {
    Canvas(modifier.clipToBounds()) { background.draw(this) }
}

/** The status bar follows the picture instead of the app's theme for as long as the picture is on screen. */
@Composable
private fun SystemBarIcons(light: Boolean) {
    val activity: Activity = LocalActivity.current ?: return
    val appIsDark = LocalDarkTheme.current
    DisposableEffect(activity, light, appIsDark) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.isAppearanceLightStatusBars = !light
        onDispose { bars.isAppearanceLightStatusBars = !appIsDark }
    }
}

private fun DrawScope.sky(top: Color, middle: Color, bottom: Color) = drawRect(Brush.verticalGradient(listOf(top, middle, bottom)))

private fun DrawScope.glow(color: Color, x: Float, y: Float, radius: Float) {
    val at = Offset(size.width * x, size.height * y)
    val length = size.maxDimension * radius
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, length), length, at)
}

/** Everything below a wavy line. [y] and [height] are parts of the screen height, [waves] fit in its width. */
private fun DrawScope.ridge(color: Color, y: Float, height: Float, waves: Float, shift: Float) {
    val path = Path().apply {
        moveTo(0f, size.height)
        val steps = 48
        for (step in 0..steps) {
            val x = step / steps.toFloat()
            val angle = (x * waves + shift) * 2 * PI
            val wave = (sin(angle) + 0.4 * sin(angle * 2.3 + shift * 9)) / 1.4
            lineTo(size.width * x, size.height * (y - height * wave.toFloat()))
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.stars(count: Int, below: Float, seed: Int) {
    val random = Random(seed)
    repeat(count) {
        drawCircle(
            Color.White.copy(alpha = 0.25f + random.nextFloat() * 0.6f),
            radius = size.minDimension * (0.0012f + random.nextFloat() * 0.002f),
            center = Offset(size.width * random.nextFloat(), size.height * below * random.nextFloat()),
        )
    }
}

private fun DrawScope.drawDawn() {
    sky(Color(0xFFE6DCF7), Color(0xFFFBDDE3), Color(0xFFFFE6CF))
    glow(Color(0xCCFFF4DC), 0.5f, 0.95f, 0.5f)
    glow(Color(0x88D9C6F5), 0.05f, 0.1f, 0.45f)
    glow(Color(0x88FFC9C9), 1f, 0.4f, 0.4f)
}

private fun DrawScope.drawDusk() {
    sky(Color(0xFF191536), Color(0xFF3B2154), Color(0xFF6D3159))
    glow(Color(0x99C75B62), 0.75f, 1.05f, 0.45f)
    glow(Color(0x55708BE0), 0.1f, 0.15f, 0.45f)
    stars(50, 0.35f, 4)
}

private fun DrawScope.drawAurora() {
    sky(Color(0xFF06121C), Color(0xFF0A2430), Color(0xFF0D2B2B))
    stars(90, 0.8f, 11)
    // Curtains of light: thin strips whose brightness wanders.
    listOf(Triple(0.30f, Color(0xFF4BE3A2), 0.2f), Triple(0.44f, Color(0xFF3FB8C9), 0.55f), Triple(0.2f, Color(0xFF9A7BE8), 0.8f)).forEach { (top, color, shift) ->
        val strips = 90
        repeat(strips) { strip ->
            val x = strip / strips.toFloat()
            val y = top + 0.06f * sin((x * 1.6f + shift) * 2 * PI).toFloat()
            val alpha = 0.13f + 0.1f * sin((x * 3.1f + shift * 2) * 2 * PI).toFloat()
            val start = Offset(size.width * x, size.height * (y - 0.2f))
            val height = size.height * 0.34f
            drawRect(
                Brush.verticalGradient(
                    0f to color.copy(alpha = 0f), 0.75f to color.copy(alpha = alpha), 1f to color.copy(alpha = 0f),
                    startY = start.y, endY = start.y + height,
                ),
                start,
                androidx.compose.ui.geometry.Size(size.width / strips + 1f, height),
            )
        }
    }
    ridge(Color(0xFF071A1C), 0.9f, 0.03f, 1.3f, 0.1f)
    ridge(Color(0xFF051214), 0.95f, 0.02f, 2.1f, 0.6f)
}

private fun DrawScope.drawHills() {
    sky(Color(0xFFD5EBF2), Color(0xFFEDF5E1), Color(0xFFFAF3D4))
    drawCircle(Color(0xFFFFF7DA), size.minDimension * 0.11f, Offset(size.width * 0.8f, size.height * 0.16f))
    glow(Color(0x99FFF7DA), 0.8f, 0.16f, 0.25f)
    ridge(Color(0xFFC9E0CB), 0.66f, 0.035f, 1.2f, 0.15f)
    ridge(Color(0xFFB0D3AE), 0.75f, 0.03f, 0.9f, 0.55f)
    ridge(Color(0xFF97C48F), 0.84f, 0.03f, 1.4f, 0.8f)
    ridge(Color(0xFF7FB47A), 0.93f, 0.02f, 1.1f, 0.3f)
}

private fun DrawScope.drawSea() {
    sky(Color(0xFF0B1730), Color(0xFF14324E), Color(0xFF1D4F66))
    stars(60, 0.45f, 7)
    val moon = Offset(size.width * 0.22f, size.height * 0.15f)
    glow(Color(0x55DCEBFF), 0.22f, 0.15f, 0.22f)
    drawCircle(Color(0xFFE9F0F7), size.minDimension * 0.06f, moon)
    ridge(Color(0xFF17455C), 0.68f, 0.008f, 3f, 0.1f)
    ridge(Color(0xFF133B51), 0.76f, 0.012f, 2.4f, 0.45f)
    ridge(Color(0xFF0F3045), 0.85f, 0.014f, 2f, 0.7f)
    ridge(Color(0xFF0B2437), 0.94f, 0.015f, 1.6f, 0.2f)
}

private fun DrawScope.drawDunes() {
    sky(Color(0xFFFBE9CC), Color(0xFFFCE0BC), Color(0xFFF9D2A9))
    drawCircle(Color(0xFFFFF6E3), size.minDimension * 0.13f, Offset(size.width * 0.28f, size.height * 0.2f))
    ridge(Color(0xFFF3C596), 0.7f, 0.04f, 0.8f, 0.35f)
    ridge(Color(0xFFEBB57F), 0.79f, 0.04f, 0.7f, 0.9f)
    ridge(Color(0xFFE0A36A), 0.89f, 0.03f, 0.9f, 0.6f)
}
