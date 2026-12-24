package app.focustasks.feature.strict

import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppListType
import app.focustasks.data.db.StrictAppEntity
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.strict.StrictAction
import app.focustasks.domain.strict.StrictEngine
import app.focustasks.domain.strict.StrictRules
import app.focustasks.domain.strict.StrictSignals
import app.focustasks.domain.strict.StrictState
import app.focustasks.domain.strict.Violation
import app.focustasks.domain.strict.ViolationKind
import app.focustasks.domain.timer.FocusController
import app.focustasks.domain.timer.TimerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The phone, as far as strict mode looks at it. Only used between [start] and [stop], which bracket a running focus. */
interface StrictWorld {
    val essentials: Set<String>
    val phoneApps: Set<String>
    val canCover: Boolean

    /** [onChange] may be called from any thread. */
    suspend fun start(rules: StrictRules, onChange: () -> Unit)
    fun stop()

    /** Keeps the processor running for the next minute, so that the motion sensor works with the screen off. */
    fun stayAwake()

    fun appVisible(): Boolean
    fun screenUsable(): Boolean

    /** The app in front, or null without usage access. */
    fun foregroundApp(): String?
    fun faceDown(): Boolean?

    /** A call or an alarm is ringing or going on. */
    fun interrupted(): Boolean
}

/** What strict mode does to the user. */
interface StrictEffects {
    /** [millisLeft] until [penalty]; null when nothing follows. */
    fun warn(violation: Violation, millisLeft: Long?, penalty: StrictPenalty)
    fun clearWarning()
    fun buzz()
    fun cover(packageName: String)
    fun tellOutcome(kind: ViolationKind, penalty: StrictPenalty)
}

/**
 * Runs [StrictEngine] while a focus phase runs. It lives in the process that the timer's foreground service keeps alive and
 * only follows `controller.state`, so after process death it picks up from the restored timer.
 */
