package app.focustasks.feature.reports

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.focustasks.core.nav.FocusRecordsDest
import app.focustasks.core.nav.GoalsDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.RecordEditorDest
import app.focustasks.core.nav.ReportsDest

fun NavGraphBuilder.reportsNavGraph(navigator: Navigator) {
    composable<ReportsDest> { ReportsRoute(navigator) }
    composable<FocusRecordsDest> { FocusRecordsRoute(navigator) }
    composable<RecordEditorDest> { entry ->
        val args = entry.toRoute<RecordEditorDest>()
        RecordEditorRoute(args.sessionId, args.date, navigator)
    }
    composable<GoalsDest> { GoalsRoute(navigator) }
}
