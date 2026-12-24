@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.timer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.data.settings.ClockStyle
import app.focustasks.domain.timer.TimerPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The clock in the style the user chose. It fills the space it is given. */
@Composable
fun TimerClock(style: ClockStyle, reading: TimerReading, phase: TimerPhase, modifier: Modifier = Modifier) {
    val spoken = reading.spoken()
    BoxWithConstraints(
        modifier.clearAndSetSemantics {
            contentDescription = spoken
            text = AnnotatedString(reading.text)
            testTag = TimerTags.CLOCK
        },
        contentAlignment = Alignment.Center,
    ) {
        val side = min(maxWidth, maxHeight)
        when (style) {
            ClockStyle.RING -> RingClock(reading, phase, side)
            ClockStyle.DOTS -> DotsClock(reading, phase, side)
            ClockStyle.PLAIN -> PlainClock(reading, phase, maxWidth, maxHeight)
            ClockStyle.FLIP -> FlipClock(reading, phase, maxWidth, maxHeight)
        }
    }
}

@Composable
private fun RingClock(reading: TimerReading, phase: TimerPhase, side: Dp) {
    // While the window shrinks into picture-in-picture there can be no room at all, and the indicator then throws.
    if (side < 24.dp) return
    val colors = phaseColors(phase)
    val density = LocalDensity.current
    val stroke = remember(side, density) { with(density) { Stroke((side * 0.045f).toPx(), cap = StrokeCap.Round) } }
    val amplitude by animateFloatAsState(if (reading.running) 1f else 0f, MaterialTheme.motionScheme.slowEffectsSpec(), label = "wave")
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { reading.progress ?: 1f },
            modifier = Modifier.fillMaxSize(),
            color = colors.accent,
            trackColor = colors.track,
            stroke = stroke,
            trackStroke = stroke,
            amplitude = { amplitude },
            wavelength = side * 0.13f,
            waveSpeed = side * 0.03f,
        )
        ClockShape(phase, reading.running, colors.container, Modifier.size(side * 0.77f))
        Digits(reading.text, colors.onContainer, width = side * 0.58f, maxHeight = side * 0.3f)
    }
}

/** The shape behind the digits says what is going on: a cookie turns during focus, breaks are flowers, a pause is a circle. */
@Composable
private fun ClockShape(phase: TimerPhase, running: Boolean, color: Color, modifier: Modifier) {
    val target = when {
        !running -> MaterialShapes.Circle
        phase == TimerPhase.FOCUS -> MaterialShapes.Cookie12Sided
        phase == TimerPhase.SHORT_BREAK -> MaterialShapes.Cookie7Sided
        else -> MaterialShapes.Clover8Leaf
    }
    val spin = rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(90_000, easing = LinearEasing)), label = "angle")
    Box(modifier.graphicsLayer { rotationZ = if (running) angle else 0f }.background(color, rememberMorphingShape(target)))
}

@Composable
private fun rememberMorphingShape(target: RoundedPolygon): Shape {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = to
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, spec)
    }
    val morph = remember(from, to) { Morph(from, to) }
    return MorphShape(morph, progress.value)
}

private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress = progress, path = Path())
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

private const val DOTS = 60

@Composable
private fun DotsClock(reading: TimerReading, phase: TimerPhase, side: Dp) {
    val colors = phaseColors(phase)
    // Counting up has no end, so the dots follow the seconds.
    val filled = ((reading.progress ?: (reading.millis % 60_000 / 60_000f)) * DOTS).toInt()
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val small = size.minDimension * 0.011f
            val large = size.minDimension * 0.019f
            val ring = size.minDimension / 2 - large * 1.6f
            repeat(DOTS) { index ->
                val angle = 2 * PI * index / DOTS - PI / 2
                val at = center + Offset((cos(angle) * ring).toFloat(), (sin(angle) * ring).toFloat())
                when {
                    index == filled && reading.running -> drawCircle(colors.accent, large * 1.5f, at)
                    index < filled -> drawCircle(colors.accent, large, at)
                    else -> drawCircle(colors.accent.copy(alpha = 0.35f), small, at)
                }
            }
        }
        Digits(reading.text, MaterialTheme.colorScheme.onSurface, width = side * 0.72f, maxHeight = side * 0.34f)
    }
}