class StrictMonitor(
    private val controller: FocusController,
    private val settings: StateFlow<AppSettings>,
    private val listed: (AppListType) -> Flow<List<StrictAppEntity>>,
    private val world: StrictWorld,
    private val effects: StrictEffects,
    private val time: TimeSource,
    private val scope: CoroutineScope,
) : StrictGuard {
    private data class Session(val runId: String, val focusing: Boolean, val paused: Boolean)

    private val mutableStatus = MutableStateFlow(StrictStatus())
    override val status: StateFlow<StrictStatus> = mutableStatus.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var state = StrictState()

    @Volatile
    private var excusedUntil = Long.MIN_VALUE

    @Volatile
    private var leftWhileExcused = false

    fun launch(): Job = scope.launch {
        combine(
            controller.state.map(::sessionOf).distinctUntilChanged(),
            settings.map { it.strict }.distinctUntilChanged().flatMapLatest { strict ->
                listed(strict.listType).map { apps -> strict to apps.mapTo(mutableSetOf()) { it.packageName } }
            }.distinctUntilChanged(),
        ) { session, (strict, apps) -> session to rulesOf(strict, apps) }
            // A break, stop or finish cancels the loop at once.
            .collectLatest { (session, rules) -> follow(session, rules) }
    }

    @Volatile
    private var excusedRun = ""

    override fun excuseLeaving() {
        leftWhileExcused = false
        excusedRun = controller.state.value.runId
        excusedUntil = time.elapsedRealtime() + EXCUSE_MILLIS
    }

    override val isLeavingExcused: Boolean get() = time.elapsedRealtime() < excusedUntil

    private suspend fun follow(session: Session, rules: StrictRules) {
        if (!StrictEngine.needsWatching(state, rules, signals(session, watching = false))) {
            // Also decides whether this is a pause of our own, which is watched further.
            check(session, rules, watching = false)
            if (!StrictEngine.needsWatching(state, rules, signals(session, watching = false))) return
        }
        try {
            world.start(rules) { wake.trySend(Unit) }
            while (true) {
                if (rules.flipPhone && session.focusing) world.stayAwake()
                val signals = check(session, rules, watching = true)
                if (!StrictEngine.needsWatching(state, rules, signals)) break
                withTimeoutOrNull(StrictEngine.nextCheckMillis(state, rules, signals)) { wake.receive() }
            }
        } finally {
            world.stop()
        }
    }

    private fun check(session: Session, rules: StrictRules, watching: Boolean): StrictSignals {
        val signals = signals(session, watching)
        val now = time.elapsedRealtime()
        val step = StrictEngine.step(state, rules, signals, now)
        state = step.state
        step.actions.forEach { perform(it, rules, now) }
        val violation = state.violation
        mutableStatus.value = StrictStatus(
            active = rules.any && session.focusing,
            graceSecondsLeft = violation?.let { StrictEngine.secondsLeft(it, now) },
            violation = violation?.kind,
        )
        return signals
    }

    private fun signals(session: Session, watching: Boolean) = if (!watching) {
        StrictSignals(session.runId, session.focusing, session.paused)
    } else {
        val visible = world.appVisible()
        StrictSignals(
            runId = session.runId,
            focusing = session.focusing,
            paused = session.paused,
            appVisible = visible,
            screenUsable = world.screenUsable(),
            foregroundApp = world.foregroundApp(),
            faceDown = world.faceDown(),
            interrupted = world.interrupted(),
            leaveExcused = isExcused(visible, session.runId),
            canCover = world.canCover,
        )
    }

    private fun isExcused(visible: Boolean, runId: String): Boolean {
        // Meant for something else: the user is in the app and has begun another session since.
        if (visible && excusedRun != runId) excusedUntil = Long.MIN_VALUE
        val excused = isLeavingExcused
        if (excused && !visible) leftWhileExcused = true
        if (excused && visible && leftWhileExcused) excusedUntil = Long.MIN_VALUE
        return excused
    }

    private fun perform(action: StrictAction, rules: StrictRules, now: Long) {
        when (action) {
            is StrictAction.Warn -> effects.warn(action.violation, action.violation.deadline?.let { it - now }, rules.penalty)
            StrictAction.ClearWarning -> effects.clearWarning()
            StrictAction.Buzz -> effects.buzz()
            is StrictAction.CoverApp -> effects.cover(action.packageName)
            // On their own: changing the timer cancels the loop this is called from.
            is StrictAction.Penalise -> scope.launch { penalise(action) }
            is StrictAction.Resume -> scope.launch {
                if (controller.state.value.runId == action.runId) controller.resume()
            }
        }
    }

    private suspend fun penalise(action: StrictAction.Penalise) {
        val current = controller.state.value
        if (current.runId != action.runId || !current.isFocusing) return
        when (action.penalty) {
            StrictPenalty.WARN -> return
            StrictPenalty.PAUSE -> controller.pause()
            StrictPenalty.FAIL -> controller.stop(keepTime = false, reason = action.kind.reason)
        }
        effects.tellOutcome(action.kind, action.penalty)
    }

    private fun sessionOf(timer: TimerState) =
        Session(timer.runId, focusing = timer.isFocusing, paused = timer.isPaused && timer.isFocus)

    private fun rulesOf(strict: StrictSettings, apps: Set<String>): StrictRules {
        val rules = strict.rules
        return StrictRules(
            blockApps = StrictRule.BLOCK_APPS in rules,
            listType = strict.listType,
            listed = apps,
            essentials = if (StrictRule.BLOCK_APPS in rules) world.essentials else emptySet(),
            phoneApps = if (StrictRule.BLOCK_APPS in rules) world.phoneApps else emptySet(),
            flipPhone = StrictRule.FLIP_PHONE in rules,
            preventLeaving = StrictRule.STAY_IN_APP in rules,
            graceMillis = strict.gracePeriodSeconds * 1000L,
            penalty = strict.penalty,
        )
    }

    companion object {
        const val EXCUSE_MILLIS = 120_000L
    }
}
