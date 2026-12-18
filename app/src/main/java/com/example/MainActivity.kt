package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.ui.RaphaelViewModel
import com.example.ui.screens.HojeScreen
import com.example.ui.screens.RaphaelHubScreen
import com.example.ui.screens.SistemaScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.AbyssalVoid
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.RaphaelTheme
import com.example.voice.RaphaelVoiceService

sealed class RaphaelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    data object Raphael : RaphaelDestination("raphael", "Raphael", Icons.Default.GraphicEq)
    data object Hoje : RaphaelDestination("hoje", "Hoje", Icons.Default.EventNote)
    data object Studio : RaphaelDestination("studio", "Criação", Icons.Default.AutoAwesome)
    data object Sistema : RaphaelDestination("sistema", "Sistema", Icons.Default.Tune)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val viewModel: RaphaelViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            RaphaelTheme(palette = settings.hologramPalette) {
                RaphaelAppShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun RaphaelAppShell(viewModel: RaphaelViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val agendaEvents by viewModel.agendaEvents.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val creations by viewModel.creations.collectAsStateWithLifecycle()
    val notifications by viewModel.capturedNotifications.collectAsStateWithLifecycle()
    val missionSteps by viewModel.missionSteps.collectAsStateWithLifecycle()
    val pendingAction by viewModel.pendingSensitiveAction.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val researchResults by viewModel.researchResults.collectAsStateWithLifecycle()
    val researchSummary by viewModel.researchSummary.collectAsStateWithLifecycle()
    val mapResults by viewModel.mapResults.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val geminiDemoNoticeVisible by viewModel.geminiDemoNoticeVisible.collectAsStateWithLifecycle()

    val hasMicPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    val singlePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && settings.continuousListening) {
            RaphaelVoiceService.startContinuous(context)
        }
        viewModel.refreshDeviceState()
    }

    val startupPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.RECORD_AUDIO] == true && settings.continuousListening) {
            RaphaelVoiceService.startContinuous(context)
        }
        viewModel.refreshDeviceState()
    }

    LaunchedEffect(Unit) {
        val toRequest = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (toRequest.isNotEmpty()) {
            startupPermissionsLauncher.launch(toRequest.toTypedArray())
        } else if (settings.continuousListening) {
            RaphaelVoiceService.startContinuous(context)
        }
    }

    LaunchedEffect(statusToast) {
        val msg = statusToast
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusToast()
        }
    }

    val destinations = listOf(
        RaphaelDestination.Raphael,
        RaphaelDestination.Hoje,
        RaphaelDestination.Studio,
        RaphaelDestination.Sistema
    )
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val navigateTo: (RaphaelDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 640.dp

        Scaffold(
            containerColor = AbyssalVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = DeepSpaceSurface,
                        tonalElevation = 0.dp
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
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
                if (useRail) {
                    NavigationRail(containerColor = DeepSpaceSurface) {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = RaphaelDestination.Raphael.route
                    ) {
                        composable(RaphaelDestination.Raphael.route) {
                            RaphaelHubScreen(
                                settings = settings,
                                voiceState = voiceState,
                                messages = chatMessages,
                                missionSteps = missionSteps,
                                pendingAction = pendingAction,
                                isBusy = isBusy,
                                hasMicPermission = hasMicPermission,
                                geminiDemoNoticeVisible = geminiDemoNoticeVisible,
                                onRequestMicPermission = {
                                    singlePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onTapHologram = {
                                    viewModel.onHologramTapped(hasMicPermission) {
                                        singlePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onToggleContinuous = { enabled ->
                                    viewModel.toggleContinuousListening(enabled, hasMicPermission)
                                },
                                onSendCommand = { text -> viewModel.sendCommand(text) },
                                onAnalyzePhoto = { uri, q -> viewModel.analyzeSelectedImage(uri, q) },
                                onResolveSensitiveAction = { approved ->
                                    viewModel.resolveSensitiveAction(approved)
                                },
                                onClearVisualChat = { viewModel.clearVisualChatOnly() },
                                onDismissDemoNotice = { viewModel.dismissDemoNotice() },
                                onOpenBatterySettings = {
                                    viewModel.executeDeviceAction { viewModel.deviceController.openBatteryOptimizationSettings() }
                                },
                                onOpenAppPermissions = {
                                    viewModel.executeDeviceAction { viewModel.deviceController.openAppPermissionSettings() }
                                },
                                onDismissInstallSetup = { viewModel.updateHideInstallSetupBanner(true) }
                            )
                        }

                        composable(RaphaelDestination.Hoje.route) {
                            HojeScreen(
                                events = agendaEvents,
                                tasks = tasks,
                                onCreateEvent = viewModel::createAgendaEvent,
                                onToggleEvent = viewModel::toggleAgendaEvent,
                                onDeleteEvent = viewModel::deleteAgendaEvent,
                                onCreateTask = viewModel::createTask,
                                onToggleTask = viewModel::toggleTask,
                                onDeleteTask = viewModel::deleteTask
                            )
                        }

                        composable(RaphaelDestination.Studio.route) {
                            StudioScreen(
                                creations = creations,
                                researchResults = researchResults,
                                researchSummary = researchSummary,
                                mapResults = mapResults,
                                isBusy = isBusy,
                                onRunAgentPrompt = { prompt, agent ->
                                    viewModel.sendCommand(prompt, forcedAgent = agent)
                                },
                                onAnalyzePhoto = viewModel::analyzeSelectedImage,
                                onDeleteCreation = viewModel::deleteCreation,
                                onRunWebResearch = viewModel::runWebResearch,
                                onSearchMapPlaces = viewModel::searchMapPlaces,
                                onOpenMapCoordinates = viewModel::openMapCoordinates,
                                onNavigateToDestination = viewModel::navigateToDestination,
                                onJumpToChat = { navigateTo(RaphaelDestination.Raphael) }
                            )
                        }

                        composable(RaphaelDestination.Sistema.route) {
                            SistemaScreen(
                                settings = settings,
                                memories = memories,
                                telemetry = telemetry,
                                installedApps = installedApps,
                                notifications = notifications,
                                deviceController = viewModel.deviceController,
                                onSaveMemory = viewModel::addOrUpdateMemory,
                                onDeleteMemory = viewModel::deleteMemory,
                                onExecuteDeviceAction = viewModel::executeDeviceAction,
                                onRefreshTelemetry = viewModel::refreshDeviceState,
                                onRequestPermission = { perm -> singlePermissionLauncher.launch(perm) },
                                onUpdateUserTitle = viewModel::updateUserTitle,
                                onUpdateLanguage = viewModel::updateLanguage,
                                onUpdateProvider = viewModel::updateProvider,
                                onUpdatePollinations = viewModel::updatePollinationsConfig,
                                onUpdateThirdParty = viewModel::updateThirdPartyConfig,
                                onUpdateVoiceTuning = viewModel::updateVoiceTuning,
                                onUpdateVoiceCaptureMode = viewModel::updateVoiceCaptureMode,
                                onUpdatePalette = viewModel::updatePalette,
                                onUpdateConfirmSensitive = viewModel::updateConfirmSensitive,
                                onUpdateShowInstallBanner = { show -> viewModel.updateHideInstallSetupBanner(!show) }
                            )
                        }
                    }
                }
            }
        }
    }
}
