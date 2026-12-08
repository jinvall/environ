package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.ai.configureAppCheck
import com.example.ui.EnvironSection
import com.example.ui.EnvironViewModel
import com.example.ui.screens.AnalyticsSuiteScreen
import com.example.ui.screens.AnomaliesScreen
import com.example.ui.screens.AudioLabScreen
import com.example.ui.screens.EnvironmentLabScreen
import com.example.ui.screens.ExperimentsScreen
import com.example.ui.screens.ExternalHardwareScreen
import com.example.ui.screens.FrequencyLabScreen
import com.example.ui.screens.GridSurveyScreen
import com.example.ui.screens.MagneticLabScreen
import com.example.ui.screens.MotionLabScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.ReportsAndDiagnosticsScreen
import com.example.ui.screens.SensorInventoryScreen
import com.example.ui.screens.SessionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.Spatial3DScreen
import com.example.ui.screens.TimelineAndAnalystScreen
import com.example.ui.theme.EnvironTheme
import com.example.ui.theme.MonoReadoutSmall
import com.example.ui.theme.NominalGreen
import com.example.ui.theme.TelemetryCyan
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val vm: EnvironViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            EnvironTheme(darkTheme = settings.darkTheme) {
                EnvironRootApp(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnvironRootApp(vm: EnvironViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: EnvironSection.OVERVIEW.route
    val currentSection = EnvironSection.entries.firstOrNull { it.route == currentRoute } ?: EnvironSection.OVERVIEW

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()
    val isObserving by vm.isObserving.collectAsStateWithLifecycle()

    LaunchedEffect(statusBanner) {
        statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            vm.dismissBanner()
        }
    }

    fun navigateTo(section: EnvironSection) {
        navController.navigate(section.route) {
            popUpTo(EnvironSection.OVERVIEW.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    if (currentSection != EnvironSection.OVERVIEW) {
        BackHandler { navigateTo(EnvironSection.OVERVIEW) }
    }

    val primaryTabs = listOf(
        EnvironSection.OVERVIEW,
        EnvironSection.SPATIAL,
        EnvironSection.ANALYTICS,
        EnvironSection.INVENTORY,
        EnvironSection.ANOMALIES
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
                Text(
                    text = "ENVIRON OBSERVATORY",
                    style = MaterialTheme.typography.titleMedium,
                    color = TelemetryCyan,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                )
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    EnvironSection.entries.forEach { section ->
                        NavigationDrawerItem(
                            icon = { Icon(sectionIcon(section), contentDescription = section.title) },
                            label = { Text(section.title) },
                            selected = currentSection == section,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateTo(section)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .testTag("drawer_${section.route}")
                        )
                    }
                }
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 640.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "ENVIRON",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TelemetryCyan,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "• ${currentSection.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("open_drawer_button")
                            ) {
                                Icon(Icons.Default.Menu, contentDescription = "Open observatory menu")
                            }
                        },
                        actions = {
                            Text(
                                text = if (isObserving) "LIVE" else "PAUSED",
                                style = MonoReadoutSmall,
                                color = if (isObserving) NominalGreen else MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 16.dp)
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    if (!isWide) {
                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                            primaryTabs.forEach { sec ->
                                NavigationBarItem(
                                    selected = currentSection == sec,
                                    onClick = { navigateTo(sec) },
                                    icon = { Icon(sectionIcon(sec), contentDescription = sec.title) },
                                    label = {
                                        Text(
                                            text = sec.title.substringBefore(" "),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${sec.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isWide) {
                        NavigationRail(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                        ) {
                            EnvironSection.entries.forEach { sec ->
                                NavigationRailItem(
                                    selected = currentSection == sec,
                                    onClick = { navigateTo(sec) },
                                    icon = { Icon(sectionIcon(sec), contentDescription = sec.title) },
                                    label = {
                                        Text(
                                            text = sec.title.substringBefore(" "),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = EnvironSection.OVERVIEW.route,
                            modifier = Modifier.widthIn(max = 960.dp)
                        ) {
                            composable(EnvironSection.OVERVIEW.route) { OverviewScreen(vm) { navigateTo(it) } }
                            composable(EnvironSection.EXPERIMENTS.route) { ExperimentsScreen(vm) }
                            composable(EnvironSection.SPATIAL.route) { Spatial3DScreen(vm) }
                            composable(EnvironSection.ANALYTICS.route) { AnalyticsSuiteScreen(vm) }
                            composable(EnvironSection.INVENTORY.route) { SensorInventoryScreen(vm) }
                            composable(EnvironSection.GRID_SURVEY.route) { GridSurveyScreen(vm) }
                            composable(EnvironSection.MOTION.route) { MotionLabScreen(vm) }
                            composable(EnvironSection.MAGNETIC.route) { MagneticLabScreen(vm) }
                            composable(EnvironSection.FREQUENCY.route) { FrequencyLabScreen(vm) }
                            composable(EnvironSection.AUDIO.route) { AudioLabScreen(vm) }
                            composable(EnvironSection.ENVIRONMENT.route) { EnvironmentLabScreen(vm) }
                            composable(EnvironSection.ANOMALIES.route) { AnomaliesScreen(vm) }
                            composable(EnvironSection.TIMELINE.route) { TimelineAndAnalystScreen(vm) }
                            composable(EnvironSection.SESSIONS.route) { SessionsScreen(vm) }
                            composable(EnvironSection.HARDWARE.route) { ExternalHardwareScreen(vm) }
                            composable(EnvironSection.REPORTS.route) { ReportsAndDiagnosticsScreen(vm) }
                            composable(EnvironSection.SETTINGS.route) { SettingsScreen(vm) }
                        }
                    }
                }
            }
        }
    }
}

private fun sectionIcon(section: EnvironSection): ImageVector = when (section) {
    EnvironSection.OVERVIEW -> Icons.Default.Dashboard
    EnvironSection.EXPERIMENTS -> Icons.Default.Science
    EnvironSection.SPATIAL -> Icons.Default.Layers
    EnvironSection.ANALYTICS -> Icons.Default.QueryStats
    EnvironSection.INVENTORY -> Icons.Default.Sensors
    EnvironSection.GRID_SURVEY -> Icons.Default.GridOn
    EnvironSection.MOTION -> Icons.Default.Analytics
    EnvironSection.MAGNETIC -> Icons.Default.Explore
    EnvironSection.FREQUENCY -> Icons.Default.GraphicEq
    EnvironSection.AUDIO -> Icons.Default.Mic
    EnvironSection.ENVIRONMENT -> Icons.Default.Thermostat
    EnvironSection.ANOMALIES -> Icons.Default.Warning
    EnvironSection.TIMELINE -> Icons.Default.Timeline
    EnvironSection.SESSIONS -> Icons.Default.History
    EnvironSection.HARDWARE -> Icons.Default.Usb
    EnvironSection.REPORTS -> Icons.Default.Assessment
    EnvironSection.SETTINGS -> Icons.Default.Settings
}
