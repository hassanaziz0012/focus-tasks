package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.ProjectEditorDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.ColorPicker
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.db.FolderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** What the folder editor starts with. */
data class FolderForm(
    /** Null for a new folder. */
    val folder: FolderEntity?,
    val suggestedColor: Int,
    val projects: Int = 0,
)

/** Creates or edits a folder. */
@Composable
fun FolderEditorRoute(folderId: Long?, navigator: Navigator) {
    val container = LocalAppContainer.current
    val actions = rememberTaskActions()
    val form by produceState<FolderForm?>(null, folderId) {
        val folders = container.projects.observeFoldersWithProjects().first()
        val mine = folders.firstOrNull { it.folder.id == folderId }
        // Deleted since the link was made.
        if (folderId != null && mine == null) return@produceState navigator.back()
        // Offset, so that a folder does not look like the first project.
        value = FolderForm(mine?.folder, ProjectColor.suggested(folders.size + 3).argb, mine?.projects?.size ?: 0)
    }
    FolderEditorScreen(
        form = form,
        onSave = { name, color ->
            actions.launch {
                if (folderId == null) {
                    container.projects.createFolder(name, color)
                } else {
                    container.projects.updateFolder(folderId) { it.copy(name = name.trim(), color = color) }
                }
                withContext(Dispatchers.Main) { navigator.back() }
            }
        },
        onAddProject = { navigator.navigate(ProjectEditorDest(folderId = folderId)) },
        onDelete = { deleteProjects ->
            navigator.back()
            actions.launch { container.projects.deleteFolder(folderId!!, deleteProjects) }
        },
        onBack = navigator::back,
    )
}

@Composable
fun FolderEditorScreen(
    form: FolderForm?,
    onSave: (name: String, color: Int) -> Unit,
    onAddProject: () -> Unit,
    onDelete: (deleteProjects: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    if (form == null) return EditorFrame(stringResource(R.string.folder_editor_title), false, {}, onBack) { LoadingState() }
    val folder = form.folder
    var name by rememberSaveable { mutableStateOf(folder?.name.orEmpty()) }
    var color by rememberSaveable { mutableIntStateOf(folder?.color ?: form.suggestedColor) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    EditorFrame(
        title = stringResource(if (folder == null) R.string.tasks_new_folder else R.string.tasks_edit_folder),
        canSave = name.isNotBlank(),
        onSave = { onSave(name, color) },
        onBack = onBack,
    ) {
        NameField(name, { name = it }, stringResource(R.string.tasks_name), Modifier.padding(horizontal = 16.dp).testTag(EditorTags.NAME))
        SectionHeader(stringResource(R.string.tasks_color))
        ColorPicker(color, { color = it }, Modifier.padding(horizontal = 12.dp))
        if (folder != null) {
            RowGroup(
                listOf(
                    { LinkRow(it, stringResource(R.string.tasks_new_project_here), onAddProject, icon = R.drawable.ic_add) },
                    {
                        LinkRow(
                            it,
                            stringResource(R.string.tasks_delete_folder),
                            { deleting = true },
                            Modifier.testTag(EditorTags.DELETE),
                            icon = R.drawable.ic_delete,
                        )
                    },
                ),
            )
        }
    }
    if (deleting) {
        DeleteDialog(
            title = stringResource(R.string.tasks_delete_folder_title, folder!!.name),
            text = stringResource(R.string.tasks_delete_keeps_records),
            contents = form.projects,
            keepLabel = pluralStringResource(R.plurals.tasks_keep_projects, form.projects, form.projects),
            deleteLabel = pluralStringResource(R.plurals.tasks_delete_projects_too, form.projects, form.projects),
            onDelete = onDelete,
            onDismiss = { deleting = false },
        )
    }
}
