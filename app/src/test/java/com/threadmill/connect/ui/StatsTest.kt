package com.threadmill.connect.ui

import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.RunSummary
import com.threadmill.connect.model.runStats
import com.threadmill.connect.model.totals
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsTest {
    private val monday = LocalDate.of(2026, 1, 5)

    @Test
    fun allTimeStatsIncludeStoppedRunsAndAvoidOverflow() {
        val runs = listOf(
            run(monday, 500.0).copy(durationSec = Int.MAX_VALUE),
            run(monday.plusDays(1), 250.0).copy(outcome = RunOutcome.Stopped, durationSec = 1),
        )
        val totals = runs.totals()
        assertEquals(2, totals.runs)
        assertEquals(750.0, totals.distanceMeters, 0.001)
        assertEquals(Int.MAX_VALUE.toLong() + 1, totals.durationSec)
        assertEquals("596523:14:08", formatDuration(totals.durationSec))
    }

    @Test
    fun weeklyChartUsesLocalMondayBoundariesAcrossTheYearChange() {
        val firstMonday = monday.minusWeeks(11)
        val weeks = listOf(
            run(firstMonday.minusDays(1), 1.0),
            run(firstMonday, 2.0),
            run(monday.minusDays(1), 3.0),
            run(monday, 4.0),
        ).runStats(today = monday)!!.weeks
        assertEquals(12, weeks.size)
        assertEquals(firstMonday, weeks.first().start)
        assertEquals(monday, weeks.last().start)
        assertEquals(2.0, weeks.first().distanceMeters, 0.001)
        assertEquals(3.0, weeks[10].distanceMeters, 0.001)
        assertEquals(4.0, weeks.last().distanceMeters, 0.001)
        assertEquals(9.0, weeks.sumOf { it.distanceMeters }, 0.001)
    }

    @Test
    fun activeDaysAreDistinctAndSpeedIsWeightedByTime() {
        val farthest = run(monday, 1000.0).copy(durationSec = 600, maxSpeedKmh = 7.0)
        val fastest = run(monday, 500.0).copy(durationSec = 150, maxSpeedKmh = 13.5, outcome = RunOutcome.Stopped)
        val longest = run(monday.minusWeeks(12), 750.0).copy(durationSec = 750, maxSpeedKmh = 5.0)
        val stats = listOf(farthest, fastest, longest).runStats(today = monday)!!
        assertEquals(2, stats.activeDays)
        assertEquals(2, stats.weeks.last().runs)
        assertEquals(1500.0, stats.weeks.last().distanceMeters, 0.001)
        assertEquals(750.0, stats.averageDistanceMeters, 0.001)
        assertEquals(500L, stats.averageDurationSec)
        assertEquals(5.4, stats.averageSpeedKmh!!, 0.001)
        assertEquals(farthest, stats.farthest)
        assertEquals(longest, stats.longest)
        assertEquals(fastest, stats.fastest)
    }

    @Test
    fun emptyAndZeroDurationRunsHaveNoSpeed() {
        assertNull(emptyList<RunSummary>().runStats())
        val stats = listOf(run(monday, 0.0).copy(durationSec = 0)).runStats(today = monday)!!
        assertNull(stats.averageSpeedKmh)
        assertNull(stats.fastest)
        assertEquals(0L, stats.averageDurationSec)
        assertEquals(0.0, stats.averageDistanceMeters, 0.001)
    }

    @Test
    fun earlierRunsStillCountWhenAllTwelveWeeksAreEmpty() {
        val stats = listOf(run(monday.minusWeeks(12), 2500.0)).runStats(today = monday)!!
        assertEquals(2500.0, stats.totals.distanceMeters, 0.001)
        assertEquals(1, stats.activeDays)
        assertEquals(0, stats.weeks.sumOf { it.runs })
        assertEquals(0.0, stats.weeks.sumOf { it.distanceMeters }, 0.001)
    }

    private fun run(day: LocalDate, distance: Double) = RunSummary(
        day.toString(), "Test", day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        RunOutcome.Completed, 60, distance, maxSpeedKmh = 0.0,
    )
}
