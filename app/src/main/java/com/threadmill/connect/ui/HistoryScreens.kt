package com.threadmill.connect.ui

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.threadmill.connect.TreadmillApp
import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.RunSummary
import com.threadmill.connect.model.totals
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as TreadmillApp).repository
    val runs = repository.observeRuns().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteRun(id)
            onDone()
        }
    }
}

@Composable
fun HistoryScreen(nav: NavHostController, contentPadding: PaddingValues, model: HistoryViewModel = viewModel()) {
    val runs by model.runs.collectAsState()
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("History", Modifier.padding(bottom = 6.dp)) }
        if (runs.isEmpty()) {
            item { EmptyState(Icons.Outlined.History, "No runs yet", "Finished runs will appear here.") }
        }
        items(runs, key = { it.id }) { run ->
            RunRow(
                run,
                onClick = { nav.navigate("summary/${run.id}") },
                onDelete = { pendingDelete = run.id },
            )
        }
    }
    DeleteRunDialog(pendingDelete != null, onDismiss = { pendingDelete = null }) {
        pendingDelete?.let(model::delete)
        pendingDelete = null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunRow(run: RunSummary, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressablePanel(onClick).padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(run.workoutName, color = Paper, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (run.outcome == RunOutcome.Stopped) Text("Stopped", color = Coral, fontSize = 13.sp)
            }
            Text(formatWhen(run.startedAt), color = Mist, fontSize = 13.sp)
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Metric(Icons.Outlined.Timer, formatDuration(run.durationSec), "Time")
                Metric(Icons.Outlined.Route, formatDistance(run.distanceMeters), "Distance")
            }
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = "Delete run", tint = Mist, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun StatsScreen(nav: NavHostController, contentPadding: PaddingValues, model: HistoryViewModel = viewModel()) {
    val runs by model.runs.collectAsState()
    val totals = remember(runs) { runs.totals() }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitle("Stats", Modifier.padding(bottom = 6.dp))
        }
        if (runs.isEmpty()) {
            item { EmptyState(Icons.Outlined.BarChart, "No stats yet", "Finish a run to see your totals.") }
            return@LazyColumn
        }
        item {
            Column(Modifier.fillMaxWidth().panel().padding(16.dp)) {
                Text("Total distance", color = Mist, fontSize = 14.sp)
                Text(formatDistance(totals.distanceMeters), color = Accent, style = MaterialTheme.typography.headlineLarge)
                Text("${totals.runs} ${if (totals.runs == 1) "run" else "runs"} · ${formatDuration(totals.durationSec)} total time", color = Paper)
            }
        }
        item {
            val weeks = remember(runs) { weeklyDistance(runs) }
            Column(Modifier.fillMaxWidth().panel().padding(16.dp)) {
                Text("Weekly distance", color = Paper, fontWeight = FontWeight.SemiBold)
                Text("Last 12 weeks", color = Mist, fontSize = 13.sp)
                WeekChart(weeks, Modifier.padding(vertical = 12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("11 weeks ago", color = Mist, fontSize = 12.sp)
                    Text("This week · ${formatDistance(weeks.last().distanceMeters)}", color = Accent, fontSize = 12.sp)
                }
            }
        }
        item { Text("Runs", color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 18.sp) }
        items(runs, key = { it.id }) { run ->
            RunRow(
                run,
                onClick = { nav.navigate("summary/${run.id}") },
                onDelete = { pendingDelete = run.id },
            )
        }
    }
    DeleteRunDialog(pendingDelete != null, onDismiss = { pendingDelete = null }) {
        pendingDelete?.let(model::delete)
        pendingDelete = null
    }
}

@Composable
fun SummaryScreen(runId: String, nav: NavHostController, model: HistoryViewModel = viewModel()) {
    val app = LocalContext.current.applicationContext as TreadmillApp
    val run by remember(runId) { app.repository.observeRun(runId) }.collectAsState(initial = null)
    var confirmDelete by remember { mutableStateOf(false) }
    val detail = run
    if (detail == null) {
        Column(Modifier.padding(20.dp)) {
            BackButton(nav, "Back")
            Text("Saving…", color = Mist)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        item { BackButton(nav, "Back") }
        item {
            ScreenTitle(detail.workoutName, Modifier.padding(top = 10.dp))
            Text("${detail.outcome.label} · ${formatWhen(detail.startedAt)}", color = Mist)
        }
        item {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Time", formatDuration(detail.durationSec), Modifier.weight(1f))
                Stat("Distance", formatDistance(detail.distanceMeters), Modifier.weight(1f), highlight = true)
            }
        }
        item {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Average", formatSpeed(detail.averageSpeedKmh), Modifier.weight(1f))
                Stat("Max", formatSpeed(detail.maxSpeedKmh), Modifier.weight(1f))
            }
        }
        detail.energyKcal?.let { kcal ->
            item { Stat("Energy", "$kcal kcal", Modifier.fillMaxWidth().padding(top = 10.dp)) }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).panel().padding(16.dp)) {
                Text("Speed", color = Paper, fontWeight = FontWeight.SemiBold)
                if (detail.samples.size >= 2) {
                    SpeedChart(detail.samples, Modifier.padding(top = 12.dp))
                } else {
                    Text("Not enough speed data for a chart.", color = Mist, fontSize = 14.sp)
                }
            }
        }
        item { Text("Intervals", color = Paper, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp)) }
        itemsIndexed(detail.intervals) { index, interval ->
            IntervalGroupRow(index, detail.intervals.size) {
                Column {
                    Text(interval.stage.label, color = stageColor(interval.stage), fontWeight = FontWeight.SemiBold)
                    Text(
                        "${formatDuration(interval.actualDurationSec)} of ${formatDuration(interval.plannedDurationSec)} · ${formatSpeed(interval.plannedSpeedKmh)} · ${formatDistance(interval.distanceMeters)}",
                        color = Paper,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        item {
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Icon(Icons.Outlined.Delete, contentDescription = null, tint = Coral, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                Text("Delete run", color = Coral)
            }
        }
    }
    DeleteRunDialog(confirmDelete, onDismiss = { confirmDelete = false }) {
        confirmDelete = false
        model.delete(runId) { nav.popBackStack() }
    }
}

@Composable
private fun DeleteRunDialog(visible: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete this run?") },
        text = { Text("It is removed from History and from your totals.") },
        confirmButton = { DeleteButton(onConfirm) },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
