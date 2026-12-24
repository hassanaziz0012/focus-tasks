package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ColorPicker
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.core.ui.components.IconPicker
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.db.FolderEntity
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.ProjectStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object EditorTags {
    const val NAME = "editor_name"
    const val SAVE = "editor_save"
    const val FOLDER = "editor_folder"
    const val DELETE = "editor_delete"
    const val ARCHIVE = "editor_archive"
    const val COMPLETE = "editor_complete"
    const val DELETE_CONTENTS = "editor_delete_contents"
    const val KEEP_CONTENTS = "editor_keep_contents"
    fun folder(id: Long?) = "editor_folder_$id"
}

/** What the project editor starts with. */
data class ProjectForm(
    /** Null for a new project. */
    val project: ProjectEntity?,
    val folders: List<FolderEntity>,
    val folderId: Long?,
    val suggestedColor: Int,
    val tasks: Int = 0,
)

/** Creates or edits a project. */
@Composable
fun ProjectEditorRoute(projectId: Long?, folderId: Long?, navigator: Navigator) {
    val container = LocalAppContainer.current
    val actions = rememberTaskActions()
    val form by produceState<ProjectForm?>(null, projectId) {
        val project = projectId?.let { container.projects.getProject(it) }
        // Deleted since the link was made.
        if (projectId != null && project == null) return@produceState navigator.back()
        val counts = container.projects.observeCounts().first().firstOrNull { it.projectId == projectId }
        value = ProjectForm(
            project = project,
            folders = container.projects.observeFolders().first(),
            folderId = project?.folderId ?: folderId,
            suggestedColor = ProjectColor.suggested(container.projects.observeAllProjects().first().size).argb,
            tasks = counts?.let { it.openTasks + it.completedTasks } ?: 0,
        )
    }
    ProjectEditorScreen(
        form = form,
        onSave = { name, color, icon, folder ->
            actions.launch {
                if (projectId == null) {
                    container.projects.createProject(name, color, icon, folder)
                } else {
                    container.projects.updateProject(projectId) { it.copy(name = name.trim(), color = color, icon = icon, folderId = folder) }
                }
                withContext(Dispatchers.Main) { navigator.back() }
            }
        },
        onStatus = { status ->
            navigator.back()
            actions.setProjectStatus(projectId!!, form!!.project!!.name, status)
        },
        onDelete = { deleteTasks ->
            navigator.back()
            actions.launch { container.projects.deleteProject(projectId!!, if (deleteTasks) null else ProjectEntity.INBOX_ID) }
        },
        onBack = navigator::back,
    )
}