@Composable
private fun PlainClock(reading: TimerReading, phase: TimerPhase, width: Dp, height: Dp) {
    val colors = phaseColors(phase)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Digits(reading.text, MaterialTheme.colorScheme.onSurface, width = width, maxHeight = height * 0.75f)
        reading.progress?.let { progress ->
            LinearWavyProgressIndicator(
                progress = { progress },
                color = colors.accent,
                trackColor = colors.track,
                amplitude = { if (reading.running) 1f else 0f },
                modifier = Modifier.width(width * 0.8f),
            )
        }
    }
}

@Composable
private fun FlipClock(reading: TimerReading, phase: TimerPhase, width: Dp, height: Dp) {
    val colors = phaseColors(phase)
    val digits = reading.text.count { it.isDigit() }
    val colons = reading.text.length - digits
    val card = min(width / (digits * 1.06f + colons * 0.32f), height * 0.92f / CARD_RATIO).coerceAtMost(280.dp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(card * 0.05f)) {
        reading.text.forEach { char ->
            if (char.isDigit()) {
                FlipCard(char, card, colors.container, colors.onContainer)
            } else {
                Column(Modifier.width(card * 0.24f), Arrangement.spacedBy(card * 0.26f), Alignment.CenterHorizontally) {
                    repeat(2) { Box(Modifier.size(card * 0.13f).background(colors.accent, RoundedCornerShape(50))) }
                }
            }
        }
    }
}

private const val CARD_RATIO = 1.5f

/** The upper half of the old digit falls over the lower half and shows the new one on its back. */
@Composable
private fun FlipCard(char: Char, width: Dp, color: Color, contentColor: Color) {
    var from by remember { mutableStateOf(char) }
    var to by remember { mutableStateOf(char) }
    val turn = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(char) {
        if (char == to) return@LaunchedEffect
        from = to
        to = char
        turn.snapTo(0f)
        turn.animateTo(1f, spec)
    }
    Box(Modifier.size(width, width * CARD_RATIO)) {
        Half(to, top = true, width, color, contentColor)
        Half(if (turn.value < 1f) from else to, top = false, width, color, contentColor)
        if (turn.value < 0.5f) {
            Half(from, top = true, width, color, contentColor, Modifier.graphicsLayer { fall(-180f * turn.value, pivotY = 1f) })
        } else if (turn.value < 1f) {
            Half(to, top = false, width, color, contentColor, Modifier.graphicsLayer { fall(180f * (1 - turn.value), pivotY = 0f) })
        }
    }
}

private fun androidx.compose.ui.graphics.GraphicsLayerScope.fall(angle: Float, pivotY: Float) {
    rotationX = angle
    transformOrigin = TransformOrigin(0.5f, pivotY)
    cameraDistance = 16 * density
}

@Composable
private fun Half(char: Char, top: Boolean, width: Dp, color: Color, contentColor: Color, modifier: Modifier = Modifier) {
    val full = width * CARD_RATIO
    val gap = width * 0.012f
    val corner = width * 0.16f
    val shape = if (top) RoundedCornerShape(topStart = corner, topEnd = corner) else RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
    Box(
        Modifier
            .offset(y = if (top) 0.dp else full / 2 + gap)
            .then(modifier)
            .size(width, full / 2 - gap)
            .background(color, shape)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.requiredSize(width, full).offset(y = (if (top) full / 4 else -full / 4) + (if (top) gap / 2 else -gap / 2)),
            contentAlignment = Alignment.Center,
        ) { Digits(char.toString(), contentColor, width = width, maxHeight = full * 0.86f) }
    }
}

/** Digits as large as fit. They follow the clock's size, not the font size setting, which cannot make them clearer. */
@Composable
internal fun Digits(text: String, color: Color, width: Dp, maxHeight: Dp, modifier: Modifier = Modifier) {
    val ems = text.sumOf { if (it.isDigit()) 0.6 else 0.3 }.toFloat()
    val size = min(width / ems, maxHeight / 1.1f)
    val density = LocalDensity.current
    val fontSize = with(density) { size.toSp() }
    Text(
        text,
        color = color,
        maxLines = 1,
        softWrap = false,
        style = MaterialTheme.typography.displayLargeEmphasized.tabularDigits().copy(
            fontSize = fontSize,
            lineHeight = fontSize,
            letterSpacing = MaterialTheme.typography.displaySmall.letterSpacing,
        ),
        modifier = modifier,
    )
}
