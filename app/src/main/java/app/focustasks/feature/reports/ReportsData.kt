package app.focustasks.feature.reports

import app.focustasks.core.AppContainer
import app.focustasks.domain.reports.CompletedTask
import app.focustasks.domain.reports.ProjectInfo
import app.focustasks.domain.reports.ReportCalendar
import app.focustasks.domain.reports.ReportData
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Everything reports are computed from, live. */
fun AppContainer.observeReportData(): Flow<ReportData> = combine(
    sessions.observe(0, Long.MAX_VALUE),
    tasks.observeCompleted(0, Long.MAX_VALUE),
    tasks.observe(TaskScope.Smart(SmartList.ALL)),
    projects.observeAllProjects(),
) { records, completed, open, allProjects ->
    ReportData(
        sessions = records,
        completed = completed.map { CompletedTask(it.task.id, it.task.completedAt ?: 0, it.task.projectId) },
        projects = allProjects.associate { it.id to ProjectInfo(it.name, it.color) },
        taskTitles = (open + completed).associate { it.task.id to it.task.title },
    )
}

/** The user's days right now; take a new one after settings or the time zone change. */
fun AppContainer.reportCalendar(): ReportCalendar {
    val general = settings.settings.value.general
    return ReportCalendar(
        zone = time.zone(),
        dayStartMinutes = time.dayStartMinutes(),
        weekStart = general.firstDayOfWeek(context.resources.configuration.locales[0]),
    )
}
