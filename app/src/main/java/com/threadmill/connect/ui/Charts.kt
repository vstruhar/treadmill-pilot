package com.threadmill.connect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.threadmill.connect.model.IntervalPlan
import com.threadmill.connect.model.SpeedSample
import com.threadmill.connect.model.WeekDistance

@Composable
fun ProfileChart(
    intervals: List<IntervalPlan>,
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxWidth().height(84.dp)) {
        if (intervals.isEmpty()) return@Canvas
        val total = intervals.sumOf { it.durationMs }.toFloat().coerceAtLeast(1f)
        val maxSpeed = intervals.maxOf { it.speedKmh }.toFloat().coerceAtLeast(0.1f)
        val gap = 1.dp.toPx()
        val radius = CornerRadius(3.dp.toPx())
        var x = 0f
        intervals.forEach { interval ->
            val width = size.width * interval.durationMs / total
            val height = size.height * (interval.speedKmh.toFloat() / maxSpeed)
            if (height > 0f) {
                val color = stageColor(interval.stage)
                val inset = minOf(gap, width / 4)
                val top = Offset(x + inset, size.height - height)
                val barWidth = width - 2 * inset
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.12f)),
                        startY = top.y,
                        endY = size.height,
                    ),
                    topLeft = top,
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
                drawRoundRect(color, top, Size(barWidth, minOf(height, 4.dp.toPx())), radius)
            }
            x += width
        }
        if (progress != null) {
            val markerWidth = 2.dp.toPx()
            val marker = size.width * progress.coerceIn(0f, 1f)
            drawRoundRect(
                color = Paper,
                topLeft = Offset(marker - markerWidth / 2f, 0f),
                size = Size(markerWidth, size.height),
                cornerRadius = CornerRadius(markerWidth / 2f),
            )
        }
    }
}

@Composable
fun SegmentBar(
    intervals: List<IntervalPlan>,
    index: Int,
    intervalProgress: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        if (intervals.isEmpty()) return@Canvas
        val total = intervals.sumOf { it.durationMs }.toFloat().coerceAtLeast(1f)
        val gap = 1.dp.toPx()
        val radius = CornerRadius(size.height / 2f)
        var x = 0f
        intervals.forEachIndexed { itemIndex, interval ->
            val width = size.width * interval.durationMs / total
            drawRoundRect(
                color = CardInk,
                topLeft = Offset(x + gap, 0f),
                size = Size((width - 2 * gap).coerceAtLeast(1f), size.height),
                cornerRadius = radius,
            )
            val fill = when {
                itemIndex < index -> 1f
                itemIndex == index -> intervalProgress.coerceIn(0f, 1f)
                else -> 0f
            }
            if (fill > 0f) {
                drawRoundRect(
                    color = stageColor(interval.stage),
                    topLeft = Offset(x + gap, 0f),
                    size = Size(((width - 2 * gap) * fill).coerceAtLeast(1f), size.height),
                    cornerRadius = radius,
                )
            }
            x += width
        }
    }
}

@Composable
fun SpeedChart(samples: List<SpeedSample>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        if (samples.size < 2) return@Canvas
        val maxSpeed = samples.maxOf { it.speedKmh }.toFloat().coerceAtLeast(0.1f)
        val maxTime = samples.maxOf { it.offsetSec }.toFloat().coerceAtLeast(1f)
        val points = samples.map { sample ->
            Offset(
                x = size.width * sample.offsetSec / maxTime,
                y = size.height - size.height * (sample.speedKmh.toFloat() / maxSpeed),
            )
        }
        for (index in 0 until points.lastIndex) {
            drawLine(Accent, points[index], points[index + 1], strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
fun WeekChart(weeks: List<WeekDistance>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        if (weeks.isEmpty()) return@Canvas
        val maxDistance = weeks.maxOf { it.distanceMeters }.toFloat().coerceAtLeast(1f)
        val gap = 4.dp.toPx()
        val bar = (size.width - gap * (weeks.size - 1)) / weeks.size
        weeks.forEachIndexed { index, week ->
            val height = size.height * (week.distanceMeters.toFloat() / maxDistance)
            val left = index * (bar + gap)
            val radius = CornerRadius(4.dp.toPx())
            drawRoundRect(Ink, Offset(left, 0f), Size(bar, size.height), radius)
            if (height <= 0f) return@forEachIndexed
            drawRoundRect(
                color = if (index == weeks.lastIndex) Accent else Teal,
                topLeft = Offset(left, size.height - height),
                size = Size(bar, height),
                cornerRadius = radius,
            )
        }
    }
}
