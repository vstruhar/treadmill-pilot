package com.threadmill.connect.ui

import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.RunSummary
import com.threadmill.connect.model.totals
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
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
        val weeks = weeklyDistance(
            listOf(
                run(firstMonday.minusDays(1), 1.0),
                run(firstMonday, 2.0),
                run(monday.minusDays(1), 3.0),
                run(monday, 4.0),
            ),
            today = monday,
        )
        assertEquals(12, weeks.size)
        assertEquals(2.0, weeks.first().distanceMeters, 0.001)
        assertEquals(3.0, weeks[10].distanceMeters, 0.001)
        assertEquals(4.0, weeks.last().distanceMeters, 0.001)
        assertEquals(9.0, weeks.sumOf { it.distanceMeters }, 0.001)
    }

    private fun run(day: LocalDate, distance: Double) = RunSummary(
        day.toString(), "Test", day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        RunOutcome.Completed, 60, distance,
    )
}
