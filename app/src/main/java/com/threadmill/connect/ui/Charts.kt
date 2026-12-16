package com.threadmill.connect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.threadmill.connect.model.IntervalPlan
import com.threadmill.connect.model.SpeedSample
import com.threadmill.connect.model.WeekDistance
import kotlin.math.roundToInt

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeekChart(
    weeks: List<WeekDistance>,
    selected: Int,
    selectionLabel: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(modifier.fillMaxWidth().height(100.dp)) {
        Canvas(Modifier.matchParentSize()) {
            if (focused) {
                inset(-5.dp.toPx()) {
                    drawRoundRect(Accent, cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
                }
            }
            val maxDistance = weeks.maxOf { it.distanceMeters }.coerceAtLeast(1.0)
            val slot = size.width / weeks.size
            val bar = slot * 0.68f
            val radius = CornerRadius(4.dp.toPx())
            weeks.forEachIndexed { index, week ->
                val column = if (rtl) weeks.lastIndex - index else index
                val left = (column + 0.5f) * slot - bar / 2
                val color = if (index == selected) Accent else Teal
                val height = size.height * (week.distanceMeters / maxDistance).toFloat()
                if (index == selected) {
                    drawRoundRect(color.copy(alpha = 0.12f), Offset(left, 0f), Size(bar, size.height), radius)
                    drawCircle(color, 2.dp.toPx(), Offset(left + bar / 2, size.height + 10.dp.toPx()))
                }
                val visibleHeight = height.coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = if (height == 0f && index != selected) Mist.copy(alpha = 0.35f) else color,
                    topLeft = Offset(left, size.height - visibleHeight),
                    size = Size(bar, visibleHeight),
                    cornerRadius = radius,
                )
            }
        }
        // A thumb one column wide aligns the slider's first and last stops with the bar centers.
        val slotWidth = maxWidth / weeks.size
        Slider(
            value = selected.toFloat(),
            interactionSource = interaction,
            onValueChange = { onSelect(it.roundToInt()) },
            valueRange = 0f..weeks.lastIndex.toFloat(),
            steps = weeks.size - 2,
            modifier = Modifier.matchParentSize()
                .semantics {
                    contentDescription = "Weekly distance"
                    stateDescription = selectionLabel
                }
                .onPreviewKeyEvent { event ->
                    val direction = when (event.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        val next = if (rtl) selected - direction else selected + direction
                        onSelect(next.coerceIn(weeks.indices))
                    }
                    true
                },
            thumb = { Spacer(Modifier.width(slotWidth)) },
            track = { Spacer(Modifier.fillMaxWidth()) },
        )
    }
}
