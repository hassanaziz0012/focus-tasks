package app.focustasks.feature.timer.floating

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.focustasks.core.AppContainer
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.theme.FocusTasksTheme
import app.focustasks.feature.timer.engine.TimerAction
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class FloatingPosition(val x: Int = 48, val y: Int = 240)

/** The small timer over other apps. Shown while a phase is active and the app is not on screen. */
class FloatingTimer(
    private val container: AppContainer,
    private val appOnScreen: Flow<Boolean> = ProcessLifecycleOwner.get().lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) },
) {
    private val context: Context get() = container.context
    private val windows by lazy { context.getSystemService<WindowManager>()!! }
    private val positions by lazy { container.stores.create("floating_timer", FloatingPosition.serializer(), FloatingPosition()) }
    private var shown: Overlay? = null

    /** Closed by the user; comes back the next time the app is left. */
    private var closed = false

    fun follow() {
        container.appScope.launch(container.dispatchers.main) {
            combine(
                container.focusController.state.map { it.isActive }.distinctUntilChanged(),
                container.settings.settings.map { it.timer.floatingTimer to it.timer.floatingTimerOpacity }.distinctUntilChanged(),
                appOnScreen.distinctUntilChanged(),
            ) { active, (wanted, opacity), onScreen ->
                if (onScreen) closed = false
                if (active && wanted && !onScreen) opacity else null
            }.collect { opacity ->
                if (opacity == null || closed || !AppPermission.OVERLAY.isGranted(context)) hide() else show(opacity)
            }
        }
    }

    private suspend fun show(opacity: Float) {
        shown?.let {
            it.alpha = opacity
            return
        }
        val screen = context.resources.displayMetrics
        val saved = positions.get()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // The screen may have been turned since.
            x = saved.x.coerceIn(0, (screen.widthPixels * 2 / 3).coerceAtLeast(0))
            y = saved.y.coerceIn(0, (screen.heightPixels * 5 / 6).coerceAtLeast(0))
        }
        val overlay = Overlay(params).apply { alpha = opacity }
        try {
            windows.addView(overlay, params)
            shown = overlay
        } catch (e: RuntimeException) {
            // The permission was taken away, or the device has no overlays.
            Log.w("FocusTimer", "No floating timer", e)
        }
    }

    private fun hide() {
        val overlay = shown ?: return
        shown = null
        overlay.owner.destroy()
        // Not `removeView`, which leaves the window up until the next frame.
        windows.removeViewImmediate(overlay)
    }

    @SuppressLint("ViewConstructor")
    private inner class Overlay(private val params: WindowManager.LayoutParams) : FrameLayout(context) {
        val owner = OverlayOwner()
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0

        init {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            owner.resume()
            addView(
                ComposeView(context).apply {
                    setContent {
                        val settings by container.settings.settings.collectAsStateWithLifecycle()
                        val state by container.focusController.state.collectAsStateWithLifecycle()
                        CompositionLocalProvider(LocalAppContainer provides container) {
                            FocusTasksTheme(settings.appearance) {
                                FloatingTimerContent(
                                    state = state,
                                    onOpen = { context.startActivity(DeepLink.Timer.intent(context)) },
                                    onToggle = {
                                        container.appScope.launch {
                                            container.timerModule.perform(if (state.isRunning) TimerAction.PAUSE else TimerAction.RESUME)
                                        }
                                    },
                                    onClose = {
                                        closed = true
                                        hide()
                                    },
                                )
                            }
                        }
                    }
                },
            )
        }

        /** Buttons get taps; a finger that moves drags the window. */
        override fun onInterceptTouchEvent(event: MotionEvent): Boolean = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                startX = params.x
                startY = params.y
                false
            }

            MotionEvent.ACTION_MOVE -> abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop
            else -> false
        }

        @SuppressLint("ClickableViewAccessibility") // Only drags arrive here.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    windows.updateViewLayout(this, params)
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    container.appScope.launch { positions.update { FloatingPosition(params.x, params.y) } }
            }
            return true
        }
    }
}

/** What Compose needs from an activity, for a window without one. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    fun resume() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
