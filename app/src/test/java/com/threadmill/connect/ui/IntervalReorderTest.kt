package com.threadmill.connect.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import com.threadmill.connect.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalReorderTest {
    @Test
    fun dragSkipsTheHeaderAndCrossesMultipleMeasuredRows() {
        val rows = listOf(row(0, 0, 120), row(1, 128), row(2, 200, 104), row(3, 312))
        assertEquals(1, intervalTarget(rows, rows[1], -200f))
        // Row two wraps. The next slot starts at 240, halfway is 184.
        assertEquals(1, intervalTarget(rows, rows[1], 183f))
        assertEquals(2, intervalTarget(rows, rows[1], 185f))
        assertEquals(3, intervalTarget(rows, rows[1], 410f))
        assertEquals(1, intervalTarget(rows, rows[3], 100f))
    }

    @Test
    fun reversingAfterPreviewUsesTheSameThresholdInBothDirections() {
        val rows = listOf(row(4, -38, 104), row(5, 74), row(6, 146))
        assertEquals(5, intervalTarget(rows, rows[1], 19f))
        assertEquals(4, intervalTarget(rows, rows[1], 17f))
        val preview = listOf(row(4, -38), row(5, 34, 104), row(6, 146))
        assertEquals(4, intervalTarget(preview, preview[0], 17f))
        assertEquals(5, intervalTarget(preview, preview[0], 19f))
    }

    @Test
    fun edgeScrollRampsUpInBothDirectionsAndStopsAwayFromEdges() {
        fun speed(top: Int) = edgeScrollFraction(top.toFloat(), height = 64, viewport = 400, edge = 48f)
        assertEquals(-1f, speed(-100))
        assertEquals(-0.5f, speed(24))
        assertEquals(0f, speed(100))
        assertEquals(0.5f, speed(312))
        assertEquals(1f, speed(500))
    }

    private fun row(index: Int, offset: Int, size: Int = 64) = object : LazyListItemInfo {
        override val index = index
        override val key = index.toString()
        override val offset = offset
        override val size = size
    }

    @Test
    fun moveLaterByOne() {
        val moved = intervals("a", "b", "c").reordered("a", 1)
        assertEquals(listOf("b", "a", "c"), moved.ids())
    }

    @Test
    fun moveEarlierByOne() {
        val moved = intervals("a", "b", "c").reordered("c", -1)
        assertEquals(listOf("a", "c", "b"), moved.ids())
    }

    @Test
    fun moveSeveralStepsAndClampAtTheEnds() {
        val start = intervals("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), start.reordered("a", 2).ids())
        assertEquals(listOf("b", "c", "d", "a"), start.reordered("a", 10).ids())
        assertEquals(listOf("d", "a", "b", "c"), start.reordered("d", -10).ids())
    }

    @Test
    fun secondMoveFollowsTheIntervalRatherThanItsOldSlot() {
        val once = intervals("a", "b", "c", "d").reordered("b", 1)
        val twice = once.reordered("b", 1)
        assertEquals(listOf("a", "c", "d", "b"), twice.ids())
    }

    @Test
    fun unknownIdAndZeroDeltaLeaveTheOrderAlone() {
        val start = intervals("a", "b")
        assertEquals(listOf("a", "b"), start.reordered("missing", 1).ids())
        assertEquals(listOf("a", "b"), start.reordered("a", 0).ids())
    }

    private fun intervals(vararg ids: String) =
        ids.map { DraftInterval(it, Stage.Training, 60, 5.0) }

    private fun List<DraftInterval>.ids() = map { it.id }
}
