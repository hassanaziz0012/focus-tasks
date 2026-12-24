package app.focustasks.feature.reports

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.focustasks.core.ui.theme.tabularDigits
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** A titled block of a report. */
@Composable
internal fun ReportCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.semantics { heading() })
            }
            content()
        }
    }
}

/** A number with its name, read together. */
@Composable
internal fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized.tabularDigits())
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Stats side by side, wrapping when the text is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatRow(vararg stats: Pair<String, String>) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stats.forEach { (value, label) -> Stat(value, label) }
    }
}

@Composable
internal fun patternText(date: LocalDate, skeleton: String): String {
    LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
}

/** What a day looks like in a [MonthGrid]. [strength] 0..1 tints the cell. */
internal data class DayCell(
    val description: String,
    val strength: Float = 0f,
    val met: Boolean = false,
    val caption: String = "",
)

/** Seven columns of days. Met days get a mark, so the state does not rely on colour. */
@Composable
internal fun MonthGrid(
    month: LocalDate,
    calendar: app.focustasks.domain.reports.ReportCalendar,
    today: LocalDate,
    tag: (LocalDate) -> String,
    cell: @Composable (LocalDate) -> DayCell,
    onDay: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val first = month.withDayOfMonth(1)
    val lead = Math.floorMod(first.dayOfWeek.value - calendar.weekStart.value, 7)
    val cells: List<LocalDate?> = List(lead) { null } + List(month.lengthOfMonth()) { first.plusDays(it.toLong()) }
    val density = LocalDensity.current
    // Seven cells have to fit, so the text in them stops growing; each cell is read in full by TalkBack.
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                repeat(7) {
                    Text(
                        calendar.weekStart.plus(it.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (week + List(7 - week.size) { null }).forEach { day ->
                        Box(Modifier.weight(1f)) {
                            if (day != null) DayTile(day, cell(day), day == today, day.isAfter(today), tag(day)) { onDay(day) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTile(day: LocalDate, cell: DayCell, isToday: Boolean, future: Boolean, tag: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background: Color
    val content: Color
    when {
        cell.met -> {
            background = colors.primary
            content = colors.onPrimary
        }

        cell.strength > 0 -> {
            background = androidx.compose.ui.graphics.lerp(colors.surfaceContainerHighest, colors.primaryContainer, cell.strength)
            content = if (cell.strength > 0.5f) colors.onPrimaryContainer else colors.onSurface
        }

        else -> {
            background = colors.surfaceContainerHigh
            content = if (future) colors.onSurfaceVariant.copy(alpha = 0.6f) else colors.onSurface
        }
    }
    val shape = if (cell.met) CircleShape else MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f, matchHeightConstraintsFirst = false)
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(background)
            .clickable(enabled = !future, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                testTag = tag
                contentDescription = cell.description
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            day.dayOfMonth.toString(),
            style = if (isToday) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodySmall,
            color = content,
        )
        val caption = if (cell.met) "✓" else cell.caption
        if (caption.isNotEmpty()) Text(caption, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1)
        else if (isToday) Box(Modifier.background(content, CircleShape).padding(2.dp))
    }
}
