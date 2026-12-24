package app.focustasks.core.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.focustasks.R
import app.focustasks.domain.tasks.Priority

/** Colours users can give to projects, folders, tags and habits. All have a similar lightness. */
enum class ProjectColor(val argb: Int, @param:StringRes val label: Int) {
    MARIGOLD(0xFFB67600.toInt(), R.string.color_marigold),
    AMBER(0xFFC76C00.toInt(), R.string.color_amber),
    CLAY(0xFFD36323.toInt(), R.string.color_clay),
    CORAL(0xFFDE5844.toInt(), R.string.color_coral),
    ROSE(0xFFD35B7D.toInt(), R.string.color_rose),
    ORCHID(0xFFBE63AD.toInt(), R.string.color_orchid),
    PLUM(0xFFA46DC8.toInt(), R.string.color_plum),
    IRIS(0xFF7D79D9.toInt(), R.string.color_iris),
    COBALT(0xFF4684DC.toInt(), R.string.color_cobalt),
    SKY(0xFF008CC6.toInt(), R.string.color_sky),
    LAGOON(0xFF0091A7.toInt(), R.string.color_lagoon),
    TEAL(0xFF2D9191.toInt(), R.string.color_teal),
    JADE(0xFF399374.toInt(), R.string.color_jade),
    FERN(0xFF58914A.toInt(), R.string.color_fern),
    MOSS(0xFF7B8B25.toInt(), R.string.color_moss),
    OLIVE(0xFF9A8300.toInt(), R.string.color_olive),
    SAND(0xFFA67B57.toInt(), R.string.color_sand),
    SLATE(0xFF7F848C.toInt(), R.string.color_slate),
    ;

    companion object {
        /** A different colour for each new item. */
        fun suggested(index: Int): ProjectColor = entries[Math.floorMod(index * 7, entries.size)]
    }
}

/** Fixed colours of the priority flags. Always shown together with a flag icon or a label. */
@Composable
@ReadOnlyComposable
fun priorityColor(priority: Priority): Color = when (priority) {
    Priority.NONE -> MaterialTheme.colorScheme.outline
    Priority.LOW -> Color(ProjectColor.COBALT.argb)
    Priority.MEDIUM -> Color(ProjectColor.AMBER.argb)
    Priority.HIGH -> Color(ProjectColor.CORAL.argb)
}

/** A stored ARGB colour as text or icon on a surface: darker on light themes, lighter on dark ones. */
@Composable
@ReadOnlyComposable
fun Int.asContentColor(): Color =
    if (LocalDarkTheme.current) lerp(Color(this), Color.White, 0.35f) else lerp(Color(this), Color.Black, 0.3f)

/** A quiet background for chips and tiles in a stored colour. Put [asContentColor] on it. */
@Composable
@ReadOnlyComposable
fun Int.asContainerColor(): Color = lerp(
    MaterialTheme.colorScheme.surface,
    Color(this),
    if (LocalDarkTheme.current) 0.28f else 0.16f,
)
