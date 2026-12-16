package com.threadmill.connect.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs

@Composable
internal fun rememberIntervalReorder(list: LazyListState): IntervalReorder {
    val feedback = LocalHapticFeedback.current
    val reorder = remember(list, feedback) {
        IntervalReorder(list) { feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    val density = LocalDensity.current
    LaunchedEffect(reorder, reorder.draggedId, density) {
        if (reorder.draggedId == null) return@LaunchedEffect
        val edge = with(density) { 48.dp.toPx() }
        val speed = with(density) { 640.dp.toPx() }
        var previous = withFrameMillis { it }
        while (reorder.draggedId != null) {
            val now = withFrameMillis { it }
            reorder.scroll(edge, speed * (now - previous).coerceAtMost(32) / 1000f)
            previous = now
        }
    }
    return reorder
}

// List index zero is the editor header. Preview moves locally until the pointer is released.
internal class IntervalReorder(private val list: LazyListState, private val onStep: () -> Unit) {
    var draggedId by mutableStateOf<String?>(null)
        private set
    private var originIndex = 0
    private var delta by mutableIntStateOf(0)
    private var top by mutableFloatStateOf(0f)

    fun preview(intervals: List<DraftInterval>): List<DraftInterval> =
        draggedId?.let { intervals.reordered(it, delta) } ?: intervals

    fun drag(id: String, distance: Float) {
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        if (draggedId == null) {
            draggedId = id
            originIndex = row.index
            top = row.offset.toFloat()
        }
        top += distance
        updateTarget(row)
    }

    private fun updateTarget(row: LazyListItemInfo) {
        val target = intervalTarget(list.layoutInfo.visibleItemsInfo, row, top)
        if (target == originIndex + delta) return
        // Keep the viewport in place when the first visible key changes slots.
        val first = list.firstVisibleItemIndex
        if (first == row.index || first == target) {
            list.requestScrollToItem(first, list.firstVisibleItemScrollOffset)
        }
        delta = target - originIndex
        onStep()
    }

    fun translation(): Float {
        val layout = list.layoutInfo
        val rows = layout.visibleItemsInfo
        val row = rows.firstOrNull { it.key == draggedId } ?: return 0f
        val start = maxOf(layout.viewportStartOffset, rows.first { it.index > 0 }.offset)
        val last = rows.last()
        val end = minOf(layout.viewportEndOffset, last.offset + last.size) - row.size
        return top.coerceIn(start.toFloat(), end.coerceAtLeast(start).toFloat()) - row.offset
    }

    suspend fun scroll(edge: Float, maxDistance: Float) {
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.key == draggedId } ?: return
        val fraction = edgeScrollFraction(top, row.size, layout.viewportEndOffset, edge)
        // Stop at the first interval so the header doesn't push it away from the finger.
        if (fraction < 0 && layout.visibleItemsInfo.any { it.index == 1 && it.offset >= 0 }) return
        if (fraction > 0 && !list.canScrollForward) return
        if (fraction == 0f || list.scrollBy(fraction * maxDistance) == 0f) return
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggedId }?.let(::updateTarget)
    }

    fun finish(commit: ((String, Int) -> Unit)?) {
        val id = draggedId ?: return
        if (delta != 0) commit?.invoke(id, delta)
        draggedId = null
        delta = 0
    }
}

// An earlier slot aligns with the target's top. A later slot aligns with its
// bottom, which can give a different result when one of the labels wraps.
internal fun intervalTarget(rows: List<LazyListItemInfo>, dragged: LazyListItemInfo, top: Float): Int {
    var target = dragged.index
    var best = abs(top - dragged.offset)
    for (row in rows) {
        if (row.index == 0 || row.index == dragged.index) continue
        val slot = if (row.index < dragged.index) row.offset else row.offset + row.size - dragged.size
        val distance = abs(top - slot)
        if (distance < best) {
            best = distance
            target = row.index
        }
    }
    return target
}

internal fun edgeScrollFraction(top: Float, height: Int, viewport: Int, edge: Float): Float {
    val zone = minOf(edge, (viewport - height) / 2f)
    if (zone <= 0f) return 0f
    val bottomSpace = viewport - top - height
    return when {
        top < zone -> (top / zone - 1f).coerceAtLeast(-1f)
        bottomSpace < zone -> (1f - bottomSpace / zone).coerceAtMost(1f)
        else -> 0f
    }
}

// Claim vertical motion before the list scrolls, leaving taps for the row's edit action.
internal fun Modifier.reorderHandle(id: String, reorder: IntervalReorder, onMove: (String, Int) -> Unit) =
    pointerInput(id, reorder) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var dragging = false
            var released = false
            var pending = 0f
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.size > 1) break
                    pending += change.positionChangeIgnoreConsumed().y
                    if (!dragging && abs(pending) > viewConfiguration.touchSlop) dragging = true
                    if (dragging) {
                        change.consume()
                        reorder.drag(id, pending)
                        pending = 0f
                    }
                    released = change.changedToUpIgnoreConsumed()
                    if (released) break
                }
            } finally {
                if (dragging && reorder.draggedId == id) reorder.finish(if (released) onMove else null)
            }
        }
    }
