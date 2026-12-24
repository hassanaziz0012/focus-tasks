package app.focustasks.feature.rewards

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import app.focustasks.domain.rewards.GrowthStage
import app.focustasks.domain.rewards.Species
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Our own illustrations, drawn from layered shapes. Sizes are fractions of the height of a grown plant.

/** How to light a plant: at night colours cool down, far rows fade into the air, locked ones into one colour. */
internal class Light(val night: Boolean, private val haze: Float = 0f, private val air: Color = Color.Transparent) {
    fun of(color: Color): Color {
        val lit = if (night) lerp(color, NightShade, 0.34f) else color
        return if (haze > 0f) lerp(lit, air, haze).copy(alpha = color.alpha) else lit
    }

    private companion object {
        val NightShade = Color(0xFF14204A)
    }
}

private class Leaves(val dark: Color, val mid: Color, val light: Color)

private val OakLeaves = Leaves(Color(0xFF2F6B3D), Color(0xFF4C9150), Color(0xFF83BC63))
private val PineLeaves = Leaves(Color(0xFF17514A), Color(0xFF267265), Color(0xFF4F9C84))
private val BirchLeaves = Leaves(Color(0xFF7E9A2E), Color(0xFFAFC444), Color(0xFFDCE272))
private val CherryLeaves = Leaves(Color(0xFFC75F86), Color(0xFFEC8FAE), Color(0xFFFFC3D5))
private val MapleLeaves = Leaves(Color(0xFFA83A25), Color(0xFFDD6330), Color(0xFFF7A440))
private val WillowLeaves = Leaves(Color(0xFF4F7F45), Color(0xFF7FA952), Color(0xFFB4CE6D))
private val LanternLeaves = Leaves(Color(0xFF2B4A74), Color(0xFF3C7391), Color(0xFF62A9A6))
private val Bark = Color(0xFF7A5238)
private val BarkShade = Color(0xFF5A3A2A)

/**
 * Draws [species] standing on [base]. [height] is the height of the grown plant, [growth] 0..1 goes from a seed
 * to the full plant, which alone carries fruit or blossoms.
 */
internal fun DrawScope.drawPlant(
    species: Species,
    base: Offset,
    height: Float,
    growth: Float,
    light: Light,
    withered: Boolean = false,
) {
    val stage = GrowthStage.of(growth)
    val shadow = if (stage <= GrowthStage.SPROUT) 0.14f else 0.12f + 0.2f * growth.coerceAtMost(1f)
    drawOval(
        Color.Black.copy(alpha = 0.16f),
        topLeft = Offset(base.x - height * shadow, base.y - height * 0.035f),
        size = Size(height * shadow * 2, height * 0.07f),
    )
    when {
        withered -> drawWithered(base, height * (0.45f + 0.4f * growth.coerceIn(0f, 1f)), light)
        stage == GrowthStage.SEED -> drawSeed(base, height, growth, light)
        stage == GrowthStage.SPROUT -> drawSprout(base, height, growth, light)
        else -> {
            val grown = stage == GrowthStage.GROWN
            val size = height * (0.42f + 0.58f * ((growth - 0.08f) / 0.92f).coerceIn(0f, 1f))
            when (species) {
                Species.OAK -> oak(base, size, grown, light)
                Species.SUNFLOWER -> sunflower(base, size, stage, light)
                Species.PINE -> pine(base, size, stage, light)
                Species.CACTUS -> cactus(base, size, stage, light)
                Species.BIRCH -> birch(base, size, light)
                Species.CHERRY -> cherry(base, size, stage, light)
                Species.MAPLE -> maple(base, size, grown, light)
                Species.WILLOW -> willow(base, size, light)
                Species.LANTERN -> lantern(base, size, stage, light)
            }
        }
    }
}

/** Position relative to the base: x to the right and y upwards, in fractions of [h]. */
private fun Offset.at(h: Float, x: Float, y: Float) = Offset(this.x + x * h, this.y - y * h)

