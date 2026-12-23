package com.fraudstrike.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.fraudstrike.app.ui.screens.HistoryScreen
import com.fraudstrike.app.ui.screens.HomeScreen
import com.fraudstrike.app.ui.screens.InputScreen
import com.fraudstrike.app.ui.screens.ResultScreen
import com.fraudstrike.app.ui.screens.ScanScreen
import com.fraudstrike.app.ui.screens.SettingsScreen

@Composable
fun FraudStrikeApp(vm: MainViewModel) {
    // White status-bar icons over the blue home header and the camera; dark ones on light pages.
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val lightIcons = dark || vm.top == Screen.Home || vm.top == Screen.Scan
    androidx.compose.runtime.SideEffect {
        val window = (view.context as android.app.Activity).window
        androidx.core.view.WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !lightIcons
    }
    BackHandler(enabled = vm.stack.size > 1) { vm.back() }

    // Slide forward when the stack grows, back when it shrinks.
    var lastDepth by remember { mutableIntStateOf(vm.stack.size) }
    val forward = vm.stack.size >= lastDepth
    lastDepth = vm.stack.size

    // Keeps typed text and scroll position while a screen is under another one; forgets it once closed.
    val saved = rememberSaveableStateHolder()
    var open by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(vm.stack) {
        val now = vm.stack.mapTo(mutableSetOf()) { it.key }
        (open - now).forEach(saved::removeState)
        open = now
    }

    // Tabs show the bar only at the top level, not when opened from inside a check.
    val showBar = vm.stack.size <= 2 && TABS.any { it.screen == vm.top }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.weight(1f).then(if (showBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
            AnimatedContent(
                targetState = vm.top,
                contentKey = { it.key },
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(280)) { w -> dir * w / 5 } + fadeIn(tween(280))) togetherWith
                        (slideOutHorizontally(tween(220)) { w -> -dir * w / 8 } + fadeOut(tween(180)))
                },
                label = "nav",
            ) { screen ->
                saved.SaveableStateProvider(screen.key) {
                    when (screen) {
                        Screen.Home -> HomeScreen(vm)
                        is Screen.Input -> InputScreen(vm, screen.kind)
                        Screen.Scan -> ScanScreen(vm)
                        Screen.Result -> ResultScreen(vm)
                        Screen.Settings -> SettingsScreen(vm)
                        Screen.History -> HistoryScreen(vm)
                    }
                }
            }
        }
        if (showBar) {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                TABS.forEach { tab ->
                    NavigationBarItem(
                        selected = vm.top == tab.screen,
                        onClick = { if (vm.top != tab.screen) vm.tab(tab.screen) },
                        icon = { Icon(tab.icon, null) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

private val Screen.key: String get() = javaClass.simpleName + ((this as? Screen.Input)?.kind ?: "")

private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Screen.Home, "Home", Icons.Rounded.Home),
    Tab(Screen.History, "History", Icons.Rounded.History),
    Tab(Screen.Settings, "Settings", Icons.Rounded.Settings),
)
