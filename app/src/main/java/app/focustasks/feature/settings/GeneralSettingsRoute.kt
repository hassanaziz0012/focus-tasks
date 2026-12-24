package app.focustasks.feature.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.AppTimePickerDialog
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.core.ui.timeText
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.domain.tasks.SmartList
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlinx.coroutines.launch

/** The latest hour a day can start: noon. */
private const val LATEST_DAY_START = 12 * 60

/** Start of week and day, visible lists and features. */
@Composable
fun GeneralSettingsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    GeneralSettingsScreen(
        settings = settings,
        onChange = { transform -> container.appScope.launch { container.settings.update(transform) } },
        onBack = navigator::back,
    )
}

@Composable
fun GeneralSettingsScreen(
    settings: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    var pickingDayStart by rememberSaveable { mutableStateOf(false) }
    val general = settings.general
    AppScaffold(title = stringResource(R.string.general_settings_title), onBack = onBack) { padding ->
        SettingsColumn(padding) {
            SectionHeader(stringResource(R.string.general_week_and_day))
            val locale = LocalConfiguration.current.locales[0]
            val automatic = stringResource(R.string.general_week_auto)
            RowGroup(
                listOf(
                    { position ->
                        BoxRow(position) {
                            Text(
                                stringResource(R.string.general_week_start),
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            ChoiceGroup(
                                options = listOf(null, DayOfWeek.MONDAY, DayOfWeek.SUNDAY, DayOfWeek.SATURDAY),
                                selected = general.weekStart,
                                onSelect = { day -> onChange { it.copy(general = it.general.copy(weekStart = day)) } },
                            ) { day -> day?.getDisplayName(TextStyle.SHORT, locale) ?: automatic }
                        }
                    },
                    { position ->
                        LinkRow(
                            position = position,
                            title = stringResource(R.string.general_day_start),
                            summary = stringResource(R.string.general_day_start_summary),
                            value = timeText(general.dayStartMinutes),
                            icon = R.drawable.ic_bedtime,
                            onClick = { pickingDayStart = true },
                            modifier = Modifier.testTag(SettingsTags.DAY_START),
                        )
                    },
                ),
            )

            SectionHeader(stringResource(R.string.general_show_features))
            RowGroup(
                OptionalFeature.entries.map<OptionalFeature, @Composable (RowPosition) -> Unit> { feature ->
                    { position ->
                        SwitchRow(
                            position = position,
                            title = stringResource(feature.label),
                            icon = feature.icon,
                            checked = feature !in general.hiddenFeatures,
                            onCheckedChange = { shown ->
                                onChange {
                                    val hidden = it.general.hiddenFeatures
                                    it.copy(general = it.general.copy(hiddenFeatures = if (shown) hidden - feature else hidden + feature))
                                }
                            },
                            modifier = Modifier.testTag(SettingsTags.feature(feature.name)),
                        )
                    }
                },
            )

            SectionHeader(stringResource(R.string.general_show_lists))
            // Today is where the app starts, so it always stays.
            RowGroup(
                SmartList.entries.filter { it != SmartList.TODAY }.map<SmartList, @Composable (RowPosition) -> Unit> { list ->
                    { position ->
                        SwitchRow(
                            position = position,
                            title = stringResource(list.label),
                            checked = list !in settings.tasks.hiddenSmartLists,
                            onCheckedChange = { shown ->
                                onChange {
                                    val hidden = it.tasks.hiddenSmartLists
                                    it.copy(tasks = it.tasks.copy(hiddenSmartLists = if (shown) hidden - list else hidden + list))
                                }
                            },
                            modifier = Modifier.testTag(SettingsTags.smartList(list.name)),
                        )
                    }
                },
            )
        }
    }
    if (pickingDayStart) {
        AppTimePickerDialog(
            title = stringResource(R.string.general_day_start),
            initialMinuteOfDay = general.dayStartMinutes,
            onPick = { minute ->
                pickingDayStart = false
                onChange { it.copy(general = it.general.copy(dayStartMinutes = minute.coerceAtMost(LATEST_DAY_START))) }
            },
            onDismiss = { pickingDayStart = false },
        )
    }
}

private val OptionalFeature.label: Int
    get() = when (this) {
        OptionalFeature.CALENDAR -> R.string.nav_calendar
        OptionalFeature.REPORTS -> R.string.nav_reports
        OptionalFeature.HABITS -> R.string.general_feature_habits
        OptionalFeature.FOREST -> R.string.general_feature_forest
    }

private val OptionalFeature.icon: Int
    get() = when (this) {
        OptionalFeature.CALENDAR -> R.drawable.ic_calendar_month
        OptionalFeature.REPORTS -> R.drawable.ic_bar_chart
        OptionalFeature.HABITS -> R.drawable.ic_repeat
        OptionalFeature.FOREST -> R.drawable.ic_forest
    }

private val SmartList.label: Int
    get() = when (this) {
        SmartList.TODAY -> R.string.day_today
        SmartList.TOMORROW -> R.string.day_tomorrow
        SmartList.WEEK -> R.string.general_list_week
        SmartList.PLANNED -> R.string.general_list_planned
        SmartList.SOMEDAY -> R.string.general_list_someday
        SmartList.ALL -> R.string.general_list_all
        SmartList.COMPLETED -> R.string.general_list_completed
    }
