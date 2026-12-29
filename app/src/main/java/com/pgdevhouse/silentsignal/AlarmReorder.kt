package com.pgdevhouse.silentsignal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Track a drag in scroll-content coordinates. Cards stay in their original slots
 * until drop: their controls and gesture recognizers never get removed mid-gesture.
 */
internal class AlarmReorderState {
    private val centers = mutableMapOf<Int, Float>()
    private var startCenter = 0f
    private var startPointer = 0f
    private var startScroll = 0
    private var originalOrder: List<Int> = emptyList()
    var draggedId by mutableStateOf<Int?>(null)
        private set
    var delta by mutableFloatStateOf(0f)
        private set
    var targetIndex by mutableIntStateOf(-1)
        private set
    var viewportTop = 0f
    var viewportBottom = 0f

    fun measure(id: Int, centerInContent: Float, scroll: Int) {
        centers[id] = centerInContent
        if (draggedId != null) updateTarget(scroll)
    }

    fun start(id: Int, pointerY: Float, scroll: Int, order: List<Int>) {
        val center = centers[id] ?: return
        if (id !in order || order.size < 2) return
        startCenter = center
        startPointer = pointerY
        startScroll = scroll
        delta = 0f
        originalOrder = order.toList()
        targetIndex = order.indexOf(id)
        draggedId = id
    }

    fun drag(amount: Float, scroll: Int) {
        if (draggedId == null) return
        delta += amount
        updateTarget(scroll)
    }

    fun translation(scroll: Int): Float = delta + scroll - startScroll

    fun updateTarget(scroll: Int) {
        val id = draggedId ?: return
        targetIndex = dragTargetIndex(originalOrder, id, startCenter + translation(scroll), centers)
    }

    /** Auto-scroll while the finger is held near the visible top/bottom edge. */
    fun scrollDelta(edge: Float, maxStep: Float): Float {
        if (draggedId == null || viewportBottom <= viewportTop) return 0f
        val pointer = startPointer + delta
        return when {
            pointer < viewportTop + edge ->
                -maxStep * ((viewportTop + edge - pointer) / edge).coerceIn(0f, 1f)
            pointer > viewportBottom - edge ->
                maxStep * ((pointer - (viewportBottom - edge)) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    }

    /** -1 = line before this card, +1 = after this card, 0 = none. */
    fun indicator(id: Int): Int {
        val dragged = draggedId ?: return 0
        val from = originalOrder.indexOf(dragged)
        if (targetIndex < 0 || targetIndex == from || originalOrder.getOrNull(targetIndex) != id) return 0
        return if (targetIndex < from) -1 else 1
    }

    fun finish(scroll: Int): List<Int>? {
        val id = draggedId ?: return null
        updateTarget(scroll)
        val result = moveAlarmToIndex(originalOrder, id, targetIndex)
        cancel()
        return result
    }

    fun cancel() {
        draggedId = null
        targetIndex = -1
        delta = 0f
        originalOrder = emptyList()
    }
}

@Composable
internal fun ReorderGrip(
    id: Int, label: String, canMoveUp: Boolean, canMoveDown: Boolean,
    onStart: (Float) -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit,
    onCancel: () -> Unit, onMoveUp: () -> Unit, onMoveDown: () -> Unit
) {
    // Long-running pointer input must use the newest callbacks after recomposition.
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    var gripTop by remember { mutableFloatStateOf(0f) }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.size(48.dp)
        .onGloballyPositioned { gripTop = it.positionInRoot().y }
        .semantics {
            contentDescription = "Reorder $label"
            customActions = buildList {
                if (canMoveUp) add(CustomAccessibilityAction("Move up") { onMoveUp(); true })
                if (canMoveDown) add(CustomAccessibilityAction("Move down") { onMoveDown(); true })
            }
        }
        .pointerInput(id) {
            detectDragGestures(
                onDragStart = { start(gripTop + it.y) },
                onDragEnd = { end() },
                onDragCancel = { cancel() },
                onDrag = { change, amount ->
                    change.consume()
                    drag(amount.y)
                }
            )
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val radius = 1.8.dp.toPx()
            for (row in 0..2) for (column in 0..1) {
                drawCircle(color, radius,
                    Offset(size.width * (0.35f + column * 0.3f), size.height * (0.22f + row * 0.28f)))
            }
        }
    }
}
