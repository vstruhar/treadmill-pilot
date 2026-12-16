package com.threadmill.connect.run

import com.threadmill.connect.ble.LiveMetrics
import com.threadmill.connect.model.IntervalPlan
import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Test

class RunRecorderTest {
    @Test
    fun countersAdvancingWhileDisconnectedDoNotCountAgainstActiveTime() {
        val recorder = recorder()
        recorder.onMetrics(LiveMetrics(distanceMeters = 10, calories = 0), 0, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 14, calories = 1), 2_000, 0)
        recorder.pause(2_000)
        recorder.onMetrics(LiveMetrics(distanceMeters = 114, calories = 11), 2_000, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 116, calories = 12), 3_000, 0)
        val draft = recorder.snapshot(0, 53_000, 3_000, RunOutcome.Stopped)
        assertEquals(6.0, draft.distanceMeters, 0.001)
        assertEquals(2, draft.energyKcal)
        assertEquals(7.2, draft.averageSpeedKmh, 0.001)
    }

    @Test
    fun countdownAndPausedReadingsOnlyUpdateCounterBaselines() {
        val recorder = recorder()
        recorder.onInactiveMetrics(LiveMetrics(speedKmh = 9.0, distanceMeters = 20, calories = 1), 0)
        recorder.onMetrics(LiveMetrics(speedKmh = 7.2, distanceMeters = 22, calories = 2), 1_000, 0)
        recorder.pause(1_000)
        recorder.onInactiveMetrics(LiveMetrics(speedKmh = 10.0, distanceMeters = 25, calories = 4), 1_000)
        recorder.onMetrics(LiveMetrics(speedKmh = 7.2, distanceMeters = 27, calories = 5), 2_000, 0)
        val draft = recorder.snapshot(0, 10_000, 2_000, RunOutcome.Stopped)
        assertEquals(4.0, draft.distanceMeters, 0.001)
        assertEquals(2, draft.energyKcal)
        assertEquals(7.2, draft.maxSpeedKmh, 0.001)
        assertEquals(listOf(1, 2), draft.samples.map { it.offsetSec })
    }

    @Test
    fun speedIsNotExtrapolatedAcrossAStaleReadingOrAPause() {
        val recorder = recorder()
        recorder.onMetrics(LiveMetrics(speedKmh = 7.2), 0, 0)
        recorder.pause(1_000)
        recorder.onMetrics(LiveMetrics(speedKmh = 3.6), 2_000, 0)
        val draft = recorder.snapshot(0, 20_000, 10_000, RunOutcome.Stopped)
        assertEquals(2.0, draft.distanceMeters, 0.001)
    }

    @Test
    fun averageSpeedUsesTheFullElapsedTime() {
        val recorder = recorder()
        recorder.onMetrics(LiveMetrics(distanceMeters = 0), 0, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 3), 1_500, 0)
        val draft = recorder.snapshot(0, 1_500, 1_500, RunOutcome.Stopped)
        assertEquals(7.2, draft.averageSpeedKmh, 0.001)
    }

    @Test
    fun integratesSpeedUpToTheIntervalBoundaryAndFinish() {
        val recorder = twoIntervals()
        recorder.onMetrics(LiveMetrics(speedKmh = 7.2), 0, 0)
        recorder.mark(1_500, 1)
        recorder.onMetrics(LiveMetrics(speedKmh = 3.6), 2_000, 1)
        val draft = recorder.snapshot(0, 3_000, 3_000, RunOutcome.Stopped)
        assertEquals(3.0, draft.intervals[0].distanceMeters, 0.001)
        assertEquals(2.0, draft.intervals[1].distanceMeters, 0.001)
        assertEquals(5.0, draft.distanceMeters, 0.001)
    }

    @Test
    fun fractionalIntervalsAddUpToTheRunDuration() {
        val recorder = twoIntervals()
        recorder.mark(1_500, 1)
        val draft = recorder.snapshot(0, 3_000, 3_000, RunOutcome.Stopped)
        assertEquals(3, draft.durationSec)
        assertEquals(draft.durationSec, draft.intervals.sumOf { it.actualDurationSec })
    }

    @Test
    fun counterResetsKeepTheDistanceAndEnergyAlreadyRecorded() {
        val recorder = recorder()
        recorder.onMetrics(LiveMetrics(distanceMeters = 50, calories = 10), 0, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 70, calories = 13), 10_000, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 0, calories = 0), 10_000, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 10, calories = 2), 15_000, 0)
        val draft = recorder.snapshot(0, 15_000, 15_000, RunOutcome.Stopped)
        assertEquals(30.0, draft.distanceMeters, 0.001)
        assertEquals(5, draft.energyKcal)
    }

    @Test
    fun aLateDistanceCounterPreservesTheSpeedEstimateBeforeItsFirstReading() {
        val recorder = twoIntervals()
        recorder.onMetrics(LiveMetrics(speedKmh = 7.2), 0, 0)
        recorder.onMetrics(LiveMetrics(speedKmh = 7.2), 2_000, 0)
        recorder.mark(2_000, 1)
        recorder.onMetrics(LiveMetrics(distanceMeters = 120), 2_000, 1)
        recorder.onMetrics(LiveMetrics(distanceMeters = 122), 3_000, 1)
        val draft = recorder.snapshot(0, 3_000, 3_000, RunOutcome.Stopped)
        assertEquals(6.0, draft.distanceMeters, 0.001)
        assertEquals(draft.distanceMeters, draft.intervals.sumOf { it.distanceMeters }, 0.001)
    }

    @Test
    fun splitsACounterReadingAcrossAnIntervalBoundary() {
        val recorder = twoIntervals()
        recorder.onMetrics(LiveMetrics(distanceMeters = 100), 0, 0)
        recorder.mark(1_000, 1)
        recorder.onMetrics(LiveMetrics(distanceMeters = 104), 2_000, 1)
        val draft = recorder.snapshot(0, 2_000, 2_000, RunOutcome.Stopped)
        assertEquals(listOf(2.0, 2.0), draft.intervals.map { it.distanceMeters })
    }

    @Test
    fun usesTheTreadmillDistanceCounter() {
        val recorder = recorder()
        recorder.onMetrics(LiveMetrics(distanceMeters = 1_000, speedKmh = 10.0), 0, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 1_250, speedKmh = 10.0, calories = 20), 10_000, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 1_250, calories = 24), 10_000, 0)
        val draft = recorder.snapshot(0, 10_000, 10_000, RunOutcome.Completed)
        assertEquals(250.0, draft.distanceMeters, 0.001)
        assertEquals(4, draft.energyKcal)
        assertEquals(90.0, draft.averageSpeedKmh, 0.001)
    }

    @Test
    fun integratesSpeedWhenDistanceNeverArrives() {
        val recorder = recorder()
        recorder.onMetrics(LiveMetrics(speedKmh = 10.0), 0, 0)
        recorder.onMetrics(LiveMetrics(speedKmh = 10.0), 3_600, 0)
        assertEquals(10.0, recorder.distanceMeters(), 0.05)
    }

    @Test
    fun splitsDistanceAcrossIntervals() {
        val recorder = twoIntervals()
        recorder.onMetrics(LiveMetrics(distanceMeters = 0), 0, 0)
        recorder.onMetrics(LiveMetrics(distanceMeters = 100), 10_000, 0)
        recorder.mark(10_000, 1)
        recorder.onMetrics(LiveMetrics(distanceMeters = 180), 20_000, 1)
        val draft = recorder.snapshot(0, 20_000, 20_000, RunOutcome.Stopped)
        assertEquals(100.0, draft.intervals[0].distanceMeters, 0.001)
        assertEquals(10, draft.intervals[0].actualDurationSec)
        assertEquals(80.0, draft.intervals[1].distanceMeters, 0.001)
        assertEquals(10, draft.intervals[1].actualDurationSec)
    }

    private fun recorder() = RunRecorder("w", "Default", listOf(IntervalPlan(Stage.Training, 60_000, 5.0)))

    private fun twoIntervals() = RunRecorder(
        "w",
        "Default",
        listOf(
            IntervalPlan(Stage.Training, 10_000, 5.0),
            IntervalPlan(Stage.Recover, 10_000, 4.0),
        ),
    )
}
