package app.focustasks.feature.habits

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.HabitsDest

/** Habits, their reminders, and check-ins from linked focus time. */
class HabitsModule(@Suppress("unused") private val container: AppContainer) : FeatureModule {
    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.habits_title, R.string.habits_summary, R.drawable.ic_repeat, HabitsDest, MoreGroup.EXTRAS, order = 10),
    )
}
