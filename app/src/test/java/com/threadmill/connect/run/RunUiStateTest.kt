package com.threadmill.connect.run

import com.threadmill.connect.model.IntervalPlan
import com.threadmill.connect.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunUiStateTest {
    @Test
    fun skippingMovesTheProfileToTheNewIntervalWithoutChangingElapsedTime() {
        val state = RunUiState(
            phase = RunPhase.Running,
            intervals = listOf(
                IntervalPlan(Stage.Training, 15_000, 7.0),
                IntervalPlan(Stage.Recover, 5_000, 4.0),
            ),
            index = 1,
            elapsedMs = 2_000,
            totalRemainingMs = 5_000,
        )
        assertEquals(0.75f, state.profileProgress!!, 0.0001f)
    }

    @Test
    fun timeLeftDoesNotShowZeroBeforeTheRunEnds() {
        val state = RunUiState(phase = RunPhase.Running, totalRemainingMs = 200)
        assertTrue(RunNotification.line(state).endsWith("0:01 left"))
    }

    @Test
    fun notificationUsesTheSameHourClockAsTheScreen() {
        val state = RunUiState(phase = RunPhase.Running, totalRemainingMs = 3_600_000)
        assertTrue(RunNotification.line(state).endsWith("1:00:00 left"))
    }
}
