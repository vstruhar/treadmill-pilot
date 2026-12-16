package com.threadmill.connect.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToLong

internal data class WeekDistance(
    val start: LocalDate,
    val runs: Int = 0,
    val distanceMeters: Double = 0.0,
)

internal data class RunStats(
    val totals: Totals,
    val activeDays: Int,
    val weeks: List<WeekDistance>,
    val farthest: RunSummary,
    val longest: RunSummary,
    val fastest: RunSummary?,
) {
    val averageDistanceMeters = totals.distanceMeters / totals.runs
    val averageDurationSec = (totals.durationSec.toDouble() / totals.runs).roundToLong()
    val averageSpeedKmh = if (totals.durationSec > 0) totals.distanceMeters * 3.6 / totals.durationSec else null
}

internal fun List<RunSummary>.runStats(
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): RunStats? {
    if (isEmpty()) return null

    val firstMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(11)
    val weeks = MutableList(12) { WeekDistance(firstMonday.plusWeeks(it.toLong())) }
    val days = mutableSetOf<LocalDate>()
    for (run in this) {
        val day = Instant.ofEpochMilli(run.startedAt).atZone(zone).toLocalDate()
        days += day
        val offset = day.toEpochDay() - firstMonday.toEpochDay()
        if (offset !in 0L until weeks.size * 7L) continue
        val index = (offset / 7).toInt()
        val week = weeks[index]
        weeks[index] = week.copy(runs = week.runs + 1, distanceMeters = week.distanceMeters + run.distanceMeters)
    }
    return RunStats(
        totals = totals(),
        activeDays = days.size,
        weeks = weeks,
        farthest = maxBy { it.distanceMeters },
        longest = maxBy { it.durationSec },
        fastest = maxBy { it.maxSpeedKmh }.takeIf { it.maxSpeedKmh > 0.0 },
    )
}