@Composable
fun ProjectEditorScreen(
    form: ProjectForm?,
    onSave: (name: String, color: Int, icon: String, folderId: Long?) -> Unit,
    onStatus: (ProjectStatus) -> Unit,
    onDelete: (deleteTasks: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    if (form == null) return EditorFrame(stringResource(R.string.project_editor_title), false, {}, onBack) { LoadingState() }
    val project = form.project
    var name by rememberSaveable { mutableStateOf(project?.name.orEmpty()) }
    var color by rememberSaveable { mutableIntStateOf(project?.color ?: form.suggestedColor) }
    var icon by rememberSaveable { mutableStateOf(project?.icon ?: "folder") }
    var folderId by rememberSaveable { mutableStateOf(form.folderId) }
    var choosingFolder by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    EditorFrame(
        title = stringResource(if (project == null) R.string.tasks_new_project else R.string.tasks_edit_project),
        canSave = name.isNotBlank(),
        onSave = { onSave(name, color, icon, folderId) },
        onBack = onBack,
    ) {
        NameField(name, { name = it }, stringResource(R.string.tasks_name), Modifier.padding(horizontal = 16.dp).testTag(EditorTags.NAME))
        SectionHeader(stringResource(R.string.tasks_color))
        ColorPicker(color, { color = it }, Modifier.padding(horizontal = 12.dp))
        SectionHeader(stringResource(R.string.tasks_icon))
        IconPicker(icon, { icon = it }, Modifier.padding(horizontal = 12.dp))
        // The inbox stays at the top, outside folders, and cannot go away.
        if (project?.isInbox != true) {
            RowGroup(
                buildList {
                    add {
                        LinkRow(
                            it,
                            stringResource(R.string.tasks_folder),
                            { choosingFolder = true },
                            Modifier.testTag(EditorTags.FOLDER),
                            value = form.folders.firstOrNull { folder -> folder.id == folderId }?.name ?: stringResource(R.string.tasks_no_folder),
                            icon = R.drawable.ic_folder,
                        )
                    }
                },
            )
            if (project != null) {
                RowGroup(
                    listOf(
                        {
                            LinkRow(
                                it,
                                stringResource(R.string.tasks_complete_project),
                                { onStatus(ProjectStatus.COMPLETED) },
                                Modifier.testTag(EditorTags.COMPLETE),
                                summary = stringResource(R.string.tasks_complete_project_summary),
                                icon = R.drawable.ic_task_alt,
                            )
                        },
                        {
                            LinkRow(
                                it,
                                stringResource(R.string.tasks_archive_project),
                                { onStatus(ProjectStatus.ARCHIVED) },
                                Modifier.testTag(EditorTags.ARCHIVE),
                                summary = stringResource(R.string.tasks_archive_project_summary),
                                icon = R.drawable.ic_archive,
                            )
                        },
                        {
                            LinkRow(
                                it,
                                stringResource(R.string.tasks_delete_project),
                                { deleting = true },
                                Modifier.testTag(EditorTags.DELETE),
                                summary = stringResource(R.string.tasks_delete_project_summary),
                                icon = R.drawable.ic_delete,
                            )
                        },
                    ),
                )
            }
        }
    }
    if (choosingFolder) {
        PickerSheet(stringResource(R.string.tasks_folder), { choosingFolder = false }) {
            (listOf(null) + form.folders).forEach { folder ->
                PickRow(
                    folder?.name ?: stringResource(R.string.tasks_no_folder),
                    {
                        folderId = folder?.id
                        choosingFolder = false
                    },
                    Modifier.testTag(EditorTags.folder(folder?.id)),
                    icon = if (folder == null) R.drawable.ic_close else R.drawable.ic_folder,
                    selected = folderId == folder?.id,
                )
            }
        }
    }
    if (deleting) {
        DeleteDialog(
            title = stringResource(R.string.tasks_delete_project_title, project!!.name),
            text = stringResource(R.string.tasks_delete_keeps_records),
            contents = form.tasks,
            keepLabel = pluralStringResource(R.plurals.tasks_move_tasks_to_inbox, form.tasks, form.tasks),
            deleteLabel = pluralStringResource(R.plurals.tasks_delete_tasks_too, form.tasks, form.tasks),
            onDelete = onDelete,
            onDismiss = { deleting = false },
        )
    }
}

/** A form with Save in the top bar. */
@Composable
internal fun EditorFrame(title: String, canSave: Boolean, onSave: () -> Unit, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AppScaffold(
        title = title,
        onBack = onBack,
        actions = {
            Button(onSave, ButtonDefaults.shapes(), Modifier.padding(end = 12.dp).testTag(EditorTags.SAVE), enabled = canSave) {
                Text(stringResource(R.string.action_save))
            }
        },
    ) { padding: PaddingValues ->
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = ListMaxWidth).padding(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/** Asks what should happen to the [contents] before deleting what holds them. Keeping them is the default. */
@Composable
internal fun DeleteDialog(
    title: String,
    text: String,
    contents: Int,
    keepLabel: String,
    deleteLabel: String,
    onDelete: (deleteContents: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var deleteContents by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text)
                if (contents > 0) {
                    Choice(keepLabel, !deleteContents, EditorTags.KEEP_CONTENTS) { deleteContents = false }
                    Choice(deleteLabel, deleteContents, EditorTags.DELETE_CONTENTS) { deleteContents = true }
                }
            }
        },
        confirmButton = {
            Button(
                { onDelete(deleteContents) },
                ButtonDefaults.shapes(),
                Modifier.testTag(CommonTags.CONFIRM),
                colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
            ) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = {
            TextButton(onDismiss, ButtonDefaults.shapes(), Modifier.testTag(CommonTags.DISMISS)) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, tag: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick).testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    RadioButton(selected, onClick = null)
    Text(label, style = MaterialTheme.typography.bodyLarge)
}
