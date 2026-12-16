package com.threadmill.connect.ui

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.threadmill.connect.TreadmillApp
import com.threadmill.connect.model.Workout
import com.threadmill.connect.model.toPlan
import com.threadmill.connect.run.RunPhase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WorkoutsViewModel(app: Application) : AndroidViewModel(app) {
    private val treadmill = app as TreadmillApp
    private val repository = treadmill.repository
    val settings = treadmill.settings.settings
    val workouts = repository.observeWorkouts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.deleteWorkout(id)
            onDone()
        }
    }
}

@Composable
fun WorkoutsScreen(nav: NavHostController, contentPadding: PaddingValues, runActive: Boolean, model: WorkoutsViewModel = viewModel()) {
    val workouts by model.workouts.collectAsState()
    val settings by model.settings.collectAsState(initial = null)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Workouts", Modifier.weight(1f))
                Button(
                    onClick = { nav.navigate("editor/new") },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = if (LocalDensity.current.fontScale > 1.2f) "New workout" else null, modifier = Modifier.size(20.dp))
                    if (LocalDensity.current.fontScale <= 1.2f) {
                        Text("New", Modifier.padding(start = 4.dp))
                    }
                }
            }
            TextButton(
                onClick = {
                    val choose = !runActive && settings?.treadmillAddress == null
                    if (choose) nav.navigate("pair") else nav.openTab("settings")
                },
                enabled = settings != null,
                contentPadding = PaddingValues(end = 6.dp),
            ) {
                Icon(Icons.Outlined.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    settings?.treadmillName ?: "Choose a treadmill",
                    modifier = Modifier.padding(horizontal = 6.dp).weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        if (workouts.isEmpty()) {
            item { EmptyState(Icons.Outlined.Layers, "No workouts yet", "Create a workout to plan your intervals.") }
        }
        items(workouts, key = { it.id }) { workout ->
            WorkoutCard(workout) { nav.navigate("workout/${workout.id}") }
        }
    }
}

@Composable
private fun WorkoutCard(workout: Workout, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().pressablePanel(onClick).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(workout.name, color = Paper, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Mist)
        }
        ProfileChart(workout.intervals.map { it.toPlan() }, progress = null, modifier = Modifier.height(68.dp))
        WorkoutMetrics(workout)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutMetrics(workout: Workout) {
    FlowRow(
        Modifier.fillMaxWidth(),
        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 3,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WorkoutMetric("Duration", formatDuration(workout.durationSec))
        WorkoutMetric("Intervals", workout.intervals.size.toString())
        workout.intervals.maxOfOrNull { it.speedKmh }?.let {
            WorkoutMetric("Top speed", formatSpeed(it))
        }
    }
}

@Composable
private fun WorkoutMetric(label: String, value: String) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Mist, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(value, color = Paper, style = MaterialTheme.typography.titleMedium)
        }
    } else {
        Column(Modifier.padding(end = 4.dp)) {
            Text(label, color = Mist, style = MaterialTheme.typography.labelMedium)
            Text(value, color = Paper, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun WorkoutDetailScreen(
    workoutId: String,
    nav: NavHostController,
    model: WorkoutsViewModel = viewModel(),
) {
    val app = LocalContext.current.applicationContext as TreadmillApp
    var loaded by remember(workoutId) { mutableStateOf(false) }
    val workout by produceState<Workout?>(null, workoutId) {
        app.repository.observeWorkout(workoutId).collect {
            value = it
            loaded = true
        }
    }
    val run by app.runController.ui.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    var armRun by remember { mutableStateOf(false) }
    LaunchedEffect(run.phase, run.workoutId) {
        if (run.phase == RunPhase.Preparing && run.workoutId == workoutId) armRun = true
        if (armRun && run.workoutId == workoutId && (run.phase == RunPhase.Countdown || run.phase == RunPhase.Running)) {
            armRun = false
            nav.navigate("run") { launchSingleTop = true }
        }
    }
    val item = workout
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(nav, "Workouts")
            Spacer(Modifier.weight(1f))
            if (item != null) {
                IconButton(onClick = { nav.navigate("editor/${item.id}") }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit workout", tint = Paper)
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete workout", tint = Coral)
                }
            }
        }
        if (item == null) {
            if (loaded) Text("That workout is gone.", color = Mist)
            return@Column
        }
        LazyColumn(Modifier.weight(1f)) {
            item {
                ScreenTitle(item.name, Modifier.padding(bottom = 16.dp))
                WorkoutMetrics(item)
                ProfileChart(item.intervals.map { it.toPlan() }, progress = null, modifier = Modifier.padding(vertical = 20.dp))
                Text("Intervals", color = Paper, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
            }
            itemsIndexed(item.intervals, key = { _, interval -> interval.id }) { index, interval ->
                IntervalGroupRow(index, item.intervals.size) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IntervalValues(interval.stage, interval.durationSec, interval.speedKmh)
                    }
                }
            }
        }
        run.message?.takeIf { run.phase == RunPhase.Idle }?.let {
            Text(it, color = Coral, modifier = Modifier.padding(top = 8.dp))
        }
        Button(
            onClick = { app.runController.start(item) },
            enabled = !run.active,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 60.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
        ) {
            if (run.phase != RunPhase.Preparing) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 6.dp).absoluteOffset(x = 2.dp))
            }
            Text(
                if (run.phase == RunPhase.Preparing) "Connecting…" else "Start workout",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            "The treadmill's stop key and safety clip still work if the phone loses the link.",
            color = Mist,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this workout?") },
            text = { Text("Runs you already finished stay in History.") },
            confirmButton = {
                DeleteButton {
                    confirmDelete = false
                    model.delete(workoutId) { nav.popBackStack() }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}
