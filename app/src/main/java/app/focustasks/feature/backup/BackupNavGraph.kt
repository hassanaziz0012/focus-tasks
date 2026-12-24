package app.focustasks.feature.backup

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.BackupDest
import app.focustasks.core.nav.Navigator

fun NavGraphBuilder.backupNavGraph(navigator: Navigator) {
    composable<BackupDest> { BackupRoute(navigator) }
}
