package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TaskListDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ColorPicker
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.core.ui.components.ConfirmDialog
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.data.db.TagEntity
import app.focustasks.data.db.TagWithCount
import app.focustasks.domain.tasks.TaskScope

object TagsTags {
    const val ADD = "tag_add"
    fun row(id: Long) = "tag_$id"
    fun edit(id: Long) = "tag_edit_$id"
    fun delete(id: Long) = "tag_delete_$id"
    const val NAME = "tag_name"
}

/** All tags: open, rename, recolour, delete. */
@Composable
fun TagsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val actions = rememberTaskActions()
    val tags by remember { container.tags.observeTagsWithCounts() }.collectAsStateWithLifecycle(null)
    TagsScreen(
        tags = tags,
        onOpen = { navigator.navigate(TaskListDest(TaskScope.Tag(it).key)) },
        onSave = { old, name, color ->
            actions.launch {
                if (old == null) container.tags.getOrCreate(name, color) else container.tags.update(old.copy(name = name, color = color))
            }
        },
        onDelete = { actions.launch { container.tags.delete(it) } },
        onBack = navigator::back,
    )
}

@Composable
fun TagsScreen(
    tags: List<TagWithCount>?,
    onOpen: (Long) -> Unit,
    onSave: (TagEntity?, String, Int) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    AppScaffold(
        stringResource(R.string.tags_title),
        onBack = onBack,
        actions = { BarAction(R.drawable.ic_add, R.string.tasks_new_tag, TagsTags.ADD) { editing = NEW } },
    ) { padding ->
        when {
            tags == null -> Unit
            tags.isEmpty() -> EmptyState(
                R.drawable.ic_sell,
                stringResource(R.string.tasks_empty_tags_title),
                stringResource(R.string.tasks_empty_tags_text),
                Modifier.padding(padding),
                stringResource(R.string.tasks_new_tag),
            ) { editing = NEW }
            else -> LazyColumn(
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(tags, key = { _, it -> it.tag.id }) { index, item ->
                    val tag = item.tag
                    SegmentedListItem(
                        onClick = { onOpen(tag.id) },
                        shapes = ListItemDefaults.segmentedShapes(index, tags.size),
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.widthIn(max = ListMaxWidth).padding(horizontal = 16.dp).animateItem().testTag(TagsTags.row(tag.id)),
                        leadingContent = { Icon(painterResource(R.drawable.ic_label_fill), null, tint = tag.color.asContentColor()) },
                        supportingContent = { Text(pluralStringResource(R.plurals.tasks_left, item.openTasks, item.openTasks)) },
                        trailingContent = {
                            Row {
                                IconButton({ editing = tag.id }, IconButtonDefaults.shapes(), Modifier.testTag(TagsTags.edit(tag.id))) {
                                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.tasks_edit_named, tag.name))
                                }
                                IconButton({ deleting = tag.id }, IconButtonDefaults.shapes(), Modifier.testTag(TagsTags.delete(tag.id))) {
                                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.tasks_delete_named, tag.name))
                                }
                            }
                        },
                    ) { Text("#${tag.name}") }
                }
            }
        }
    }
    editing?.let { id ->
        val old = tags.orEmpty().firstOrNull { it.tag.id == id }?.tag
        TagDialog(
            old = old,
            suggestedColor = ProjectColor.suggested(tags.orEmpty().size).argb,
            taken = tags.orEmpty().filter { it.tag.id != id }.map { it.tag.name.lowercase() }.toSet(),
            onSave = { name, color ->
                editing = null
                onSave(old, name, color)
            },
            onDismiss = { editing = null },
        )
    }
    tags?.firstOrNull { it.tag.id == deleting }?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.tasks_delete_tag_title, item.tag.name),
            text = stringResource(R.string.tasks_delete_tag_text),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                deleting = null
                onDelete(item.tag.id)
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}

private const val NEW = 0L

@Composable
private fun TagDialog(old: TagEntity?, suggestedColor: Int, taken: Set<String>, onSave: (String, Int) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(old?.color ?: suggestedColor) }
    val clean = name.trim().removePrefix("#").trim()
    val error = if (clean.lowercase() in taken) stringResource(R.string.tasks_tag_exists) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (old == null) R.string.tasks_new_tag else R.string.tasks_edit_tag)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                NameField(name, { name = it }, stringResource(R.string.tasks_name), Modifier.testTag(TagsTags.NAME), error)
                ColorPicker(color, { color = it })
            }
        },
        confirmButton = {
            Button({ onSave(clean, color) }, ButtonDefaults.shapes(), Modifier.testTag(CommonTags.CONFIRM), enabled = clean.isNotEmpty() && error == null) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onDismiss, ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } },
    )
}
