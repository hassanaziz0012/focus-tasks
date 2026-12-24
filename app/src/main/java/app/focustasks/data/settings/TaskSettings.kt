package app.focustasks.data.settings

import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.SmartList
import kotlinx.serialization.Serializable

@Serializable
data class TaskSettings(
    val hiddenSmartLists: Set<SmartList> = emptySet(),
    val newTasksOnTop: Boolean = false,
    val defaultPriority: Priority = Priority.NONE,
    val defaultEstimate: Int = 0,
    /** Rows start with their subtasks unfolded. */
    val showSubtasksInLists: Boolean = false,
    /** Unknown until the user opens a list. `TaskScope.key` of the last one. */
    val lastScope: String? = null,
)
