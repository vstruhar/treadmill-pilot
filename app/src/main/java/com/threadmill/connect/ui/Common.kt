package com.threadmill.connect.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.threadmill.connect.model.Stage

@Composable
fun BackButton(nav: NavHostController, label: String) {
    TextButton(onClick = { nav.popBackStack() }, contentPadding = PaddingValues(end = 8.dp)) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
        Text(label)
    }
}

private val PanelShape = RoundedCornerShape(20.dp)

internal fun Modifier.panel(selected: Boolean = false): Modifier =
    clip(PanelShape)
        .background(CardInk)
        .border(1.dp, if (selected) Accent else Color.White.copy(alpha = 0.06f), PanelShape)

@Composable
internal fun Modifier.pressablePanel(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 900f),
        label = "Panel press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
        .panel()
        .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
}

@Composable
internal fun ScreenTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier = modifier.semantics { heading() }, color = Paper, style = MaterialTheme.typography.headlineLarge)
}

@Composable
internal fun EmptyState(icon: ImageVector, title: String, hint: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(36.dp))
        Text(title, color = Paper, style = MaterialTheme.typography.titleMedium)
        Text(hint, color = Mist, fontSize = 14.sp)
    }
}

@Composable
internal fun Metric(icon: ImageVector, value: String, description: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = description, tint = Mist, modifier = Modifier.size(17.dp))
        Text(value, color = Paper, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MetricRow(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 3,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
internal fun MetricValue(label: String, value: String) {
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
internal fun Stat(label: String, value: String, modifier: Modifier, highlight: Boolean = false) {
    Column(
        modifier.panel().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Mist, style = MaterialTheme.typography.labelMedium)
        Text(value, color = if (highlight) Accent else Paper, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    }
}

@Composable
internal fun DeleteButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = Ink),
    ) { Text("Delete") }
}

@Composable
internal fun IntervalGroupRow(index: Int, count: Int, content: @Composable () -> Unit) {
    val top = if (index == 0) 20.dp else 0.dp
    val bottom = if (index == count - 1) 20.dp else 0.dp
    Column(
        Modifier.fillMaxWidth().background(CardInk, RoundedCornerShape(top, top, bottom, bottom))
            .padding(start = 16.dp),
    ) {
        if (index > 0) HorizontalDivider(thickness = 0.5.dp)
        Box(Modifier.padding(end = 16.dp, top = 13.dp, bottom = 13.dp)) { content() }
    }
}

@Composable
internal fun RowScope.IntervalValues(stage: Stage, seconds: Int, speedKmh: Double) {
    if (LocalDensity.current.fontScale > 1.15f) {
        Column(Modifier.weight(1f)) {
            Text(stage.label, color = stageColor(stage), fontWeight = FontWeight.SemiBold)
            Text("${formatDuration(seconds)} · ${formatSpeed(speedKmh)}", color = Paper, fontSize = 15.sp)
        }
        return
    }
    Text(stage.label, color = stageColor(stage), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
    Text(formatDuration(seconds), color = Paper, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 8.dp))
    Text(formatSpeed(speedKmh), color = Paper, fontSize = 15.sp, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 80.dp))
}
