package com.threadmill.connect.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.threadmill.connect.model.RunStats
import com.threadmill.connect.model.WeekDistance
import com.threadmill.connect.model.runStats
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun StatsScreen(contentPadding: PaddingValues, model: HistoryViewModel = viewModel()) {
    val runs by model.runs.collectAsStateWithLifecycle()
    val stats = remember(runs) { runs.runStats() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("Stats", Modifier.padding(bottom = 6.dp)) }
        if (stats == null) {
            item { EmptyState(Icons.Outlined.BarChart, "No stats yet", "Finish a run to see your totals.") }
            return@LazyColumn
        }
        item { TotalsPanel(stats) }
        item { WeeklyPanel(stats.weeks) }
        item {
            Column(Modifier.fillMaxWidth().panel().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Run averages")
                MetricRow {
                    MetricValue("Distance", formatDistance(stats.averageDistanceMeters))
                    MetricValue("Time", formatDuration(stats.averageDurationSec))
                    MetricValue("Speed", stats.averageSpeedKmh?.let(::formatSpeed) ?: "—")
                }
            }
        }
        item { PersonalBests(stats) }
    }
}

@Composable
private fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, color = Paper, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun TotalsPanel(stats: RunStats) {
    Column(Modifier.fillMaxWidth().panel().padding(18.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Column {
                Text("Total distance", color = Mist, style = MaterialTheme.typography.bodyMedium)
                Text(
                    formatDistance(stats.totals.distanceMeters),
                    color = Accent,
                    style = MaterialTheme.typography.headlineLarge,
                    fontSize = 40.sp,
                    lineHeight = 48.sp,
                )
            }
            Spacer(Modifier.weight(1f).trackLanes())
        }
        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        MetricRow {
            MetricValue("Runs", stats.totals.runs.toString())
            MetricValue("Active days", stats.activeDays.toString())
            MetricValue("Total time", formatDuration(stats.totals.durationSec))
        }
    }
}

private fun Modifier.trackLanes() = drawBehind {
    val bend = Offset(maxOf(68.dp.toPx(), size.width - 44.dp.toPx()), 2.dp.toPx())
    val rtl = layoutDirection == LayoutDirection.Rtl
    withTransform({
        if (rtl) scale(-1f, 1f)
        rotate(-34f, bend)
    }) {
        repeat(7) { lane ->
            val radius = (22 + lane * 7).dp.toPx()
            drawRoundRect(
                color = Accent.copy(alpha = 0.24f - 0.03f * lane),
                topLeft = bend - Offset(radius, radius),
                size = Size(2 * radius + 160.dp.toPx(), 2 * radius),
                cornerRadius = CornerRadius(radius),
                style = Stroke(1.5.dp.toPx()),
            )
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val recordDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeeklyPanel(weeks: List<WeekDistance>) {
    var selected by rememberSaveable { mutableIntStateOf(weeks.lastIndex) }
    val week = weeks[selected]
    val start = week.start
    val range = if (selected == weeks.lastIndex) "This week" else {
        "${start.format(shortDate)} – ${start.plusDays(6).format(shortDate)}"
    }
    val count = if (week.runs == 1) "1 run" else "${week.runs} runs"
    val distance = formatDistance(week.distanceMeters)
    Column(Modifier.fillMaxWidth().panel().padding(18.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SectionTitle("Weekly distance", Modifier.padding(end = 8.dp))
            Text(
                "Last ${weeks.size} weeks",
                Modifier.padding(top = 3.dp),
                color = Mist,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        WeekChart(
            weeks, selected, "$range, $count, $distance",
            onSelect = { selected = it },
            modifier = Modifier.padding(vertical = 16.dp),
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "$range · $count",
                Modifier.padding(end = 8.dp, top = 2.dp),
                color = Mist,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(distance, color = Accent, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PersonalBests(stats: RunStats) {
    Column(Modifier.fillMaxWidth().panel().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Personal bests")
        Record(Icons.Outlined.Route, "Farthest run", stats.farthest.startedAt, formatDistance(stats.farthest.distanceMeters))
        HorizontalDivider()
        Record(Icons.Outlined.Timer, "Longest time", stats.longest.startedAt, formatDuration(stats.longest.durationSec))
        stats.fastest?.let {
            HorizontalDivider()
            Record(Icons.Outlined.Speed, "Top speed", it.startedAt, formatSpeed(it.maxSpeedKmh))
        }
    }
}

@Composable
private fun Record(icon: ImageVector, label: String, startedAt: Long, value: String) {
    val date = Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).format(recordDate)
    val stacked = LocalDensity.current.fontScale > 1.3f
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Paper, style = MaterialTheme.typography.labelLarge)
            Text(date, color = Mist, style = MaterialTheme.typography.labelMedium)
            if (stacked) Text(value, color = Paper, style = MaterialTheme.typography.titleMedium)
        }
        if (!stacked) Text(value, color = Paper, style = MaterialTheme.typography.titleMedium)
    }
}
