package app.focustasks.domain.strict

import app.focustasks.data.db.AppListType
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.domain.timer.StopReason

enum class ViolationKind(val reason: StopReason) {
    BLOCKED_APP(StopReason.BLOCKED_APP),
    PHONE_LIFTED(StopReason.PHONE_LIFTED),
    LEFT_APP(StopReason.LEFT_APP),
}

/** What the user asked for. */
data class StrictRules(
    val blockApps: Boolean = false,
    val listType: AppListType = AppListType.BLOCK,
    /** The apps on the list named by [listType]. */
    val listed: Set<String> = emptySet(),
    /** Never blocked, whatever the list says: phone, home screen, system, settings, clock, this app. */
    val essentials: Set<String> = emptySet(),
    /** Using one of these suspends every rule. Part of [essentials]. */
    val phoneApps: Set<String> = emptySet(),
    val flipPhone: Boolean = false,
    val preventLeaving: Boolean = false,
    val graceMillis: Long = 10_000,
    val penalty: StrictPenalty = StrictPenalty.FAIL,
) {
    val any: Boolean get() = blockApps || flipPhone || preventLeaving

    fun blocks(packageName: String): Boolean = blockApps && packageName !in essentials && when (listType) {
        AppListType.BLOCK -> packageName in listed
        AppListType.ALLOW -> packageName !in listed
    }
}

/** What is going on right now. */
data class StrictSignals(
    val runId: String,
    /** A focus phase is running. Nothing is ever enforced otherwise. */
    val focusing: Boolean,
    /** A focus phase is paused. */
    val paused: Boolean = false,
    /** One of our own screens can be seen. */
    val appVisible: Boolean = true,
    /** The screen is on and unlocked. */
    val screenUsable: Boolean = true,
    /** Null when unknown, for example without usage access. */
    val foregroundApp: String? = null,
    /** Null without a sensor or before its first reading. */
    val faceDown: Boolean? = null,
    /** A call or an alarm is ringing or going on. */
    val interrupted: Boolean = false,
    /** We sent the user out of the app ourselves, for example to a settings page. */
    val leaveExcused: Boolean = false,
    /** We may put our blocking screen over another app. */
    val canCover: Boolean = false,
)

/** A broken rule. Times are on the `elapsedRealtime` clock. */
data class Violation(
    val kind: ViolationKind,
    val app: String? = null,
    val since: Long,
    /** When the penalty follows. Null when the user only wants warnings. */
    val deadline: Long?,
    /** The phone has not been put face down yet since focusing began. */
    val notYetFaceDown: Boolean = false,
    val warned: Boolean = false,
    val lastCover: Long? = null,
    val lastBuzz: Long? = null,
    val penalised: Boolean = false,
)

data class StrictState(
    val runId: String = "",
    val violation: Violation? = null,
    val wasFaceDown: Boolean = false,
    /** We paused because the phone was lifted, so putting it down again resumes. */
    val pausedByFlip: Boolean = false,
)

sealed interface StrictAction {
    /** Tell the user what is wrong. Repeated when the problem changes. */
    data class Warn(val violation: Violation) : StrictAction
    data object ClearWarning : StrictAction
    data object Buzz : StrictAction
    data class CoverApp(val packageName: String) : StrictAction
    data class Penalise(val runId: String, val kind: ViolationKind, val penalty: StrictPenalty) : StrictAction
    data class Resume(val runId: String) : StrictAction
}

data class StrictStep(val state: StrictState, val actions: List<StrictAction> = emptyList())

/** Strict mode's decisions. Pure: call [step] whenever something changes and at the latest after [nextCheckMillis]. */
object StrictEngine {
    /** Time to turn the phone over at the start, unless the grace period is longer. */
    const val FLIP_START_MILLIS = 15_000L
    const val COVER_AGAIN_MILLIS = 2_000L
    const val BUZZ_EVERY_MILLIS = 2_500L

    /** The blocking screen is warning enough; only warn when it did not show up. */
    const val COVERED_WARNING_DELAY = 2_500L

    /** Rotation and going through another screen look like leaving for a moment. */
    const val LEFT_WARNING_DELAY = 1_000L

