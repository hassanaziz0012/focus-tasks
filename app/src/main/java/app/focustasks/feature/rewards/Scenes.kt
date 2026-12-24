package app.focustasks.feature.rewards

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.focustasks.core.ui.theme.LocalDarkTheme
import app.focustasks.domain.rewards.Species
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

/** One plant in a scene. */
data class ScenePlant(val id: Long, val species: Species, val withered: Boolean = false)

private class SceneColors(
    val skyTop: Color,
    val skyBottom: Color,
    val farHill: Color,
    val nearHill: Color,
    val meadowTop: Color,
    val meadowBottom: Color,
    val cloud: Color,
)

private val Day = SceneColors(
    Color(0xFF9FD4F2), Color(0xFFFDF0D2), Color(0xFFBBD9B8), Color(0xFF95C585), Color(0xFF8CC065), Color(0xFF5E9A4A),
    Color.White.copy(alpha = 0.85f),
)
private val Night = SceneColors(
    Color(0xFF0E1538), Color(0xFF3A356B), Color(0xFF2B3560), Color(0xFF243E55), Color(0xFF28504F), Color(0xFF183A38),
    Color(0xFF8D8AC0).copy(alpha = 0.28f),
)

/** Sky, hills and a meadow that begins at [horizon] (0..1 of the height). Sun by day, moon and stars by night. */
private fun DrawScope.drawLandscape(night: Boolean, horizon: Float) {
    val colors = if (night) Night else Day
    val w = size.width
    val h = size.height
    val unit = minOf(w, h)
    drawRect(Brush.verticalGradient(listOf(colors.skyTop, colors.skyBottom), endY = h * horizon))
    val orb = Offset(w * 0.83f, h * 0.17f)
    if (night) {
        val random = Random(42)
        repeat(36) {
            val at = Offset(random.nextFloat() * w, random.nextFloat() * h * horizon * 0.8f)
            drawCircle(Color.White.copy(alpha = 0.35f + random.nextFloat() * 0.55f), unit * (0.003f + random.nextFloat() * 0.005f), at)
        }
        drawCircle(Brush.radialGradient(listOf(Color(0x55DDE4FF), Color.Transparent), orb, unit * 0.2f), unit * 0.2f, orb)
        drawCircle(Color(0xFFF4EFD8), unit * 0.065f, orb)
        listOf(Offset(-0.02f, -0.012f) to 0.014f, Offset(0.022f, 0.02f) to 0.01f, Offset(0.012f, -0.03f) to 0.008f).forEach { (d, r) ->
            drawCircle(Color(0xFFDCD6BC), unit * r, orb + Offset(d.x * unit, d.y * unit))
        }
    } else {
        drawCircle(Brush.radialGradient(listOf(Color(0x99FFF2B0), Color.Transparent), orb, unit * 0.25f), unit * 0.25f, orb)
        drawCircle(Color(0xFFFFD75E), unit * 0.07f, orb)
        drawCircle(Color(0xFFFFE690), unit * 0.048f, orb)
    }
    cloud(Offset(w * 0.2f, h * 0.2f), unit * 0.07f, colors.cloud)
    cloud(Offset(w * 0.6f, h * 0.1f), unit * 0.045f, colors.cloud)

    fun hill(color: Color, from: Float, rise1: Float, rise2: Float) {
        val path = Path().apply {
            moveTo(0f, h * from)
            cubicTo(w * 0.18f, h * (from - rise1), w * 0.34f, h * (from - rise1), w * 0.52f, h * from)
            cubicTo(w * 0.68f, h * (from - rise2), w * 0.86f, h * (from - rise2), w, h * (from - 0.01f))
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path, color)
    }
    hill(colors.farHill, horizon - 0.02f, 0.14f, 0.09f)
    hill(colors.nearHill, horizon + 0.03f, 0.05f, 0.11f)
    val meadow = Path().apply {
        moveTo(0f, h * (horizon + 0.04f))
        cubicTo(w * 0.3f, h * (horizon - 0.02f), w * 0.65f, h * (horizon + 0.08f), w, h * (horizon + 0.01f))
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(meadow, Brush.verticalGradient(listOf(colors.meadowTop, colors.meadowBottom), startY = h * horizon, endY = h))

    val random = Random(9)
    val blade = if (night) Color(0xFF3B6B62) else Color(0xFF4F8C3E)
    repeat(28) {
        val x = random.nextFloat() * w
        val y = h * (horizon + 0.09f + random.nextFloat() * (0.9f - horizon))
        listOf(-0.012f, 0f, 0.012f).forEach { lean ->
            drawLine(blade, Offset(x, y), Offset(x + lean * unit, y - unit * 0.024f), unit * 0.005f, StrokeCap.Round)
        }
    }
    val petals = if (night) listOf(Color(0xFF9FB8D8), Color(0xFFB7A6DA)) else listOf(Color.White, Color(0xFFFFE27A), Color(0xFFF7A8BE))
    repeat(16) {
        val at = Offset(random.nextFloat() * w, h * (horizon + 0.09f + random.nextFloat() * (0.9f - horizon)))
        drawCircle(petals[it % petals.size], unit * 0.008f, at)
    }
}

private fun DrawScope.cloud(center: Offset, r: Float, color: Color) {
    val path = Path().apply {
        listOf(Triple(-1.2f, 0.25f, 0.7f), Triple(0f, 0f, 1f), Triple(1.2f, 0.2f, 0.75f)).forEach { (x, y, s) ->
            addOval(Rect(Offset(center.x + x * r, center.y + y * r), r * s))
        }
        addRoundRect(
            RoundRect(center.x - r * 1.8f, center.y + r * 0.25f, center.x + r * 1.85f, center.y + r * 0.95f, CornerRadius(r * 0.35f)),
        )
    }
    drawPath(path, color)
}

/** The plant that is growing now, large, on its own patch of meadow. */
@Composable
fun GardenScene(species: Species, growth: Float, modifier: Modifier = Modifier, withered: Boolean = false) {
    val night = LocalDarkTheme.current
    val shown by animateFloatAsState(growth.coerceIn(0f, 1f), MaterialTheme.motionScheme.slowSpatialSpec(), label = "growth")
    val description = plantDescription(LocalContext.current, species, growth, withered)
    Canvas(modifier.clipToBounds().semantics { contentDescription = description }) {
        drawLandscape(night, horizon = 0.66f)
        val base = Offset(size.width / 2, size.height * 0.87f)
        val height = minOf(size.height * 0.74f, size.width * 0.95f)
        // A patch of earth under the plant.
        drawOval(
            if (night) Color(0xFF3A3B4A) else Color(0xFFB68A5C),
            Offset(base.x - height * 0.27f, base.y - height * 0.04f),
            Size(height * 0.54f, height * 0.11f),
        )
        drawPlant(species, base, height, shown, Light(night), withered)
    }
}

/** Grown and withered plants, planted in rows that get smaller towards the back. */
@Composable
fun ForestScene(plants: List<ScenePlant>, description: String, modifier: Modifier = Modifier) {
    val night = LocalDarkTheme.current
    Canvas(modifier.clipToBounds().semantics { contentDescription = description }) {
        drawLandscape(night, horizon = 0.42f)
        if (plants.isEmpty()) return@Canvas
        val shown = plants.takeLast(MAX_PLANTS)
        val rows = ceil(sqrt(shown.size / 2.2f)).toInt().coerceIn(1, 5)
        val perRow = ceil(shown.size / rows.toFloat()).toInt()
        val slot = size.width / (perRow + 0.5f)
        val height = minOf(size.height * 0.52f, slot * 1.9f).coerceAtLeast(size.height * 0.22f)
        val air = if (night) Night.farHill else Day.farHill
        shown.chunked(perRow).forEachIndexed { row, inRow ->
            val depth = if (rows == 1) 1f else row / (rows - 1f)
            val scale = 0.72f + 0.28f * depth
            val y = size.height * if (rows == 1) 0.82f else 0.62f + 0.33f * depth
            val light = Light(night, haze = (1 - depth) * 0.22f, air = air)
            val random = Random(row * 31L + 7)
            // Centre short rows and shift every other one.
            val start = (size.width - slot * inRow.size) / 2 + if (row % 2 == 0) -slot * 0.12f else slot * 0.12f
            inRow.forEachIndexed { i, plant ->
                val x = start + slot * (i + 0.5f) + (random.nextFloat() - 0.5f) * slot * 0.3f
                val jitter = (random.nextFloat() - 0.5f) * size.height * 0.03f
                drawPlant(plant.species, Offset(x, y + jitter), height * scale, 1f, light, plant.withered)
            }
        }
    }
}

private const val MAX_PLANTS = 60

/** A single plant without scenery, for pickers and small spots. */
@Composable
fun PlantPicture(
    species: Species,
    growth: Float,
    modifier: Modifier = Modifier,
    withered: Boolean = false,
    /** Washes the plant into this one colour, for locked ones. */
    silhouette: Color? = null,
) {
    val night = LocalDarkTheme.current
    val description = plantDescription(LocalContext.current, species, growth, withered)
    Canvas(modifier.semantics { contentDescription = description }) {
        val height = minOf(size.height * 0.92f, size.width * 1.1f)
        val base = Offset(size.width / 2, size.height * 0.95f)
        val light = if (silhouette == null) Light(night) else Light(night, haze = 1f, air = silhouette)
        drawPlant(species, base, height, growth, light, withered)
    }
}
