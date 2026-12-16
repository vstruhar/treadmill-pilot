package com.threadmill.connect.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.threadmill.connect.TreadmillApp
import com.threadmill.connect.ble.SpeedRange
import com.threadmill.connect.model.Stage
import com.threadmill.connect.model.Workout
import com.threadmill.connect.model.WorkoutInterval
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class EditorViewModel(app: Application, private val workoutId: String?) : AndroidViewModel(app) {
    private val treadmill = app as TreadmillApp
    private val repository = treadmill.repository
    private val link = treadmill.link
    val range = link.state.map { it.metrics.speedRange }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val state = MutableStateFlow<Draft?>(null)
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            state.value = if (workoutId == null) {
                fresh()
            } else {
                repository.observeWorkout(workoutId).first()?.toDraft() ?: fresh()
            }
        }
    }

    fun rename(name: String) {
        if (name.isNotBlank()) error = null
        state.value = state.value?.copy(name = name)
    }

    fun add() {
        val current = state.value ?: return
        val speed = current.intervals.lastOrNull()?.speedKmh ?: 5.0
        state.value = current.copy(
            intervals = current.intervals + DraftInterval(UUID.randomUUID().toString(), Stage.Training, 60, speed),
        )
    }

    fun update(interval: DraftInterval) {
        val current = state.value ?: return
        state.value = current.copy(intervals = current.intervals.map { if (it.id == interval.id) interval else it })
    }

    fun move(id: String, delta: Int) {
        val current = state.value ?: return
        val next = current.intervals.reordered(id, delta)
        if (next !== current.intervals) state.value = current.copy(intervals = next)
    }

    fun duplicate(id: String) {
        val current = state.value ?: return
        val index = current.intervals.indexOfFirst { it.id == id }
        if (index < 0) return
        val copy = current.intervals[index].copy(id = UUID.randomUUID().toString())
        val next = current.intervals.toMutableList()
        next.add(index + 1, copy)
        state.value = current.copy(intervals = next)
    }

    fun delete(id: String) {
        val current = state.value ?: return
        if (current.intervals.size <= 1) return
        state.value = current.copy(intervals = current.intervals.filterNot { it.id == id })
    }

    fun save(onDone: () -> Unit) {
        val current = state.value ?: return
        if (current.name.isBlank()) {
            error = "Name the workout."
            return
        }
        viewModelScope.launch {
            repository.saveWorkout(
                Workout(
                    id = current.id,
                    name = current.name.trim(),
                    createdAt = current.createdAt,
                    updatedAt = System.currentTimeMillis(),
                    intervals = current.intervals.map {
                        WorkoutInterval(it.id, it.stage, it.durationSec, it.speedKmh)
                    },
                ),
            )
            onDone()
        }
    }

    private fun fresh(): Draft = Draft(
        id = UUID.randomUUID().toString(),
        name = "",
        createdAt = System.currentTimeMillis(),
        intervals = listOf(DraftInterval(UUID.randomUUID().toString(), Stage.WarmUp, 60, 3.0)),
    )

    companion object {
        fun factory(app: Application, workoutId: String?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return EditorViewModel(app, workoutId) as T
                }
            }
    }
}

data class Draft(
    val id: String,
    val name: String,
    val createdAt: Long,
    val intervals: List<DraftInterval>,
)

data class DraftInterval(
    val id: String,
    val stage: Stage,
    val durationSec: Int,
    val speedKmh: Double,
)

private fun Workout.toDraft() = Draft(
    id = id,
    name = name,
    createdAt = createdAt,
    intervals = intervals.map { DraftInterval(it.id, it.stage, it.durationSec, it.speedKmh) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(workoutId: String?, nav: NavHostController) {
    val app = LocalContext.current.applicationContext as TreadmillApp
    val model: EditorViewModel = viewModel(factory = EditorViewModel.factory(app, workoutId))
    val draft by model.state.collectAsState()
    val range by model.range.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    val current = draft
    val listState = rememberLazyListState()
    val reorder = rememberIntervalReorder(listState)
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(nav, "Back")
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    model.save { nav.popBackStack() }
                    if (model.error != null) scope.launch { listState.scrollToItem(0) }
                },
                enabled = current != null && reorder.draggedId == null,
            ) {
                Text("Save")
            }
        }
        if (current == null) {
            Text("Loading…", color = Mist)
            return
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(IntervalListSpacing),
        ) {
            item {
                ScreenTitle(if (workoutId == null) "New workout" else "Edit workout", Modifier.padding(vertical = 8.dp))
                OutlinedTextField(
                    value = current.name,
                    onValueChange = model::rename,
                    label = { Text("Workout name") },
                    shape = RoundedCornerShape(12.dp),
                    isError = model.error != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                model.error?.let { Text(it, color = Coral, modifier = Modifier.padding(bottom = 8.dp)) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
                    Text("Intervals", color = Paper, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(formatDuration(current.intervals.sumOf { it.durationSec }), color = Accent, fontWeight = FontWeight.SemiBold)
                }
            }
            itemsIndexed(reorder.preview(current.intervals), key = { _, interval -> interval.id }) { index, interval ->
                IntervalRow(
                    interval, index, current.intervals.size, reorder,
                    onClick = { editing = interval.id },
                    onMove = model::move,
                )
            }
        }
        OutlinedButton(
            enabled = reorder.draggedId == null,
            onClick = {
                model.add()
                // The first list item contains the workout name and duration.
                scope.launch { listState.animateScrollToItem(current.intervals.size + 1) }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(20.dp))
            Text("Add interval")
        }
    }
    val selected = current?.intervals?.firstOrNull { it.id == editing }
    if (selected != null) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            containerColor = CardInk,
            sheetState = sheet,
        ) {
            IntervalSheet(
                interval = selected,
                range = range,
                index = current.intervals.indexOf(selected),
                count = current.intervals.size,
                onDone = {
                    scope.launch {
                        sheet.hide()
                        if (!sheet.isVisible) editing = null
                    }
                },
                onChange = model::update,
                onDuplicate = { model.duplicate(selected.id) },
                onDelete = {
                    model.delete(selected.id)
                    editing = null
                },
                onMove = { delta -> model.move(selected.id, delta) },
            )
        }
    }
}

