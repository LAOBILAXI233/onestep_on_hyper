
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.leaf.hyperdragshare.codex

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

@Composable
fun rememberDragDropState(
    lazyListState: LazyListState,
    onMove: (Any, Any) -> Boolean,
    canDrag: (Any) -> Boolean = { true },
    onDragFinished: () -> Unit = {},
): DragDropState {
    val currentOnMove by rememberUpdatedState(onMove)
    val currentCanDrag by rememberUpdatedState(canDrag)
    val currentOnDragFinished by rememberUpdatedState(onDragFinished)
    val scope = rememberCoroutineScope()
    val state = remember(lazyListState) {
        DragDropState(
            state = lazyListState,
            onMove = { from, to -> currentOnMove(from, to) },
            canDrag = { currentCanDrag(it) },
            onDragFinished = { currentOnDragFinished() },
            scope = scope,
        )
    }

    LaunchedEffect(state) {
        while (true) {
            state.scrollRequests.receive()
            val delta = state.takeScrollDelta()
            if (delta != 0f && lazyListState.scrollBy(delta) != 0f) {
                state.onDrag(Offset.Zero, autoScroll = false)
            }
        }
    }
    return state
}

class DragDropState internal constructor(
    private val state: LazyListState,
    private val onMove: (Any, Any) -> Boolean,
    private val canDrag: (Any) -> Boolean,
    private val onDragFinished: () -> Unit,
    private val scope: CoroutineScope,
) {
    var draggingItemKey by mutableStateOf<Any?>(null)
        private set

    internal val scrollRequests = Channel<Unit>(Channel.CONFLATED)
    private var pendingScroll = 0f
    private var draggingItemSize = 0
    private var lastMove: MovePosition? = null

    private var draggingItemDraggedDelta by mutableFloatStateOf(0f)
    private var draggingItemInitialOffset by mutableIntStateOf(0)

    internal val draggingItemOffset: Float
        get() = draggingItemLayoutInfo?.let { item ->
            draggingItemInitialOffset + draggingItemDraggedDelta - item.offset
        } ?: 0f

    private val draggingItemLayoutInfo: LazyListItemInfo?
        get() = state.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key == draggingItemKey
        }

    internal var previousDraggedItemKey by mutableStateOf<Any?>(null)
        private set

    internal var previousItemOffset = Animatable(0f)
        private set

    internal fun onDragStart(offset: Offset): Boolean {
        val finalY = offset.y.toInt() - state.layoutInfo.beforeContentPadding
        val item = state.layoutInfo.visibleItemsInfo
            .firstOrNull { item -> finalY in item.offset..(item.offset + item.size) && canDrag(item.key) }
            ?: return false
        draggingItemKey = item.key
        draggingItemInitialOffset = item.offset
        draggingItemSize = item.size
        return true
    }

    internal fun onDragInterrupted() {
        if (draggingItemKey != null) {
            val key = draggingItemKey
            previousDraggedItemKey = key
            val startOffset = draggingItemOffset
            scope.launch {
                previousItemOffset.snapTo(startOffset)
                previousItemOffset.animateTo(
                    0f,
                    spring(
                        stiffness = Spring.StiffnessMediumLow,
                        visibilityThreshold = 1f,
                    ),
                )
                if (previousDraggedItemKey == key) previousDraggedItemKey = null
            }
            onDragFinished()
        }
        draggingItemDraggedDelta = 0f
        draggingItemKey = null
        draggingItemInitialOffset = 0
        draggingItemSize = 0
        pendingScroll = 0f
        lastMove = null
    }

    internal fun scrollDuringDrag(delta: Float) {
        if (draggingItemKey == null || delta == 0f) return
        pendingScroll += delta
        scrollRequests.trySend(Unit)
    }

    internal fun takeScrollDelta(): Float = pendingScroll.also { pendingScroll = 0f }

    internal fun onDrag(offset: Offset, autoScroll: Boolean) {
        val key = draggingItemKey ?: return
        draggingItemDraggedDelta += offset.y

        val draggingItem = draggingItemLayoutInfo
        val startOffset = draggingItemInitialOffset + draggingItemDraggedDelta
        val endOffset = startOffset + draggingItemSize
        val middleOffset = startOffset + draggingItemSize / 2f
        val targetItem = state.layoutInfo.visibleItemsInfo.find { item ->
            if (key == item.key || middleOffset.toInt() !in item.offset..item.offsetEnd || !canDrag(item.key)) {
                false
            } else {
                val targetMiddle = item.offset + item.size / 2f
                draggingItem == null || if (item.index > draggingItem.index) {
                    middleOffset >= targetMiddle
                } else {
                    middleOffset <= targetMiddle
                }
            }
        }
        val move = targetItem?.let { MovePosition(it.key, draggingItem?.index ?: -1, it.index) }
        if (move != null && move != lastMove && onMove(key, move.target)) {
            lastMove = move
            if (autoScroll && (move.from == state.firstVisibleItemIndex || move.to == state.firstVisibleItemIndex)) {
                state.requestScrollToItem(
                    state.firstVisibleItemIndex,
                    state.firstVisibleItemScrollOffset,
                )
            }
        } else if (autoScroll) {
            val overscroll = when {
                draggingItemDraggedDelta > 0 ->
                    (endOffset - state.layoutInfo.viewportEndOffset).coerceAtLeast(0f)
                draggingItemDraggedDelta < 0 ->
                    (startOffset - state.layoutInfo.viewportStartOffset -
                        state.layoutInfo.beforeContentPadding).coerceAtMost(0f)
                else -> 0f
            }
            scrollDuringDrag(overscroll)
        }
    }

    private data class MovePosition(val target: Any, val from: Int, val to: Int)

    private val LazyListItemInfo.offsetEnd: Int
        get() = offset + size
}

fun Modifier.dragContainer(dragDropState: DragDropState): Modifier = pointerInput(dragDropState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        if (hold.id != down.id || !dragDropState.onDragStart(hold.position)) return@awaitEachGesture
        var scrollPointer: PointerId? = null
        try {
            while (true) {
                val changes = awaitPointerEvent().changes
                val drag = changes.firstOrNull { it.id == down.id } ?: break
                if (!drag.pressed) {
                    drag.consume()
                    break
                }
                val scroll = changes.firstOrNull { it.id == scrollPointer && it.pressed }
                    ?: changes.firstOrNull { it.id != drag.id && it.pressed }
                scrollPointer = scroll?.id
                if (scroll != null) {
                    dragDropState.scrollDuringDrag(-scroll.positionChange().y)
                    scroll.consume()
                }
                dragDropState.onDrag(drag.positionChange(), autoScroll = scroll == null)
                drag.consume()
            }
        } finally {
            dragDropState.onDragInterrupted()
        }
    }
}

@Composable
fun LazyItemScope.DraggableItem(
    dragDropState: DragDropState,
    itemKey: Any,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(isDragging: Boolean) -> Unit,
) {
    val dragging = itemKey == dragDropState.draggingItemKey
    val draggingModifier = when {
        dragging -> Modifier
            .zIndex(1f)
            .graphicsLayer { translationY = dragDropState.draggingItemOffset }
        itemKey == dragDropState.previousDraggedItemKey -> Modifier
            .zIndex(1f)
            .graphicsLayer { translationY = dragDropState.previousItemOffset.value }
        dragDropState.draggingItemKey != null -> Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
        else -> Modifier
    }
    Column(modifier = modifier.then(draggingModifier)) {
        content(dragging)
    }
}
