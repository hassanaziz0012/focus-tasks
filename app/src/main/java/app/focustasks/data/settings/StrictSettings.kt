package app.focustasks.data.settings

import app.focustasks.data.db.AppListType
import kotlinx.serialization.Serializable

enum class StrictPenalty { WARN, PAUSE, FAIL }

enum class StrictRule { BLOCK_APPS, FLIP_PHONE, STAY_IN_APP }

@Serializable
data class StrictSettings(
    /** Master switch. The three modes below keep their value while it is off. */
    val enabled: Boolean = false,
    val blockApps: Boolean = false,
    /** Block the listed apps, or everything except them. */
    val listType: AppListType = AppListType.BLOCK,
    val flipPhone: Boolean = false,
    val preventLeaving: Boolean = false,
    val gracePeriodSeconds: Int = 10,
    val penalty: StrictPenalty = StrictPenalty.FAIL,
) {
    /** The rules in force. */
    val rules: Set<StrictRule>
        get() = if (enabled) StrictRule.entries.filterTo(mutableSetOf(), ::isChosen) else emptySet()

    fun isChosen(rule: StrictRule): Boolean = when (rule) {
        StrictRule.BLOCK_APPS -> blockApps
        StrictRule.FLIP_PHONE -> flipPhone
        StrictRule.STAY_IN_APP -> preventLeaving
    }

    /** Switching on without a rule picks the one that needs no permission. */
    fun withEnabled(on: Boolean): StrictSettings =
        if (on && StrictRule.entries.none(::isChosen)) copy(enabled = true, preventLeaving = true) else copy(enabled = on)

    /** Choosing a rule switches strict mode on; removing the last one switches it off. */
    fun withRule(rule: StrictRule, on: Boolean): StrictSettings {
        // Rules left over from before it was switched off do not come back unasked.
        val base = if (enabled) this else copy(blockApps = false, flipPhone = false, preventLeaving = false)
        val next = when (rule) {
            StrictRule.BLOCK_APPS -> base.copy(blockApps = on)
            StrictRule.FLIP_PHONE -> base.copy(flipPhone = on)
            StrictRule.STAY_IN_APP -> base.copy(preventLeaving = on)
        }
        return next.copy(enabled = StrictRule.entries.any(next::isChosen))
    }
}