@Composable
private fun LazyItemScope.IntervalRow(
    interval: DraftInterval,
    index: Int,
    count: Int,
    reorder: IntervalReorder,
    onClick: () -> Unit,
    onMove: (String, Int) -> Unit,
) {
    val dragging = reorder.draggedId == interval.id
    Row(
        Modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .then(
                if (dragging) Modifier.graphicsLayer { translationY = reorder.translation() }
                else Modifier.animateItem(),
            )
            .panel(selected = dragging)
            .clickable(onClickLabel = "Edit interval", onClick = onClick)
            .semantics {
                stateDescription = "Interval ${index + 1} of $count"
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction("Move earlier") {
                        onMove(interval.id, -1)
                        true
                    })
                    if (index < count - 1) add(CustomAccessibilityAction("Move later") {
                        onMove(interval.id, 1)
                        true
                    })
                }
            }
            .padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count > 1) {
            Box(
                Modifier.size(48.dp).reorderHandle(interval.id, reorder, onMove),
                contentAlignment = Alignment.Center,
            ) {
                if (dragging) {
                    Text("${index + 1}", color = Accent, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.DragHandle, contentDescription = "Reorder", tint = Mist)
                }
            }
        } else {
            Spacer(Modifier.size(12.dp))
        }
        IntervalValues(interval.stage, interval.durationSec, interval.speedKmh)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntervalSheet(
    interval: DraftInterval,
    range: SpeedRange?,
    index: Int,
    count: Int,
    onDone: () -> Unit,
    onChange: (DraftInterval) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Interval ${index + 1} of $count",
                color = Paper, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f),
            )
            Button(onClick = onDone, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                Text("Done")
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 2,
        ) {
            Stage.entries.forEach { stage ->
                val selected = interval.stage == stage
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) stageColor(stage) else Ink)
                        .selectable(selected, role = Role.RadioButton) { onChange(interval.copy(stage = stage)) }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stage.label, color = if (selected) Ink else Paper, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Ink, modifier = Modifier.size(18.dp))
                }
            }
        }
        Column(Modifier.background(Ink, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Stepper("Time", formatDuration(interval.durationSec)) {
                onChange(interval.copy(durationSec = (interval.durationSec + it * 5).coerceIn(5, 3 * 60 * 60)))
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Stepper("Speed", formatSpeed(interval.speedKmh)) { delta ->
                onChange(interval.copy(speedKmh = stepSpeed(interval.speedKmh, delta, range)))
            }
        }
        if (count > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onMove(-1) }, enabled = index > 0, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, modifier = Modifier.padding(end = 4.dp).size(20.dp))
                    Text("Earlier")
                }
                OutlinedButton(onClick = { onMove(1) }, enabled = index < count - 1, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.padding(end = 4.dp).size(20.dp))
                    Text("Later")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onDuplicate, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp), tint = Paper)
                Text("Duplicate", color = Paper)
            }
            if (count > 1) {
                TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp), tint = Coral)
                    Text("Delete", color = Coral)
                }
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Mist, modifier = Modifier.weight(1f))
        val colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = CardInk, contentColor = Accent)
        FilledTonalIconButton(onClick = { onStep(-1) }, colors = colors) {
            Icon(Icons.Outlined.Remove, contentDescription = "Decrease $label")
        }
        Text(value, color = Paper, modifier = Modifier.widthIn(min = 98.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        FilledTonalIconButton(onClick = { onStep(1) }, colors = colors) {
            Icon(Icons.Filled.Add, contentDescription = "Increase $label")
        }
    }
}

private val IntervalListSpacing = 8.dp

internal fun List<DraftInterval>.reordered(id: String, delta: Int): List<DraftInterval> {
    if (delta == 0) return this
    val from = indexOfFirst { it.id == id }
    if (from < 0) return this
    val to = (from + delta).coerceIn(0, lastIndex)
    if (from == to) return this
    val next = toMutableList()
    next.add(to, next.removeAt(from))
    return next
}

private fun stepSpeed(current: Double, direction: Int, range: SpeedRange?): Double {
    val min = range?.minKmh ?: 0.5
    val max = range?.maxKmh ?: 20.0
    val stepped = ((current + direction * 0.1) * 10).roundToInt() / 10.0
    return stepped.coerceIn(min, max)
}
