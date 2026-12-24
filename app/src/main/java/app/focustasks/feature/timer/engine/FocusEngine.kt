package app.focustasks.feature.timer.engine

import android.util.Log
import app.focustasks.core.JsonStore
import app.focustasks.core.TimeSource
import app.focustasks.domain.timer.FocusController
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.domain.timer.SessionDraft
import app.focustasks.domain.timer.StopReason
import app.focustasks.domain.timer.TimerCommand
import app.focustasks.domain.timer.TimerConfig
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerReducer
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStep
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * What is on disk. [outbox] holds ended phases that are not yet recorded and reported to everyone; it is written
 * together with the state, so a crash at any point loses nothing.
 */
@Serializable
data class TimerSnapshot(
    val state: TimerState = TimerState(),
    val outbox: List<TimerStep> = emptyList(),
)

/** What the engine does to the outside world. */
interface TimerEffects {
    /** Arms or cancels alarms and starts the service, for the state that was just saved. Must not throw. */
    fun apply(state: TimerState, startedByUser: Boolean)
    suspend fun configFor(link: FocusLink): TimerConfig

    /** Writes the record and returns its row id. Repeating it is harmless. */
    suspend fun record(session: SessionDraft): Long

    /** Shows the "phase ended" notification. Must not throw. */
    fun phaseEnded(event: FocusEvent.Completed, state: TimerState)
}

/**
 * The one timer. Every change goes: catch up and reduce, save, publish, alarms and service, records, observers.
 * Records and observers run in order on their own coroutine, so a slow observer never delays the timer.
 */
class FocusEngine(
    private val store: JsonStore<TimerSnapshot>,
    private val time: TimeSource,
    private val effects: TimerEffects,
    private val observers: () -> List<FocusObserver>,
    private val dispatcher: CoroutineDispatcher,
    scope: CoroutineScope,
    newRunId: () -> String = { UUID.randomUUID().toString() },
) : FocusController {
    private val reducer = TimerReducer(newRunId)
    private val mutex = Mutex()

    // One small file, needed by whoever looks at the state first: a widget, the service, the first frame.
    private var snapshot = runBlocking { store.get() }

    /** What the last process did not finish. A command may add to the outbox before [restore] runs. */
    private var leftover = snapshot.outbox
    private val mutableState = MutableStateFlow(snapshot.state)
    private val mutableEvents = MutableSharedFlow<FocusEvent>(extraBufferCapacity = 64)
    override val state: StateFlow<TimerState> = mutableState.asStateFlow()
    override val events: SharedFlow<FocusEvent> = mutableEvents.asSharedFlow()

    private sealed interface Delivery {
        data class State(val state: TimerState) : Delivery
        data class Step(val step: TimerStep) : Delivery
        data class Marker(val reached: CompletableDeferred<Unit>) : Delivery
    }

    private val deliveries = Channel<Delivery>(Channel.UNLIMITED)

    init {
        scope.launch(dispatcher) { for (delivery in deliveries) deliver(delivery) }
    }

    override suspend fun start(phase: TimerPhase?) = dispatch(TimerCommand.Start(phase))
    override suspend fun pause() = dispatch(TimerCommand.Pause)
    override suspend fun resume() = dispatch(TimerCommand.Resume)
    override suspend fun skip() = dispatch(TimerCommand.Skip)
    override suspend fun stop(keepTime: Boolean, reason: StopReason) = dispatch(TimerCommand.Stop(keepTime, reason))
    override suspend fun extend(millis: Long) = dispatch(TimerCommand.Extend(millis))
    override suspend fun linkTask(link: FocusLink) = dispatch(TimerCommand.LinkTask(link))
    override suspend fun setMode(mode: TimerMode) = dispatch(TimerCommand.SetMode(mode))

    /** Ends the phase if its time is up, and sets the alarms again. For alarms, clock changes and changed settings. */
    suspend fun catchUp() = dispatch(TimerCommand.PhaseEnded)

    /** Once per process start: finishes what the last process could not, and tells observers where the timer stands. */
    suspend fun restore() = withContext(dispatcher + NonCancellable) {
        mutex.withLock {
            leftover.forEach { step ->
                val event = step.event
                deliveries.send(Delivery.Step(if (event is FocusEvent.Completed) step.copy(event = event.copy(late = true)) else step))
            }
            leftover = emptyList()
            run(TimerCommand.PhaseEnded, announce = true)
        }
    }

    /** Waits until everything that happened so far is recorded and all observers know. */
    suspend fun awaitDelivered() {
        val marker = Delivery.Marker(CompletableDeferred())
        // Behind a command that has published its state but not sent its events yet.
        mutex.withLock { deliveries.send(marker) }
        marker.reached.await()
    }

    /** Not cancellable: a closing screen must not leave a saved state without its alarm. */
    private suspend fun dispatch(command: TimerCommand) = withContext(dispatcher + NonCancellable) {
        mutex.withLock { run(command, announce = false) }
    }

    private suspend fun run(command: TimerCommand, announce: Boolean) {
        val old = snapshot.state
        val transition = reducer.reduce(old, command, time.stamp(), effects.configFor(old.link))
        val next = transition.state
        val toKeep = transition.steps.filter { it.isEnd }
        if (next != old || toKeep.isNotEmpty()) {
            snapshot = try {
                store.update { it.copy(state = next, outbox = it.outbox + toKeep) }
            } catch (e: java.io.IOException) {
                // A full disk must not stop the timer. The next change saves the state again.
                Log.e(TAG, "Could not save the timer", e)
                snapshot.copy(state = next, outbox = snapshot.outbox + toKeep)
            }
        }
        mutableState.value = next
        effects.apply(next, startedByUser = command != TimerCommand.PhaseEnded)
        if (next != old || announce) deliveries.send(Delivery.State(next))
        transition.steps.forEach { deliveries.send(Delivery.Step(it)) }
    }

    private suspend fun deliver(delivery: Delivery) {
        when (delivery) {
            is Delivery.State -> tellObservers { it.onStateChanged(delivery.state) }
            is Delivery.Marker -> delivery.reached.complete(Unit)
            is Delivery.Step -> {
                val step = delivery.step
                val event = try {
                    step.session?.let { step.event.withSession(effects.record(it)) } ?: step.event
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Stays in the outbox, so the next start tries again.
                    Log.e(TAG, "Could not record the session", e)
                    return
                }
                if (event is FocusEvent.Completed && !event.late) effects.phaseEnded(event, state.value)
                mutableEvents.emit(event)
                tellObservers { it.onEvent(event) }
                if (step.isEnd) forget(step)
            }
        }
    }

    private suspend fun forget(step: TimerStep) = mutex.withLock {
        try {
            snapshot = store.update { saved -> saved.copy(outbox = saved.outbox.filterNot { it.event.state.runId == step.event.state.runId }) }
        } catch (e: java.io.IOException) {
            Log.e(TAG, "Could not clear the outbox", e)
        }
    }

    private suspend fun tellObservers(block: suspend (FocusObserver) -> Unit) = observers().forEach { observer ->
        try {
            block(observer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "${observer::class.simpleName} failed", e)
        }
    }

    private val TimerStep.isEnd get() = event is FocusEvent.Completed || event is FocusEvent.Abandoned

    /** Only focus sessions are announced with their id; breaks are recorded for the timeline alone. */
    private fun FocusEvent.withSession(id: Long): FocusEvent = when {
        !state.isFocus -> this
        this is FocusEvent.Completed -> copy(sessionId = id)
        this is FocusEvent.Abandoned -> copy(sessionId = id)
        else -> this
    }

    private companion object {
        const val TAG = "FocusTimer"
    }
}
