package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Dest
import app.focustasks.core.nav.GeneralSettingsDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.NotificationSettingsDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.data.settings.TaskSettings
import app.focustasks.domain.tasks.Priority

object TaskSettingsTags {
    const val ON_TOP = "task_settings_on_top"
    const val SUBTASKS = "task_settings_subtasks"
}

/** How new tasks start and how lists look. */
@Composable
fun TaskSettingsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val actions = rememberTaskActions()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    TaskSettingsScreen(
        settings = settings.tasks,
        onChange = { change -> actions.launch { container.settings.update { it.copy(tasks = change(it.tasks)) } } },
        onOpen = navigator::navigate,
        onBack = navigator::back,
    )
}

@Composable
fun TaskSettingsScreen(settings: TaskSettings, onChange: ((TaskSettings) -> TaskSettings) -> Unit, onOpen: (Dest) -> Unit, onBack: () -> Unit) {
    AppScaffold(stringResource(R.string.task_settings_title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ListMaxWidth).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.tasks_new_tasks), Modifier.padding(horizontal = 8.dp))
                RowGroup(
                    listOf(
                        {
                            BoxRow(it) {
                                Text(stringResource(R.string.tasks_priority), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge)
                                ChoiceGroup(Priority.entries, settings.defaultPriority, { new -> onChange { old -> old.copy(defaultPriority = new) } }) { level ->
                                    stringResource(if (level == Priority.NONE) R.string.tasks_none else level.label)
                                }
                            }
                        },
                        {
                            BoxRow(it) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.tasks_estimate), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    NumberStepper(
                                        settings.defaultEstimate,
                                        { new -> onChange { old -> old.copy(defaultEstimate = new) } },
                                        0..20,
                                        stringResource(R.string.tasks_estimate),
                                    )
                                }
                            }
                        },
                        {
                            SwitchRow(
                                it,
                                stringResource(R.string.tasks_new_on_top),
                                settings.newTasksOnTop,
                                { on -> onChange { old -> old.copy(newTasksOnTop = on) } },
                                Modifier.testTag(TaskSettingsTags.ON_TOP),
                                summary = stringResource(R.string.tasks_new_on_top_summary),
                            )
                        },
                    ),
                )
                SectionHeader(stringResource(R.string.tasks_lists), Modifier.padding(horizontal = 8.dp))
                RowGroup(
                    listOf(
                        {
                            SwitchRow(
                                it,
                                stringResource(R.string.tasks_unfold_subtasks),
                                settings.showSubtasksInLists,
                                { on -> onChange { old -> old.copy(showSubtasksInLists = on) } },
                                Modifier.testTag(TaskSettingsTags.SUBTASKS),
                                summary = stringResource(R.string.tasks_unfold_subtasks_summary),
                            )
                        },
                        {
                            LinkRow(
                                it,
                                stringResource(R.string.tasks_choose_lists),
                                { onOpen(GeneralSettingsDest) },
                                summary = stringResource(R.string.tasks_choose_lists_summary),
                                icon = R.drawable.ic_visibility,
                            )
                        },
                        {
                            LinkRow(
                                it,
                                stringResource(R.string.tasks_reminder_settings),
                                { onOpen(NotificationSettingsDest) },
                                summary = stringResource(R.string.tasks_reminder_settings_summary),
                                icon = R.drawable.ic_notifications,
                            )
                        },
                    ),
                )
            }
        }
    }
}
