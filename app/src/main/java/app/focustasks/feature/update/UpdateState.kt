package app.focustasks.feature.update

import app.focustasks.domain.update.ReleaseInfo

sealed interface UpdateError {
    data object Offline : UpdateError
    data object Timeout : UpdateError

    /** GitHub allows 60 anonymous requests an hour; nothing is asked before [until]. */
    data class RateLimited(val until: Long) : UpdateError

    /** 404: no release yet, or the repository is private. */
    data object NotFound : UpdateError
    data class Server(val code: Int) : UpdateError
    data object BadResponse : UpdateError
    data object NoApk : UpdateError
    data object Blocked : UpdateError
    data object NoSpace : UpdateError
    data object Checksum : UpdateError
    data object Unreadable : UpdateError
    data object WrongPackage : UpdateError
    data object NotNewer : UpdateError
    data object WrongSignature : UpdateError
    data object NoInstaller : UpdateError
}

enum class UpdateStage {
    /** Nothing downloaded. */
    IDLE,
    DOWNLOADING,
    VERIFYING,

    /** Downloaded and verified. */
    READY,

    /** Ready, but Android does not yet let this app install packages. */
    NEEDS_PERMISSION,
}

data class UpdateState(
    val installedVersion: String,
    /** A release newer than the installed app. */
    val release: ReleaseInfo? = null,
    val checking: Boolean = false,
    val stage: UpdateStage = UpdateStage.IDLE,
    val downloaded: Long = 0,
    val total: Long = 0,
    val error: UpdateError? = null,
    val lastCheckedAt: Long? = null,
    /** A debug build has another package name, so releases cannot replace it. */
    val debugBuild: Boolean = false,
)
