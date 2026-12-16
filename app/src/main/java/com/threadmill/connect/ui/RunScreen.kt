package com.threadmill.connect.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.threadmill.connect.TreadmillApp
import com.threadmill.connect.run.RunPhase
import com.threadmill.connect.run.RunUiState

@Composable
fun RunScreen(app: TreadmillApp, nav: NavHostController) {
    val state by app.runController.ui.collectAsStateWithLifecycle()
    LaunchedEffect(state.phase) {
        if (state.phase == RunPhase.Idle) nav.popBackStack()
    }
    var confirmStop by remember { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { nav.popBackStack() }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RunDashboard(state, Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = app.runController::skip,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                colors = runOutlinedColors,
                border = runOutlinedBorder,
                enabled = state.phase == RunPhase.Running || state.phase == RunPhase.Countdown,
            ) {
                Text("Skip")
            }
            OutlinedButton(
                onClick = { if (state.phase == RunPhase.Paused) app.runController.resume() else app.runController.pause() },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                colors = runOutlinedColors,
                border = runOutlinedBorder,
                enabled = state.phase == RunPhase.Running || state.phase == RunPhase.Countdown || state.phase == RunPhase.Paused,
            ) {
                Text(if (state.phase == RunPhase.Paused) "Resume" else "Pause")
            }
            Button(
                onClick = { confirmStop = true },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                enabled = state.active,
                colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = Ink),
            ) { Text("Stop") }
        }
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop this run?") },
            text = {
                val preparing = state.phase == RunPhase.Preparing
                Text(if (preparing) "Cancel connecting to the treadmill?" else "The belt will stop and the run will be saved.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmStop = false
                        app.runController.stop()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = Ink),
                ) { Text("Stop") }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmStop = false }) { Text("Keep going") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunDashboard(state: RunUiState, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val compact = maxHeight < 640.dp
        val ringHeight = (maxHeight * 0.38f).coerceIn(196.dp, 284.dp)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.workoutName, color = Paper, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text("${formatRemaining(state.totalRemainingMs)} left", color = Mist, fontWeight = FontWeight.Medium)
            }
            val progress = intervalProgress(state)
            SegmentBar(state.intervals, state.index, progress)
            state.message?.let { Text(it, color = Coral) }
            Ring(
                label = when (state.phase) {
                    RunPhase.Countdown -> formatRemaining(state.countdownMs)
                    RunPhase.Paused -> "Paused"
                    RunPhase.Reconnecting -> "Reconnecting"
                    RunPhase.Preparing -> "Connecting"
                    else -> formatRemaining(state.intervalRemainingMs)
                },
                caption = state.stage?.label.orEmpty(),
                fraction = if (state.phase == RunPhase.Countdown) state.countdownMs / 3000f else progress,
                foot = if (state.count == 0) "" else "Interval ${state.index + 1} of ${state.count}",
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp).heightIn(min = ringHeight),
            )
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Target", formatSpeed(state.targetSpeedKmh), Modifier.weight(1f).fillMaxHeight(), highlight = true)
                Stat(
                    state.nextStage?.let { "Next · ${it.label}" } ?: "Last interval",
                    state.nextSpeedKmh?.let(::formatSpeed) ?: "—",
                    Modifier.weight(1f).fillMaxHeight(),
                )
            }
            FlowRow(
                Modifier.fillMaxWidth().panel().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LiveMetric("Speed", formatSpeed(state.liveSpeedKmh ?: state.targetSpeedKmh))
                LiveMetric("Distance", formatDistance(state.distanceMeters))
                LiveMetric("Elapsed", formatClock(state.elapsedMs))
            }
            state.heartRate?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Favorite, contentDescription = "Heart rate", tint = Coral, modifier = Modifier.padding(end = 6.dp).size(16.dp))
                    Text("$it bpm", color = Paper)
                }
            }
            ProfileChart(
                intervals = state.intervals,
                progress = state.profileProgress,
                modifier = Modifier.height(if (compact) 56.dp else 108.dp),
            )
        }
    }
}

private val runOutlinedColors
    @Composable get() = ButtonDefaults.outlinedButtonColors(contentColor = Paper, disabledContentColor = Mist.copy(alpha = 0.4f))

private val runOutlinedBorder: BorderStroke
    @Composable get() = BorderStroke(1.dp, Mist.copy(alpha = 0.5f))

private fun intervalProgress(state: RunUiState): Float {
    val duration = state.intervals.getOrNull(state.index)?.durationMs?.toFloat() ?: return 0f
    if (duration <= 0f) return 0f
    return (1f - state.intervalRemainingMs / duration).coerceIn(0f, 1f)
}

@Composable
private fun LiveMetric(label: String, value: String) {
    Column {
        Text(label, color = Mist, style = MaterialTheme.typography.labelMedium)
        Text(value, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun Ring(label: String, caption: String, fraction: Float, foot: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val fontScale = LocalDensity.current.fontScale
        val useBar = fontScale > 1.4f || (fontScale > 1.2f && label.length > 8)
        if (!useBar) Canvas(Modifier.matchParentSize()) {
            val stroke = 14.dp.toPx()
            val diameter = size.minDimension - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            drawArc(
                color = CardInk,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = Size(diameter, diameter),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            // A zero sweep with a round cap still paints a dot, so skip it.
            if (fraction > 0.001f) {
                drawArc(
                    color = Accent,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(caption, color = Accent, fontWeight = FontWeight.Medium)
            val size = when {
                label.length > 8 -> 19.sp
                label.length > 5 -> 32.sp
                else -> 50.sp
            }
            Text(
                label, color = Paper, fontSize = size, lineHeight = size * 1.15f,
                letterSpacing = size * -0.02f, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            Text(foot, color = Mist, fontSize = 14.sp)
            if (useBar) {
                LinearProgressIndicator(
                    progress = { fraction }, trackColor = CardInk,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        }
    }
}
