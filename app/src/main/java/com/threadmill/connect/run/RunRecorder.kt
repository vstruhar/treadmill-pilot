package com.threadmill.connect.run

import com.threadmill.connect.ble.LiveMetrics
import com.threadmill.connect.model.IntervalPlan
import com.threadmill.connect.model.RunIntervalStats
import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.SpeedSample

data class RunDraft(
    val workoutId: String?,
    val workoutName: String,
    val startedAt: Long,
    val endedAt: Long,
    val outcome: RunOutcome,
    val durationSec: Int,
    val distanceMeters: Double,
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val energyKcal: Int?,
    val intervals: List<RunIntervalStats>,
    val samples: List<SpeedSample>,
)

/**
 * Use speed until the first distance counter reading, then accumulate counter
 * increments. All timestamps are active run time, excluding countdown and pauses.
 */
class RunRecorder(
    private val workoutId: String?,
    private val workoutName: String,
    private val intervals: List<IntervalPlan>,
) {
    private val startsMs = LongArray(intervals.size)
    private val meters = DoubleArray(intervals.size)
    private var openIndex = 0
    private val samples = mutableListOf<SpeedSample>()
    private var lastDistance: Int? = null
    private var lastDistanceAt = 0L
    private var lastCalories: Int? = null
    var energyKcal: Int? = null
        private set
    private var lastSpeed: Double? = null
    private var lastSpeedAt = 0L
    private var maxSpeed = 0.0

    fun mark(elapsedMs: Long, intervalIndex: Int) {
        if (intervalIndex <= openIndex || intervalIndex !in intervals.indices) return
        for (index in openIndex + 1..intervalIndex) startsMs[index] = elapsedMs
        openIndex = intervalIndex
    }

    fun onMetrics(metrics: LiveMetrics, elapsedMs: Long, intervalIndex: Int = openIndex) {
        mark(elapsedMs, intervalIndex)
        if (metrics.speedKmh != null || metrics.distanceMeters != null) integrateSpeed(elapsedMs)
        metrics.distanceMeters?.let { reading ->
            lastDistance?.let { previous ->
                // A lower reading starts a new counter, e.g. after reconnecting.
                if (reading > previous) addDistance((reading - previous).toDouble(), lastDistanceAt, elapsedMs)
            }
            lastDistance = reading
            lastDistanceAt = elapsedMs
        }
        metrics.calories?.let { reading ->
            val delta = (reading - (lastCalories ?: reading)).coerceAtLeast(0)
            energyKcal = (energyKcal ?: 0) + delta
            lastCalories = reading
        }
        metrics.speedKmh?.let { speed ->
            lastSpeed = speed
            lastSpeedAt = elapsedMs
            maxSpeed = maxOf(maxSpeed, speed)
            val second = (elapsedMs / 1000L).toInt()
            if (samples.lastOrNull()?.offsetSec != second) samples += SpeedSample(second, speed)
        }
    }

    fun pause(elapsedMs: Long) {
        integrateSpeed(elapsedMs)
        lastSpeed = null
        // The treadmill may continue counting while the app clock is frozen.
        // Rebase on the next reading, keeping everything accumulated so far.
        lastDistance = null
        lastCalories = null
    }

    // Keep baselines current without recording samples or motion outside active time.
    fun onInactiveMetrics(metrics: LiveMetrics, elapsedMs: Long) {
        metrics.distanceMeters?.let {
            lastDistance = it
            lastDistanceAt = elapsedMs
        }
        metrics.calories?.let { lastCalories = it }
    }

    private fun integrateSpeed(elapsedMs: Long) {
        if (lastDistance != null) return
        val speed = lastSpeed ?: return
        val deltaMs = elapsedMs - lastSpeedAt
        // Avoid extrapolating a stale speed over a long gap in notifications.
        if (deltaMs in 1..5_000L) addDistance(speed * deltaMs / 3600.0, lastSpeedAt, elapsedMs)
        lastSpeedAt = elapsedMs
    }

    private fun addDistance(distance: Double, fromMs: Long, toMs: Long) {
        if (toMs <= fromMs) {
            meters[openIndex] += distance
            return
        }
        // Split a reading spanning multiple intervals in proportion to their active time.
        var end = toMs
        for (index in openIndex downTo 0) {
            val start = maxOf(fromMs, startsMs[index])
            meters[index] += distance * (end - start) / (toMs - fromMs)
            if (start == fromMs) break
            end = start
        }
    }

    fun distanceMeters(): Double = meters.sum()

    fun snapshot(startedAt: Long, endedAt: Long, elapsedMs: Long, outcome: RunOutcome): RunDraft {
        integrateSpeed(elapsedMs)
        val distance = distanceMeters()
        return RunDraft(
            workoutId = workoutId,
            workoutName = workoutName,
            startedAt = startedAt,
            endedAt = endedAt,
            outcome = outcome,
            durationSec = (elapsedMs / 1000L).toInt(),
            distanceMeters = distance,
            averageSpeedKmh = if (elapsedMs > 0) distance * 3600.0 / elapsedMs else 0.0,
            maxSpeedKmh = maxSpeed,
            energyKcal = energyKcal,
            intervals = intervals.mapIndexed { index, plan ->
                val endMs = when {
                    index < openIndex -> startsMs[index + 1]
                    index == openIndex -> elapsedMs
                    else -> 0L
                }
                RunIntervalStats(
                    stage = plan.stage,
                    plannedDurationSec = (plan.durationMs / 1000L).toInt(),
                    plannedSpeedKmh = plan.speedKmh,
                    // Truncate cumulative times so fractional seconds carry across boundaries.
                    actualDurationSec = (endMs / 1000L - startsMs[index] / 1000L).toInt(),
                    distanceMeters = meters[index],
                )
            },
            samples = samples.toList(),
        )
    }
}
