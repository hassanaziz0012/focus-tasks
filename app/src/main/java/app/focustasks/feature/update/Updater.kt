package app.focustasks.feature.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For the More tab and other screens that hint at a new version. The full state belongs to this package. */
interface Updater {
    /** Version name of a newer release the user has not skipped, else null. */
    val availableVersion: StateFlow<String?>
}

object NoUpdater : Updater {
    override val availableVersion: StateFlow<String?> = MutableStateFlow(null)
}