/** A trunk that narrows towards the top and leans by [lean]; the right side is in shade. */
private fun DrawScope.trunk(base: Offset, h: Float, top: Float, width: Float, lean: Float, color: Color, shade: Color) {
    fun side(left: Float, right: Float) = Path().apply {
        val a = base.at(h, left, 0f)
        moveTo(a.x, a.y)
        val c1 = base.at(h, left * 0.45f, top * 0.25f)
        val e1 = base.at(h, lean + left * 0.4f, top)
        quadraticTo(c1.x, c1.y, e1.x, e1.y)
        val e2 = base.at(h, lean + right * 0.4f, top)
        lineTo(e2.x, e2.y)
        val c2 = base.at(h, right * 0.45f, top * 0.25f)
        val d = base.at(h, right, 0f)
        quadraticTo(c2.x, c2.y, d.x, d.y)
        close()
    }
    drawPath(side(-width, width), color)
    drawPath(side(width * 0.15f, width), shade)
}

private fun DrawScope.limb(from: Offset, control: Offset, to: Offset, color: Color, width: Float) {
    val path = Path().apply {
        moveTo(from.x, from.y)
        quadraticTo(control.x, control.y, to.x, to.y)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
}

/** A rounded crown: the shade first, then the lit body moved up and left, then highlights and single leaves. */
private fun DrawScope.crown(
    base: Offset,
    h: Float,
    blobs: List<Triple<Float, Float, Float>>,
    leaves: Leaves,
    light: Light,
    seed: Int,
) {
    blobs.forEach { (x, y, r) -> drawCircle(light.of(leaves.dark), r * h, base.at(h, x, y)) }
    blobs.forEach { (x, y, r) -> drawCircle(light.of(leaves.mid), r * h * 0.86f, base.at(h, x - r * 0.1f, y + r * 0.12f)) }
    blobs.sortedByDescending { it.second }.take((blobs.size + 1) / 2).forEach { (x, y, r) ->
        drawCircle(light.of(leaves.light).copy(alpha = 0.7f), r * h * 0.48f, base.at(h, x - r * 0.28f, y + r * 0.34f))
    }
    val random = Random(seed)
    blobs.forEach { (x, y, r) ->
        repeat(7) {
            val angle = random.nextFloat() * 2 * PI.toFloat()
            val distance = random.nextFloat() * r * 0.85f
            val dx = cos(angle) * distance
            val dy = sin(angle) * distance
            val color = if (dy - dx > 0) leaves.light else leaves.dark
            leaf(base.at(h, x + dx, y + dy), h * 0.022f, random.nextFloat() * 180f, light.of(color).copy(alpha = 0.8f))
        }
    }
}

private fun DrawScope.leaf(center: Offset, radius: Float, degrees: Float, color: Color) {
    rotate(degrees, center) {
        drawOval(color, Offset(center.x - radius, center.y - radius * 0.55f), Size(radius * 2, radius * 1.1f))
    }
}

/** A pointed leaf from [from] to [to], with a midrib. */
private fun DrawScope.blade(from: Offset, to: Offset, bulge: Float, color: Color, rib: Color) {
    val mid = Offset((from.x + to.x) / 2, (from.y + to.y) / 2)
    val normal = Offset(-(to.y - from.y), to.x - from.x) * bulge
    val path = Path().apply {
        moveTo(from.x, from.y)
        quadraticTo(mid.x + normal.x, mid.y + normal.y, to.x, to.y)
        quadraticTo(mid.x - normal.x, mid.y - normal.y, from.x, from.y)
    }
    drawPath(path, color)
    val end = Offset(from.x + (to.x - from.x) * 0.75f, from.y + (to.y - from.y) * 0.75f)
    drawLine(rib, from, end, (to - from).getDistance() * 0.04f, StrokeCap.Round)
}

private fun DrawScope.drawSeed(base: Offset, h: Float, growth: Float, light: Light) {
    drawArc(light.of(Color(0xFF8A5F41)), 180f, 180f, true, base.at(h, -0.13f, 0.075f), Size(h * 0.26f, h * 0.15f))
    drawArc(light.of(Color(0xFFA2764F)), 180f, 110f, true, base.at(h, -0.1f, 0.066f), Size(h * 0.17f, h * 0.12f))
    val seed = base.at(h, 0f, 0.095f)
    rotate(-24f, seed) {
        drawOval(light.of(Color(0xFFD9A45B)), Offset(seed.x - h * 0.036f, seed.y - h * 0.048f), Size(h * 0.072f, h * 0.096f))
        drawOval(light.of(Color(0xFFF3CE8C)), Offset(seed.x - h * 0.022f, seed.y - h * 0.038f), Size(h * 0.028f, h * 0.045f))
    }
    if (growth > 0.02f) {
        limb(base.at(h, 0.01f, 0.13f), base.at(h, 0f, 0.17f), base.at(h, 0.035f, 0.18f), light.of(Color(0xFF7FB857)), h * 0.016f)
    }
}

private fun DrawScope.drawSprout(base: Offset, h: Float, growth: Float, light: Light) {
    val t = ((growth - 0.08f) / 0.17f).coerceIn(0f, 1f)
    val top = 0.16f + 0.12f * t
    drawArc(light.of(Color(0xFF8A5F41)), 180f, 180f, true, base.at(h, -0.12f, 0.05f), Size(h * 0.24f, h * 0.1f))
    limb(base.at(h, 0f, 0.02f), base.at(h, 0.025f, top * 0.6f), base.at(h, 0f, top), light.of(Color(0xFF5E9B46)), h * 0.028f)
    val from = base.at(h, 0f, top)
    val spread = 0.13f + 0.05f * t
    blade(from, base.at(h, -spread, top + 0.08f), 0.34f, light.of(Color(0xFF6FB153)), light.of(Color(0xFFBDE097)))
    blade(from, base.at(h, spread, top + 0.11f), 0.34f, light.of(Color(0xFF8CC763)), light.of(Color(0xFFD3EBA9)))
}

private fun DrawScope.oak(base: Offset, h: Float, grown: Boolean, light: Light) {
    trunk(base, h, 0.5f, 0.085f, 0f, light.of(Bark), light.of(BarkShade))
    limb(base.at(h, 0f, 0.3f), base.at(h, -0.08f, 0.42f), base.at(h, -0.2f, 0.5f), light.of(Bark), h * 0.04f)
    limb(base.at(h, 0.01f, 0.36f), base.at(h, 0.1f, 0.44f), base.at(h, 0.19f, 0.54f), light.of(BarkShade), h * 0.035f)
    crown(
        base, h,
        listOf(
            Triple(-0.24f, 0.55f, 0.16f), Triple(0.24f, 0.57f, 0.16f), Triple(0.02f, 0.56f, 0.19f),
            Triple(-0.16f, 0.72f, 0.18f), Triple(0.16f, 0.73f, 0.17f), Triple(0.0f, 0.82f, 0.17f),
        ),
        OakLeaves, light, seed = 3,
    )
    if (grown) {
        listOf(-0.22f to 0.56f, 0.12f to 0.66f, 0.27f to 0.52f, -0.04f to 0.79f).forEach { (x, y) ->
            val c = base.at(h, x, y)
            drawOval(light.of(Color(0xFFDB9A43)), Offset(c.x - h * 0.022f, c.y - h * 0.01f), Size(h * 0.044f, h * 0.058f))
            drawArc(light.of(Color(0xFF7C4E28)), 180f, 180f, true, Offset(c.x - h * 0.027f, c.y - h * 0.026f), Size(h * 0.054f, h * 0.042f))
        }
    }
}

private fun DrawScope.pine(base: Offset, h: Float, stage: GrowthStage, light: Light) {
    trunk(base, h, 0.24f, 0.055f, 0f, light.of(Bark), light.of(BarkShade))
    // Tiers from the bottom up: lower edge, half width, height.
    val tiers = listOf(Triple(0.16f, 0.32f, 0.3f), Triple(0.33f, 0.27f, 0.28f), Triple(0.5f, 0.21f, 0.26f), Triple(0.66f, 0.15f, 0.34f))
    tiers.forEach { (y, w, tall) ->
        fun tier(side: Float) = Path().apply {
            val apex = base.at(h, 0f, y + tall)
            moveTo(apex.x, apex.y)
            val c = base.at(h, side * w * 0.42f, y + tall * 0.42f)
            val tip = base.at(h, side * w, y)
            quadraticTo(c.x, c.y, tip.x, tip.y)
            val scallop = base.at(h, side * w * 0.68f, y + 0.055f)
            val inner = base.at(h, side * w * 0.42f, y + 0.005f)
            quadraticTo(scallop.x, scallop.y, inner.x, inner.y)
            val last = base.at(h, side * w * 0.18f, y + 0.055f)
            val middle = base.at(h, 0f, y - 0.008f)
            quadraticTo(last.x, last.y, middle.x, middle.y)
            close()
        }
        drawPath(tier(-1f), light.of(PineLeaves.mid))
        drawPath(tier(1f), light.of(PineLeaves.dark))
        limb(
            base.at(h, -0.015f, y + tall * 0.75f), base.at(h, -w * 0.3f, y + tall * 0.35f), base.at(h, -w * 0.62f, y + 0.07f),
            light.of(PineLeaves.light).copy(alpha = 0.8f), h * 0.018f,
        )
    }
    if (stage == GrowthStage.GROWN) {
        listOf(-0.16f to 0.19f, 0.17f to 0.34f, -0.08f to 0.51f).forEach { (x, y) ->
            val c = base.at(h, x, y)
            drawOval(light.of(Color(0xFFB98552)), Offset(c.x - h * 0.022f, c.y), Size(h * 0.044f, h * 0.075f))
            drawOval(light.of(Color(0xFF8A5C37)), Offset(c.x - h * 0.008f, c.y + h * 0.012f), Size(h * 0.026f, h * 0.05f))
        }
    }
}

private fun DrawScope.birch(base: Offset, h: Float, light: Light) {
    val white = light.of(Color(0xFFF1ECE0))
    val grey = light.of(Color(0xFFCBC4B6))
    val mark = light.of(Color(0xFF4A453F))
    limb(base.at(h, -0.1f, 0f), base.at(h, -0.17f, 0.3f), base.at(h, -0.2f, 0.56f), grey, h * 0.032f)
    trunk(base, h, 0.72f, 0.05f, 0.03f, white, grey)
    limb(base.at(h, 0.02f, 0.45f), base.at(h, 0.1f, 0.54f), base.at(h, 0.16f, 0.62f), grey, h * 0.022f)
    listOf(0.08f to -0.03f, 0.17f to 0.0f, 0.27f to -0.015f, 0.37f to 0.012f, 0.47f to 0.0f).forEachIndexed { i, (y, x) ->
        val length = if (i % 2 == 0) 0.035f else 0.025f
        drawLine(mark, base.at(h, x - length / 2 + 0.008f, y), base.at(h, x + length / 2 + 0.008f, y + 0.006f), h * 0.013f, StrokeCap.Round)
    }
    crown(
        base, h,
        listOf(
            Triple(-0.22f, 0.57f, 0.11f), Triple(-0.14f, 0.67f, 0.12f), Triple(0.17f, 0.64f, 0.13f),
            Triple(0.05f, 0.73f, 0.15f), Triple(-0.06f, 0.85f, 0.12f), Triple(0.11f, 0.86f, 0.11f), Triple(0.03f, 0.94f, 0.08f),
        ),
        BirchLeaves, light, seed = 7,
    )
}

private fun DrawScope.cherry(base: Offset, h: Float, stage: GrowthStage, light: Light) {
    val bark = light.of(Color(0xFF6E4548))
    val shade = light.of(Color(0xFF4F2F35))
    trunk(base, h, 0.42f, 0.085f, -0.06f, bark, shade)
    limb(base.at(h, -0.05f, 0.38f), base.at(h, -0.14f, 0.5f), base.at(h, -0.29f, 0.55f), bark, h * 0.045f)
    limb(base.at(h, -0.05f, 0.4f), base.at(h, 0.04f, 0.52f), base.at(h, 0.2f, 0.63f), shade, h * 0.045f)
    val young = stage < GrowthStage.YOUNG
    crown(
        base, h,
        listOf(
            Triple(-0.31f, 0.6f, 0.13f), Triple(-0.15f, 0.68f, 0.17f), Triple(0.07f, 0.73f, 0.19f),
            Triple(0.27f, 0.65f, 0.14f), Triple(-0.05f, 0.83f, 0.14f), Triple(0.19f, 0.81f, 0.12f),
        ),
        if (young) OakLeaves else CherryLeaves, light, seed = 11,
    )
    if (stage == GrowthStage.GROWN) {
        listOf(-0.3f to 0.62f, -0.12f to 0.74f, 0.1f to 0.68f, 0.26f to 0.7f, 0.02f to 0.86f, -0.2f to 0.58f).forEach { (x, y) ->
            blossom(base.at(h, x, y), h * 0.022f, light.of(Color(0xFFFFEAF0)), light.of(Color(0xFFD9577F)))
        }
        listOf(0.33f to 0.24f, -0.34f to 0.33f, 0.2f to 0.05f, -0.24f to 0.02f, 0.38f to 0.42f).forEachIndexed { i, (x, y) ->
            leaf(base.at(h, x, y), h * 0.022f, i * 47f, light.of(CherryLeaves.mid))
        }
    }
}

private fun DrawScope.blossom(center: Offset, r: Float, petal: Color, heart: Color) {
    repeat(5) {
        val a = it * 2 * PI.toFloat() / 5 - PI.toFloat() / 2
        drawCircle(petal, r * 0.72f, Offset(center.x + cos(a) * r, center.y + sin(a) * r))
    }
    drawCircle(heart, r * 0.55f, center)
}

private fun DrawScope.maple(base: Offset, h: Float, grown: Boolean, light: Light) {
    trunk(base, h, 0.48f, 0.075f, 0.01f, light.of(Bark), light.of(BarkShade))
    limb(base.at(h, 0f, 0.28f), base.at(h, -0.1f, 0.36f), base.at(h, -0.19f, 0.46f), light.of(Bark), h * 0.035f)
    crown(
        base, h,
        listOf(
            Triple(-0.23f, 0.51f, 0.14f), Triple(0.22f, 0.5f, 0.15f), Triple(0.0f, 0.6f, 0.21f),
            Triple(-0.15f, 0.73f, 0.14f), Triple(0.16f, 0.72f, 0.14f), Triple(0.0f, 0.85f, 0.13f),
        ),
        MapleLeaves, light, seed = 5,
    )
    // Pointed tips give the maple its outline.
    listOf(-0.38f to 0.5f, -0.3f to 0.76f, 0.0f to 0.99f, 0.3f to 0.76f, 0.38f to 0.48f, -0.16f to 0.89f, 0.16f to 0.89f)
        .forEach { (x, y) -> star(base.at(h, x * 0.95f, y * 0.97f), h * 0.055f, light.of(MapleLeaves.mid)) }
    if (grown) {
        listOf(0.3f to 0.2f, -0.28f to 0.1f, -0.2f to 0.02f, 0.18f to 0.015f, 0.26f to 0.035f).forEachIndexed { i, (x, y) ->
            star(base.at(h, x, y), h * 0.033f, light.of(if (i % 2 == 0) MapleLeaves.light else MapleLeaves.mid))
        }
        listOf(-0.12f to 0.66f, 0.1f to 0.78f, 0.2f to 0.55f).forEach { (x, y) ->
            star(base.at(h, x, y), h * 0.035f, light.of(MapleLeaves.light))
        }
    }
}

private fun DrawScope.star(center: Offset, radius: Float, color: Color) {
    val path = Path()
    repeat(10) {
        val a = it * PI.toFloat() / 5 - PI.toFloat() / 2
        val r = if (it % 2 == 0) radius else radius * 0.45f
        val x = center.x + cos(a) * r
        val y = center.y + sin(a) * r
        if (it == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.willow(base: Offset, h: Float, light: Light) {
    trunk(base, h, 0.6f, 0.1f, 0.02f, light.of(Color(0xFF8A6A48)), light.of(Color(0xFF66492F)))
    fun strands(color: Color, count: Int, reach: Float, top: Float, seed: Int) {
        val random = Random(seed)
        repeat(count) { i ->
            val t = i / (count - 1f) - 0.5f
            val x = t * reach
            val start = base.at(h, x * 0.45f, top - t * t * 0.3f)
            val control = base.at(h, x * 1.05f, top + 0.05f - t * t * 0.3f)
            val end = base.at(h, x * 1.12f + (random.nextFloat() - 0.5f) * 0.04f, 0.2f + random.nextFloat() * 0.2f + (t * t) * 0.3f)
            limb(start, control, end, light.of(color), h * 0.017f)
            for (step in 2..6) {
                val p = quadratic(start, control, end, step / 6f)
                val side = if (step % 2 == 0) 1 else -1
                leaf(Offset(p.x + h * 0.012f * side, p.y), h * 0.024f, if (side > 0) 55f else 125f, light.of(color))
            }
        }
    }
    crown(
        base, h,
        listOf(Triple(-0.17f, 0.69f, 0.15f), Triple(0.18f, 0.68f, 0.15f), Triple(0.0f, 0.77f, 0.2f)),
        WillowLeaves, light, seed = 13,
    )
    strands(WillowLeaves.dark, 9, 0.66f, 0.82f, 17)
    strands(WillowLeaves.mid, 8, 0.58f, 0.86f, 19)
    strands(WillowLeaves.light, 5, 0.42f, 0.92f, 23)
}

private fun quadratic(a: Offset, b: Offset, c: Offset, t: Float): Offset =
    a * ((1 - t) * (1 - t)) + b * (2 * (1 - t) * t) + c * (t * t)

private fun DrawScope.lantern(base: Offset, h: Float, stage: GrowthStage, light: Light) {
    val bark = light.of(Color(0xFF665073))
    val shade = light.of(Color(0xFF493757))
    trunk(base, h, 0.55f, 0.08f, 0.05f, bark, shade)
    limb(base.at(h, 0.03f, 0.4f), base.at(h, -0.12f, 0.52f), base.at(h, -0.27f, 0.62f), bark, h * 0.04f)
    limb(base.at(h, 0.02f, 0.28f), base.at(h, 0.17f, 0.4f), base.at(h, 0.29f, 0.55f), shade, h * 0.035f)
    crown(
        base, h,
        listOf(
            Triple(-0.27f, 0.68f, 0.13f), Triple(-0.08f, 0.76f, 0.18f), Triple(0.15f, 0.79f, 0.17f),
            Triple(0.3f, 0.65f, 0.12f), Triple(0.04f, 0.89f, 0.11f),
        ),
        LanternLeaves, light, seed = 29,
    )
    if (stage >= GrowthStage.YOUNG) {
        val lamps = if (stage == GrowthStage.GROWN) {
            listOf(-0.3f to 0.48f, -0.14f to 0.55f, 0.18f to 0.6f, 0.33f to 0.45f, 0.06f to 0.48f)
        } else {
            listOf(-0.3f to 0.48f, 0.3f to 0.45f)
        }
        lamps.forEach { (x, y) ->
            val c = base.at(h, x, y)
            drawLine(shade, base.at(h, x, y + 0.11f), c, h * 0.008f)
            val glow = h * if (light.night) 0.13f else 0.07f
            drawCircle(
                Brush.radialGradient(
                    listOf(light.of(Color(0xFFFFD873)).copy(alpha = if (light.night) 0.75f else 0.4f), Color.Transparent),
                    center = c, radius = glow,
                ),
                glow, c,
            )
            drawOval(light.of(Color(0xFFFFB642)), Offset(c.x - h * 0.03f, c.y - h * 0.036f), Size(h * 0.06f, h * 0.072f))
            drawOval(light.of(Color(0xFFFFEBA8)), Offset(c.x - h * 0.014f, c.y - h * 0.022f), Size(h * 0.028f, h * 0.044f))
            drawLine(shade, Offset(c.x - h * 0.02f, c.y - h * 0.038f), Offset(c.x + h * 0.02f, c.y - h * 0.038f), h * 0.014f, StrokeCap.Round)
        }
    }
}

private fun DrawScope.sunflower(base: Offset, h: Float, stage: GrowthStage, light: Light) {
    val stem = light.of(Color(0xFF4F8A3E))
    val leafColor = light.of(Color(0xFF62A24A))
    val rib = light.of(Color(0xFFA9D282))
    fun flower(center: Offset, r: Float, open: Boolean) {
        if (!open) {
            drawCircle(light.of(Color(0xFF6FA849)), r * 0.5f, center)
            drawArc(light.of(Color(0xFFF2C037)), 200f, 140f, true, Offset(center.x - r * 0.36f, center.y - r * 0.6f), Size(r * 0.72f, r * 0.72f))
            return
        }
        listOf(Color(0xFFE39A12) to 15f, Color(0xFFFFCB33) to 0f).forEach { (color, turn) ->
            repeat(12) {
                rotate(it * 30f + turn, center) {
                    drawOval(light.of(color), Offset(center.x - r * 0.17f, center.y - r * 1.06f), Size(r * 0.34f, r * 0.72f))
                }
            }
        }
        drawCircle(light.of(Color(0xFF6B3D20)), r * 0.52f, center)
        drawCircle(light.of(Color(0xFF8A542B)), r * 0.36f, Offset(center.x - r * 0.08f, center.y - r * 0.08f))
        repeat(14) {
            val a = it * 2.4f
            val d = r * 0.11f * sqrt(it.toFloat())
            drawCircle(light.of(Color(0xFFC98E47)), r * 0.035f, Offset(center.x + cos(a) * d, center.y + sin(a) * d))
        }
    }
    limb(base.at(h, 0f, 0f), base.at(h, 0.06f, 0.36f), base.at(h, 0f, 0.72f), stem, h * 0.04f)
    blade(base.at(h, 0.025f, 0.24f), base.at(h, -0.27f, 0.36f), 0.36f, leafColor, rib)
    blade(base.at(h, 0.03f, 0.37f), base.at(h, 0.28f, 0.5f), 0.36f, stem, rib)
    if (stage >= GrowthStage.YOUNG) {
        limb(base.at(h, 0.02f, 0.45f), base.at(h, -0.18f, 0.5f), base.at(h, -0.2f, 0.62f), stem, h * 0.022f)
        flower(base.at(h, -0.2f, 0.63f), h * 0.1f, stage == GrowthStage.GROWN)
    }
    flower(base.at(h, 0f, 0.76f), h * 0.22f, stage >= GrowthStage.YOUNG)
}

private fun DrawScope.cactus(base: Offset, h: Float, stage: GrowthStage, light: Light) {
    val body = light.of(Color(0xFF3F8F6B))
    val shade = light.of(Color(0xFF2D6E55))
    val rib = light.of(Color(0xFF86C39B))
    fun column(from: Offset, bend: Offset, to: Offset, width: Float) {
        limb(from, bend, to, shade, width)
        val shift = Offset(-width * 0.12f, 0f)
        limb(from + shift, bend + shift, to + shift, body, width * 0.74f)
        limb(from + shift * 2f, bend + shift * 2f, to + shift * 2f, rib.copy(alpha = 0.7f), width * 0.07f)
    }
    column(base.at(h, 0f, 0.07f), base.at(h, 0f, 0.4f), base.at(h, 0f, 0.74f), h * 0.2f)
    if (stage >= GrowthStage.YOUNG) {
        column(base.at(h, -0.07f, 0.3f), base.at(h, -0.27f, 0.29f), base.at(h, -0.25f, 0.52f), h * 0.11f)
        column(base.at(h, 0.07f, 0.4f), base.at(h, 0.26f, 0.4f), base.at(h, 0.24f, 0.6f), h * 0.11f)
    }
    drawArc(light.of(Color(0xFFD8B071)), 180f, 180f, true, base.at(h, -0.27f, 0.065f), Size(h * 0.54f, h * 0.13f))
    listOf(-0.2f to 0.025f, 0.16f to 0.035f, 0.04f to 0.02f).forEach { (x, y) ->
        drawCircle(light.of(Color(0xFFB08A54)), h * 0.018f, base.at(h, x, y))
    }
    val random = Random(31)
    repeat(16) {
        val p = base.at(h, (random.nextFloat() - 0.5f) * 0.13f, 0.14f + random.nextFloat() * 0.62f)
        drawLine(light.of(Color(0xFFF4F0DA)), p, Offset(p.x + h * 0.012f, p.y - h * 0.01f), h * 0.005f, StrokeCap.Round)
    }
    if (stage == GrowthStage.GROWN) {
        blossom(base.at(h, 0.02f, 0.85f), h * 0.05f, light.of(Color(0xFFFF7FA0)), light.of(Color(0xFFFFD45C)))
        blossom(base.at(h, -0.25f, 0.6f), h * 0.028f, light.of(Color(0xFFFFB0C4)), light.of(Color(0xFFFFD45C)))
    }
}

private fun DrawScope.drawWithered(base: Offset, h: Float, light: Light) {
    val wood = light.of(Color(0xFF8D7B6C))
    val shade = light.of(Color(0xFF6C5C51))
    trunk(base, h, 0.55f, 0.07f, 0.02f, wood, shade)
    limb(base.at(h, 0.02f, 0.52f), base.at(h, 0.03f, 0.7f), base.at(h, -0.04f, 0.84f), wood, h * 0.04f)
    limb(base.at(h, 0f, 0.36f), base.at(h, -0.16f, 0.46f), base.at(h, -0.26f, 0.66f), wood, h * 0.035f)
    limb(base.at(h, -0.19f, 0.54f), base.at(h, -0.28f, 0.56f), base.at(h, -0.33f, 0.5f), wood, h * 0.018f)
    limb(base.at(h, 0.02f, 0.46f), base.at(h, 0.18f, 0.55f), base.at(h, 0.25f, 0.72f), shade, h * 0.03f)
    limb(base.at(h, 0.15f, 0.57f), base.at(h, 0.26f, 0.6f), base.at(h, 0.31f, 0.54f), shade, h * 0.016f)
    listOf(-0.3f to 0.47f, -0.2f to 0.02f, 0.16f to 0.015f, 0.26f to 0.04f, -0.05f to 0.012f).forEachIndexed { i, (x, y) ->
        leaf(base.at(h, x, y), h * 0.033f, 30f + i * 53f, light.of(if (i % 2 == 0) Color(0xFFB7874A) else Color(0xFF94663A)))
    }
}
