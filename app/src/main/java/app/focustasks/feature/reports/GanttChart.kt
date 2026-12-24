package app.focustasks.feature.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.formatTime
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.domain.reports.ReportCalendar
import app.focustasks.domain.reports.Timeline
import app.focustasks.domain.reports.TimelineRow

/** Focus sessions on the clock: the hours of one day, or one row per day. Each row is one TalkBack item. */
@Composable
internal fun GanttChart(timeline: Timeline, calendar: ReportCalendar, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun time(millis: Long): String = calendar.localTime(millis).let { formatTime(context, it.hour * 60 + it.minute) }
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    val labelWidth = (56 * fontScale).dp
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val grid = MaterialTheme.colorScheme.outlineVariant
    val fallback = MaterialTheme.colorScheme.primary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(modifier.fillMaxWidth().testTag(ReportsTags.TIMELINE), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        timeline.rows.forEach { row ->
            val label = if (row.hourStart != null) time(row.hourStart) else patternText(row.day, "EEEd")
            val bars = row.bars.map {
                stringResource(
                    R.string.reports_session_description,
                    time(it.from),
                    time(it.to),
                    listOfNotNull(it.task, it.project).joinToString(", ").ifEmpty { stringResource(R.string.reports_no_task) },
                )
            }
            val description = "$label: " + bars.joinToString("; ").ifEmpty { stringResource(R.string.reports_no_focus) }
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.width(labelWidth).padding(end = 4.dp),
                )
                Canvas(Modifier.weight(1f).height(if (timeline.hourly) 22.dp else 16.dp)) {
                    fun x(fraction: Float) = if (rtl) size.width * (1 - fraction) else size.width * fraction
                    val radius = CornerRadius(4.dp.toPx())
                    drawRoundRect(track, size = size, cornerRadius = radius)
                    (1..3).forEach { drawLine(grid, Offset(x(it / 4f), 0f), Offset(x(it / 4f), size.height), 1.dp.toPx()) }
                    row.bars.forEach { bar ->
                        val width = ((bar.end - bar.start) * size.width).coerceAtLeast(3.dp.toPx())
                        val left = if (rtl) x(bar.start) - width else x(bar.start).coerceAtMost(size.width - width)
                        drawRoundRect(
                            bar.color?.let(::Color) ?: fallback,
                            topLeft = Offset(left, 0f),
                            size = Size(width, size.height),
                            cornerRadius = radius,
                        )
                    }
                }
            }
        }
        Axis(timeline, calendar, labelWidth)
    }
}

/** Quarter marks under the rows: minutes of an hour, or times of day from the start of the user's day. */
@Composable
private fun Axis(timeline: Timeline, calendar: ReportCalendar, labelWidth: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(start = labelWidth).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Large text has room for the start and the middle only.
        val large = !timeline.hourly && LocalDensity.current.fontScale > 1.3f
        (if (large) listOf(0, 2) else (0..4).toList()).forEach { quarter ->
            val text = if (timeline.hourly) {
                ":%02d".format(quarter * 15 % 60)
            } else {
                formatTime(context, (calendar.dayStartMinutes + quarter * 6 * 60) % (24 * 60))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelSmall.tabularDigits(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = if (large) Modifier.weight(1f) else Modifier,
            )
        }
    }
}
