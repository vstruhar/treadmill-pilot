package com.threadmill.connect.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.threadmill.connect.TreadmillApp

@Composable
fun AppNav(app: TreadmillApp) {
    val nav = rememberNavController()
    val run by app.runController.ui.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val selectedTab = tabs.indexOfFirst { it.route == route }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    LaunchedEffect(run.savedRunId) {
        val id = run.savedRunId ?: return@LaunchedEffect
        nav.navigate("summary/$id") {
            popUpTo("run") { inclusive = true }
            launchSingleTop = true
        }
        app.runController.consumeSavedRun()
    }
    Scaffold(
        containerColor = Ink,
        bottomBar = {
            if (selectedTab >= 0) TabBar(nav, selectedTab)
        },
    ) { padding ->
        val layout = LocalLayoutDirection.current
        val bottom = padding.calculateBottomPadding()
        val tabInsets = PaddingValues(start = 20.dp, top = 18.dp, end = 20.dp, bottom = bottom + 4.dp)
        Column(
            Modifier.fillMaxSize().padding(
                start = padding.calculateStartPadding(layout),
                top = padding.calculateTopPadding(),
                end = padding.calculateEndPadding(layout),
                bottom = if (selectedTab >= 0) 0.dp else bottom,
            ),
        ) {
            if (run.active && route != "run" && !route.startsWith("summary")) {
                TextButton(onClick = { nav.navigate("run") { launchSingleTop = true } }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.DirectionsRun, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Return to run", modifier = Modifier.padding(horizontal = 6.dp))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            NavHost(
                nav,
                startDestination = "workouts",
                modifier = Modifier.weight(1f),
                enterTransition = {
                    when {
                        targetState.destination.route == "run" -> EnterTransition.None
                        targetState.destination.route.isTab() -> fadeIn(tween(120))
                        else -> fadeIn(tween(140)) + slideInHorizontally(spring(stiffness = 520f)) { direction * it / 5 }
                    }
                },
                exitTransition = { fadeOut(tween(100)) },
                popEnterTransition = { fadeIn(tween(140)) },
                popExitTransition = {
                    if (initialState.destination.route.isTab()) fadeOut(tween(100))
                    else fadeOut(tween(140)) + slideOutHorizontally(spring(stiffness = 520f)) { direction * it / 5 }
                },
            ) {
                composable("workouts") { WorkoutsScreen(nav, tabInsets, runActive = run.active) }
                composable("history") { HistoryScreen(nav, tabInsets) }
                composable("stats") { StatsScreen(nav, tabInsets) }
                composable("settings") { SettingsScreen(nav, tabInsets) }
                composable("pair") { TreadmillPickerScreen(nav) }
                composable("workout/{id}") { entry ->
                    WorkoutDetailScreen(entry.arguments?.getString("id").orEmpty(), nav)
                }
                composable("editor/{id}") { entry ->
                    val id = entry.arguments?.getString("id")
                    EditorScreen(if (id == "new") null else id, nav)
                }
                composable("run") { RunScreen(app, nav) }
                composable("summary/{id}") { entry ->
                    SummaryScreen(entry.arguments?.getString("id").orEmpty(), nav)
                }
            }
        }
    }
}

private data class Tab(val route: String, val title: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("workouts", "Workouts", Icons.AutoMirrored.Filled.DirectionsRun),
    Tab("history", "History", Icons.Filled.History),
    Tab("stats", "Stats", Icons.Filled.BarChart),
    Tab("settings", "Settings", Icons.Outlined.Settings),
)

private fun String?.isTab() = tabs.any { it.route == this }

internal fun NavHostController.openTab(route: String) {
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo("workouts") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun TabBar(nav: NavHostController, selected: Int) {
    val position by animateFloatAsState(
        selected.toFloat(), spring(dampingRatio = 1f, stiffness = 540f), label = "Selected tab",
    )
    val largeText = LocalDensity.current.fontScale > 1.2f
    val tabShape = if (largeText) RoundedCornerShape(14.dp) else CircleShape
    val barShape = if (largeText) RoundedCornerShape(19.dp) else CircleShape
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Ink.copy(alpha = 0f), Ink.copy(alpha = 0.92f), Ink)))
            .navigationBarsPadding()
            .padding(horizontal = if (largeText) 6.dp else 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Let labels grow with Android's font size until the longest tab fills its slot.
        val labelSize = with(LocalDensity.current) {
            val slot = (minOf(maxWidth, 520.dp) - 10.dp) / tabs.size
            minOf(12f, (slot / 5.2f).toSp().value).sp
        }
        Row(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().height(IntrinsicSize.Min)
                .clip(barShape)
                .background(CardInk.copy(alpha = 0.96f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), barShape)
                .padding(5.dp)
                .selectableGroup()
                .drawBehind {
                    val width = size.width / tabs.size
                    val index = if (layoutDirection == LayoutDirection.Rtl) tabs.lastIndex - position else position
                    drawRoundRect(
                        Color.White.copy(alpha = 0.09f), Offset(index * width, 0f),
                        Size(width, size.height), CornerRadius(if (largeText) 14.dp.toPx() else size.height / 2),
                    )
                },
        ) {
            tabs.forEachIndexed { index, tab ->
                val active = index == selected
                val tint by animateColorAsState(if (active) Accent else Mist, tween(120), label = "Tab color")
                Column(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp).clip(tabShape)
                        .selectable(selected = active, role = Role.Tab) { nav.openTab(tab.route) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    val icon = if (active && tab.route == "settings") Icons.Filled.Settings else tab.icon
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
                    Text(tab.title, color = tint, fontSize = labelSize, lineHeight = labelSize * 1.33f, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
