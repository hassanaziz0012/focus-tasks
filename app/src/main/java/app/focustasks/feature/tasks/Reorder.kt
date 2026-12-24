package app.focustasks.feature.tasks

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.focustasks.R

/**
 * Drag and drop inside a LazyColumn. The caller keeps the order: [onMove] is asked to put one key in the place of
 * another and returns false when that is not allowed. [onDrop] stores the result.
 */
@Stable
class ReorderState(
    private val listState: LazyListState,
    private val onMove: (from: Any, to: Any) -> Boolean,
    private val onDrop: () -> Unit,
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    /** Where the top of the dragged row should be, in list coordinates. */
    private var top by mutableFloatStateOf(0f)
    private var movedIn: LazyListLayoutInfo? = null

    private val dragged: LazyListItemInfo?
        get() = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingKey }

    internal val offset: Float get() = dragged?.let { top - it.offset } ?: 0f

    internal fun start(key: Any) {
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        draggingKey = key
        top = item.offset.toFloat()
        movedIn = null
    }

    internal fun dragBy(delta: Float) {
        top += delta
        swapIfNeeded()
    }

    internal fun end() {
        if (draggingKey == null) return
        draggingKey = null
        onDrop()
    }

    private fun swapIfNeeded() {
        val layout = listState.layoutInfo
        // After a move the list needs one layout before positions are true again.
        if (layout === movedIn) return
        val item = dragged ?: return
        val middle = top + item.size / 2f
        val target = layout.visibleItemsInfo.firstOrNull {
            it.key != item.key && middle.toInt() in it.offset..(it.offset + it.size) &&
                // Only when the dragged row would really land past the middle, or tall rows flip back and forth.
                if (it.index > item.index) top + item.size > it.offset + it.size / 2f else top < it.offset + it.size / 2f
        } ?: return
        if (onMove(item.key, target.key)) {
            movedIn = layout
            // Else the list would scroll along with its first row.
            if (item.index == listState.firstVisibleItemIndex || target.index == listState.firstVisibleItemIndex) {
                listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
    }

    /** Scrolls while the row is held at an edge. */
    internal suspend fun autoScroll() {
        while (true) {
            withFrameNanos { }
            val item = dragged ?: continue
            val layout = listState.layoutInfo
            val above = layout.viewportStartOffset + layout.beforeContentPadding - top
            val below = top + item.size - (layout.viewportEndOffset - layout.afterContentPadding)
            val speed = when {
                above > 0 -> -above
                below > 0 -> below
                else -> 0f
            }
            if (speed != 0f && listState.scrollBy((speed / 6).coerceIn(-28f, 28f)) != 0f) swapIfNeeded()
        }
    }
}

@Composable
fun rememberReorderState(listState: LazyListState, onMove: (Any, Any) -> Boolean, onDrop: () -> Unit): ReorderState {
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    val state = remember(listState) { ReorderState(listState, { a, b -> move(a, b) }, { drop() }) }
    if (state.draggingKey != null) LaunchedEffect(state) { state.autoScroll() }
    return state
}

/** Lifts the row while it is dragged. */
@Composable
fun Modifier.reorderable(state: ReorderState, key: Any): Modifier =
    if (state.draggingKey != key) {
        this
    } else {
        zIndex(1f).graphicsLayer { translationY = state.offset }.shadow(6.dp, MaterialTheme.shapes.large)
    }

/** Drag it, or use its accessibility actions to move one place at a time. */
@Composable
fun DragHandle(
    state: ReorderState,
    key: Any,
    name: String,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val description = stringResource(R.string.tasks_reorder_handle, name)
    val up = stringResource(R.string.tasks_move_up)
    val down = stringResource(R.string.tasks_move_down)
    Icon(
        painterResource(R.drawable.ic_drag_indicator),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .size(48.dp)
            // Its own stop for screen readers, not a part of the row.
            .semantics(mergeDescendants = true) {
                contentDescription = description
                customActions = listOfNotNull(
                    onMoveUp?.let { CustomAccessibilityAction(up) { it(); true } },
                    onMoveDown?.let { CustomAccessibilityAction(down) { it(); true } },
                )
            }
            .pointerInput(state, key) {
                detectDragGestures(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        state.start(key)
                    },
                    onDragEnd = state::end,
                    onDragCancel = state::end,
                    onDrag = { change, amount ->
                        change.consume()
                        state.dragBy(amount.y)
                    },
                )
            }
            .padding(12.dp),
    )
}