    fun step(state: StrictState, rules: StrictRules, signals: StrictSignals, now: Long): StrictStep {
        val known = if (state.runId == signals.runId) {
            state
        } else {
            StrictState(runId = signals.runId, violation = state.violation)
        }
        if (!signals.focusing || !rules.any) return rest(known, rules, signals)

        val focusing = known.copy(
            violation = known.violation.takeIf { state.runId == signals.runId },
            pausedByFlip = false,
            wasFaceDown = known.wasFaceDown || signals.faceDown == true,
        )
        val stale = clearing(known.violation).takeIf { state.runId != signals.runId }.orEmpty()
        val breach = breach(focusing, rules, signals)
            ?: return StrictStep(focusing.copy(violation = null), stale + clearing(focusing.violation))

        val actions = stale.toMutableList()
        val old = focusing.violation
        val changed = old == null || old.kind != breach.kind || old.app != breach.app
        // Swapping one problem for another does not buy time.
        val since = old?.since ?: now
        val grace = if (breach.notYetFaceDown) maxOf(rules.graceMillis, FLIP_START_MILLIS) else rules.graceMillis
        var violation = Violation(
            kind = breach.kind,
            app = breach.app,
            since = since,
            deadline = if (rules.penalty == StrictPenalty.WARN) null else since + grace,
            notYetFaceDown = breach.notYetFaceDown,
            warned = !changed && old.warned,
            lastCover = old?.lastCover.takeIf { !changed },
            lastBuzz = old?.lastBuzz,
            penalised = old?.penalised == true,
        )

        val covering = breach.kind == ViolationKind.BLOCKED_APP && signals.canCover
        if (covering && breach.app != null && now - (violation.lastCover ?: Long.MIN_VALUE / 2) >= COVER_AGAIN_MILLIS) {
            actions += StrictAction.CoverApp(breach.app)
            violation = violation.copy(lastCover = now)
        }
        val warningDelay = when {
            covering -> COVERED_WARNING_DELAY
            breach.kind == ViolationKind.LEFT_APP -> LEFT_WARNING_DELAY
            else -> 0
        }
        if (now - since >= warningDelay) {
            if (!violation.warned) {
                violation = violation.copy(warned = true)
                actions += StrictAction.Warn(violation)
            }
            if (now < since + grace && now - (violation.lastBuzz ?: Long.MIN_VALUE / 2) >= BUZZ_EVERY_MILLIS) {
                violation = violation.copy(lastBuzz = now)
                actions += StrictAction.Buzz
            }
        }
        val deadline = violation.deadline
        if (deadline != null && now >= deadline && !violation.penalised) {
            violation = violation.copy(penalised = true)
            actions += StrictAction.Penalise(signals.runId, breach.kind, rules.penalty)
        }
        return StrictStep(focusing.copy(violation = violation), actions)
    }

    /** False once there is nothing left to wait for until the timer or the rules change. */
    fun needsWatching(state: StrictState, rules: StrictRules, signals: StrictSignals): Boolean =
        rules.any && (signals.focusing || (state.pausedByFlip && signals.paused && rules.flipPhone))

    fun nextCheckMillis(state: StrictState, rules: StrictRules, signals: StrictSignals): Long = when {
        state.violation != null && !state.violation.penalised -> 250
        signals.screenUsable && (rules.blockApps || rules.preventLeaving) -> 1_000
        else -> 15_000
    }

    /** Whole seconds until the penalty, for display. */
    fun secondsLeft(violation: Violation, now: Long): Int? =
        violation.deadline?.let { ((it - now).coerceAtLeast(0) + 999) / 1000 }?.toInt()

    /** Break, stop, finish or pause: lift everything at once. Only a pause of our own is still watched. */
    private fun rest(state: StrictState, rules: StrictRules, signals: StrictSignals): StrictStep {
        val old = state.violation
        val pausedByFlip = signals.paused && rules.flipPhone && state.runId == signals.runId &&
            (state.pausedByFlip || (old?.kind == ViolationKind.PHONE_LIFTED && old.penalised && rules.penalty == StrictPenalty.PAUSE))
        val actions = clearing(old)
        val resting = StrictState(runId = signals.runId, pausedByFlip = pausedByFlip)
        return if (pausedByFlip && signals.faceDown == true && !signals.interrupted) {
            StrictStep(resting.copy(pausedByFlip = false), actions + StrictAction.Resume(signals.runId))
        } else {
            StrictStep(resting, actions)
        }
    }

    private fun clearing(violation: Violation?): List<StrictAction> =
        if (violation?.warned == true) listOf(StrictAction.ClearWarning) else emptyList()

    private class Breach(val kind: ViolationKind, val app: String? = null, val notYetFaceDown: Boolean = false)

    private fun breach(state: StrictState, rules: StrictRules, signals: StrictSignals): Breach? {
        val app = signals.foregroundApp.takeIf { signals.screenUsable }
        return when {
            signals.interrupted || app in rules.phoneApps -> null
            app != null && rules.blocks(app) -> Breach(ViolationKind.BLOCKED_APP, app)
            rules.flipPhone && signals.faceDown == false ->
                Breach(ViolationKind.PHONE_LIFTED, notYetFaceDown = !state.wasFaceDown)
            rules.preventLeaving && !signals.appVisible && signals.screenUsable && !signals.leaveExcused ->
                Breach(ViolationKind.LEFT_APP)
            else -> null
        }
    }
}
