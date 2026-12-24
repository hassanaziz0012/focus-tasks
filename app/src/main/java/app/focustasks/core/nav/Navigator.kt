package app.focustasks.core.nav

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/** What screens use to move around. An interface, so that tests can record calls. */
interface Navigator {
    fun navigate(dest: Dest)

    /** Leaves the current screen. Does nothing on the first one. */
    fun back()
}

class NavControllerNavigator(private val controller: NavController) : Navigator {
    override fun navigate(dest: Dest) {
        controller.navigate(dest) {
            launchSingleTop = true
            if (dest is TopLevelDest) {
                // Each tab keeps its own back stack.
                popUpTo(controller.graph.findStartDestination().id) { saveState = true }
                restoreState = true
            }
        }
    }

    override fun back() {
        if (controller.previousBackStackEntry != null) controller.popBackStack()
    }
}

/** For previews and tests. */
class RecordingNavigator : Navigator {
    val visited = mutableListOf<Dest>()
    var backCount = 0
        private set

    override fun navigate(dest: Dest) {
        visited += dest
    }

    override fun back() {
        backCount++
    }
}
