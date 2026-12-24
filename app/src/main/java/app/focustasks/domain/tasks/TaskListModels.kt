package app.focustasks.domain.tasks

import kotlinx.serialization.Serializable

/** Stored by name in the database: never rename an entry. */
enum class Priority { NONE, LOW, MEDIUM, HIGH }

/** The built-in views. Stored by name in settings: never rename an entry. */
enum class SmartList { TODAY, TOMORROW, WEEK, PLANNED, SOMEDAY, ALL, COMPLETED }

enum class TaskSort { MANUAL, DUE_DATE, PRIORITY, CREATED, TITLE, PROJECT }

enum class TaskGrouping { NONE, PROJECT, DATE, PRIORITY }

/** What a task list shows. [key] identifies it in `view_prefs` and in navigation routes. */
@Serializable
sealed interface TaskScope {
    val key: String

    @Serializable
    data class Smart(val list: SmartList) : TaskScope {
        override val key get() = "smart:${list.name}"
    }

    @Serializable
    data class Project(val id: Long) : TaskScope {
        override val key get() = "project:$id"
    }

    @Serializable
    data class Folder(val id: Long) : TaskScope {
        override val key get() = "folder:$id"
    }

    @Serializable
    data class Tag(val id: Long) : TaskScope {
        override val key get() = "tag:$id"
    }

    companion object {
        fun parse(key: String): TaskScope {
            val value = key.substringAfter(':')
            return when (key.substringBefore(':')) {
                "project" -> Project(value.toLong())
                "folder" -> Folder(value.toLong())
                "tag" -> Tag(value.toLong())
                else -> Smart(SmartList.entries.firstOrNull { it.name == value } ?: SmartList.TODAY)
            }
        }
    }
}
