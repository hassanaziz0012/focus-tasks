package app.focustasks.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.nav.AppShell
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.ui.charts.BarChart
import app.focustasks.core.ui.charts.ChartPoint
import app.focustasks.core.ui.charts.DonutChart
import app.focustasks.core.ui.charts.DonutSlice
import app.focustasks.core.ui.charts.LineChart
import app.focustasks.core.ui.components.AppDatePickerDialog
import app.focustasks.core.ui.components.AppTimePickerDialog
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ColorPicker
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.core.ui.components.ConfirmDialog
import app.focustasks.core.ui.components.DurationPickerDialog
import app.focustasks.core.ui.components.IconPicker
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.PermissionExplainerSheet
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.settings.ThemeScheme
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ComponentsTest : ScreenTest() {
    private val phones = listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark)

    @Test
    fun shell() = screenshot("core_shell") { AppShell() }

    @Test
    fun more() = screenshot(
        "core_more",
        prepare = { compose.onNodeWithTag(TopLevel.MORE.testTag).performClick() },
    ) { AppShell() }

    @Test
    fun rowsAndPickers() = screenshot("core_controls", phones + ScreenVariant.PhoneLargeText) {
        var color by remember { mutableIntStateOf(ProjectColor.FERN.argb) }
        var icon by remember { mutableStateOf("home") }
        Column(
            Modifier.systemBarsPadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader("Timer")
            RowGroup(
                listOf(
                    { SwitchRow(it, "Auto-start breaks", true, {}, summary = "A break begins when a pomodoro ends", icon = R.drawable.ic_coffee) },
                    { SwitchRow(it, "Keep the screen on", false, {}, icon = R.drawable.ic_light_mode) },
                    { LinkRow(it, "Pomodoro", {}, value = "25 min", icon = R.drawable.ic_timer) },
                    { position -> BoxRow(position) { NumberStepper(4, {}, 1..12, "pomodoros", valueText = "4") } },
                ),
            )
            ChoiceGroup(listOf("Day", "Week", "Month"), "Week", {}, Modifier.padding(horizontal = 16.dp)) { it }
            ColorPicker(color, { color = it }, Modifier.padding(horizontal = 16.dp))
            IconPicker(icon, { icon = it }, Modifier.padding(horizontal = 16.dp))
        }
    }

    @Test
    fun charts() = screenshot("core_charts", phones) {
        Column(
            Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val days = listOf("Mon" to 80f, "Tue" to 125f, "Wed" to 0f, "Thu" to 150f, "Fri" to 60f, "Sat" to 20f, "Sun" to 95f)
            val points = days.map { (day, value) -> ChartPoint(day, value, "$day, ${value.toInt()} minutes") }
            BarChart(points, goal = 120f, axisLabel = { "${it.toInt()} m" })
            BarChart(List(31) { ChartPoint("${it + 1}", (it * 37 % 90).toFloat(), "$it") }, height = 120.dp)
            LineChart(points, "Focus time this week", average = 76f, axisLabel = { "${it.toInt()} m" }, height = 140.dp)
            DonutChart(
                listOf(
                    DonutSlice("Client work", 50f, Color(ProjectColor.COBALT.argb), "3 h 20 min (50%)"),
                    DonutSlice("Home", 30f, Color(ProjectColor.FERN.argb), "2 h (30%)"),
                    DonutSlice("Tasks", 20f, Color(ProjectColor.MARIGOLD.argb), "1 h 20 min (20%)"),
                ),
            ) { Text("6 h 40", style = MaterialTheme.typography.headlineSmallEmphasized) }
        }
    }

    @Test
    fun datePicker() = screenshot("core_date", phones) { AppDatePickerDialog(LocalDate.of(2026, 1, 14), {}, {}, onClear = {}) }

    @Test
    fun timePicker() = screenshot("core_time", phones) { AppTimePickerDialog("Reminder", 9 * 60 + 30, {}, {}) }

    @Test
    fun durationPicker() = screenshot("core_duration", phones) { DurationPickerDialog("Pomodoro length", 25, {}, {}) }

    @Test
    fun confirm() = screenshot("core_confirm", phones) {
        ConfirmDialog("Delete project?", "Its 4 tasks are deleted too.", "Delete", {}, {}, destructive = true)
    }

    @Test
    fun permissionSheet() = screenshot("core_permission", phones + ScreenVariant.PhoneLandscape) {
        PermissionExplainerSheet(
            icon = R.drawable.ic_notifications,
            title = "Allow notifications?",
            why = "Focus Tasks shows the running timer and tells you when a pomodoro ends.",
            ifDenied = "Without it the timer still works, but only shows inside the app.",
            onContinue = {},
            onDismiss = {},
        )
    }

    @Test
    fun schemes() = screenshot(
        "core_scheme",
        ThemeScheme.entries.map { ScreenVariant(it.name.lowercase(), ScreenVariant.PhoneLight.qualifiers, scheme = it) } +
            ScreenVariant("amoled", ScreenVariant.PhoneDark.qualifiers, dark = true, amoled = true),
        prepare = { compose.onNodeWithTag(TopLevel.MORE.testTag).performClick() },
    ) { AppShell() }

    @Test
    fun `the date picker returns the day it shows`() {
        var picked: LocalDate? = null
        show { AppDatePickerDialog(LocalDate.of(2026, 1, 14), { picked = it }, {}) }
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        assertEquals(LocalDate.of(2026, 1, 14), picked)
    }

    @Test
    fun `the duration picker steps and offers presets`() {
        var picked = 0
        show { DurationPickerDialog("Length", 25, { picked = it }, {}) }
        compose.onNodeWithText("45 min").performClick()
        compose.onNodeWithContentDescription("Increase Length").performClick()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        assertEquals(46, picked)
    }
}
