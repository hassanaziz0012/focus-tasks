package app.focustasks.core.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.focustasks.core.ui.theme.tabularDigits
import kotlin.math.ceil

/**
 * One point of a chart.
 * [label] goes under the axis; long series leave most of them out. [description] is what TalkBack reads, with
 * label, value and unit: "Monday, 2 h 10 min".
 */
data class ChartPoint(val label: String, val value: Float, val description: String)

/** Vertical bars. Each bar is a separate TalkBack item. Bars that reach [goal] use the tertiary colour as well as the line. */
@Composable
fun BarChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    goal: Float? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    axisLabel: ((Float) -> String)? = null,
) {
    val top = maxOf(points.maxOfOrNull { it.value } ?: 0f, goal ?: 0f)
    ChartFrame(top, height, points.map { it.label }, axisLabel, modifier) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
            points.forEach { point ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = point.description },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (point.value > 0 && top > 0) {
                        val reached = goal != null && point.value >= goal
                        Box(
                            Modifier
                                .fillMaxWidth(if (points.size > 14) 0.7f else 0.6f)
                                .widthIn(max = 40.dp)
                                .fillMaxHeight((point.value / top).coerceIn(0.02f, 1f))
                                .background(
                                    if (reached) MaterialTheme.colorScheme.tertiary else color,
                                    RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 2.dp, bottomEnd = 2.dp),
                                ),
                        )
                    }
                }
            }
        }
        if (goal != null && top > 0) GoalLine(goal / top)
    }
}

/** A trend line with a soft fill. [summary] describes the whole chart for TalkBack. */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    summary: String,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    average: Float? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    axisLabel: ((Float) -> String)? = null,
) {
    val top = maxOf(points.maxOfOrNull { it.value } ?: 0f, average ?: 0f)
    val surface = MaterialTheme.colorScheme.surface
    ChartFrame(top, height, points.map { it.label }, axisLabel, modifier.semantics(mergeDescendants = true) { contentDescription = summary }) {
        Canvas(Modifier.fillMaxSize()) {
            if (points.isEmpty() || top <= 0) return@Canvas
            val slot = size.width / points.size
            val offsets = points.mapIndexed { i, p -> Offset(slot * (i + 0.5f), size.height * (1 - p.value / top)) }
            val line = Path().apply {
                moveTo(offsets.first().x, offsets.first().y)
                offsets.drop(1).forEach { lineTo(it.x, it.y) }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(offsets.last().x, size.height)
                lineTo(offsets.first().x, size.height)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0f))))
            drawPath(line, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (points.size <= 14) {
                offsets.forEach {
                    drawCircle(surface, 6.dp.toPx(), it)
                    drawCircle(color, 4.dp.toPx(), it)
                }
            }
        }
        if (average != null && top > 0) GoalLine(average / top)
    }
}

@Composable
private fun GoalLine(fraction: Float) {
    val color = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxSize()) {
        val y = size.height * (1 - fraction)
        drawLine(
            color,
            Offset(0f, y),
            Offset(size.width, y),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
        )
    }
}

/** Grid, value labels at the start and point labels below. */
@Composable
private fun ChartFrame(
    top: Float,
    height: Dp,
    labels: List<String>,
    axisLabel: ((Float) -> String)?,
    modifier: Modifier,
    plot: @Composable () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    val axisWidth = if (axisLabel == null) 0.dp else 60.dp * fontScale
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(height)) {
            listOf(1f, 0.5f, 0f).forEach { fraction ->
                Column(Modifier.fillMaxWidth().offset(y = height * (1 - fraction)).clearAndSetSemantics { }) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (axisLabel != null && fraction > 0 && top > 0) {
                        Text(
                            axisLabel(top * fraction),
                            style = MaterialTheme.typography.labelSmall.tabularDigits(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.width(axisWidth),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxSize().padding(start = axisWidth)) { plot() }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = axisWidth, top = 4.dp).clearAndSetSemantics { }) {
            // Leave labels out until each has room.
            val slot = maxWidth / labels.size.coerceAtLeast(1)
            val every = ceil(28.dp * fontScale / slot).toInt().coerceAtLeast(1)
            labels.forEachIndexed { index, label ->
                if (index % every == 0) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.width(slot * every).offset(x = slot * index - slot * (every - 1) / 2),
                    )
                }
            }
        }
    }
}

/** [valueText] is what the legend shows, e.g. "3 h 20 min (45%)". */
data class DonutSlice(val label: String, val value: Float, val color: Color, val valueText: String)

/** Shares of a whole. The legend carries the information, so the ring itself is silent for TalkBack. */
@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
    center: @Composable () -> Unit = {},
) {
    val total = slices.sumOf { it.value.toDouble() }.toFloat()
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val width = 28.dp.toPx()
                val arc = Size(this.size.width - width, this.size.height - width)
                val topLeft = Offset(width / 2, width / 2)
                if (total <= 0) {
                    drawArc(empty, 0f, 360f, false, topLeft, arc, style = Stroke(width))
                    return@Canvas
                }
                val gap = if (slices.count { it.value > 0 } > 1) 2f else 0f
                var start = -90f
                slices.forEach { slice ->
                    val sweep = slice.value / total * 360f
                    if (sweep > 0) {
                        drawArc(
                            slice.color,
                            start + gap / 2,
                            (sweep - gap).coerceAtLeast(0.5f),
                            false,
                            topLeft,
                            arc,
                            style = Stroke(width),
                        )
                    }
                    start += sweep
                }
            }
            center()
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            slices.forEach { slice ->
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(12.dp).background(slice.color, CircleShape))
                    Text(slice.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        slice.valueText,
                        style = MaterialTheme.typography.bodyMediumEmphasized.tabularDigits(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
