package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.overlay.OverlayStateBus
import com.example.ui.screens.ControlScreen
import com.example.ui.screens.DidiAdapterScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.RulesScreen
import com.example.ui.screens.ZonesScreen
import com.example.ui.screens.isDidiAccessibilityEnabled
import com.example.ui.theme.AnthiDidiOrange
import com.example.ui.theme.AnthiDriverTheme
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateSurface
import com.example.ui.theme.AnthiTextSecondary
import com.example.viewmodel.MainTab
import com.example.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            AnthiDriverTheme {
                AnthiDriverApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val enabled = isDidiAccessibilityEnabled(this)
        if (OverlayStateBus.state.value.isAccessibilityConnected != enabled) {
            OverlayStateBus.updateAccessibilityStatus(
                connected = enabled,
                note = if (enabled) {
                    "Accesibilidad conectada"
                } else {
                    "Accesibilidad pendiente de activar"
                }
            )
        }
    }
}

@Composable
private fun AnthiDriverApp(
    viewModel: MainViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Permiso de notificación para servicio en primer plano del escudo (Android 13+)
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(uiState.isLoggedIn) {
        if (uiState.isLoggedIn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(uiState.bannerMessage) {
        val msg = uiState.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    if (!uiState.isLoggedIn) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = AnthiObsidian,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            LoginScreen(
                form = uiState.loginForm,
                onLicenseCodeChanged = viewModel::onLicenseCodeChanged,
                onPhoneChanged = viewModel::onPhoneChanged,
                onSubmit = viewModel::submitLicenseLogin,
                modifier = Modifier.padding(innerPadding)
            )
        }
    } else {
        // Volver a la pestaña Control al presionar Atrás en pestañas secundarias
        BackHandler(enabled = uiState.activeTab != MainTab.CONTROL) {
            viewModel.selectTab(MainTab.CONTROL)
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = AnthiObsidian,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = AnthiSlateElevated,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = AnthiSlateSurface,
                    tonalElevation = 0.dp
                ) {
                    MainTab.entries.forEach { tab ->
                        val selected = uiState.activeTab == tab
                        val icon = when (tab) {
                            MainTab.CONTROL -> if (selected) Icons.Filled.Shield else Icons.Outlined.Shield
                            MainTab.RULES -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
                            MainTab.ZONES -> if (selected) Icons.Filled.LocationOff else Icons.Outlined.LocationOff
                            MainTab.DIDI -> if (selected) Icons.Filled.DirectionsCar else Icons.Outlined.DirectionsCar
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AnthiDidiOrange,
                                selectedTextColor = AnthiDidiOrange,
                                indicatorColor = AnthiDidiOrange.copy(alpha = 0.16f),
                                unselectedIconColor = AnthiTextSecondary,
                                unselectedTextColor = AnthiTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AnthiObsidian)
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                    Crossfade(
                        targetState = uiState.activeTab,
                        label = "main_tab_crossfade"
                    ) { tab ->
                        when (tab) {
                            MainTab.CONTROL -> ControlScreen(
                                overlayState = uiState.overlayState,
                                ruleConfig = uiState.ruleConfig,
                                activeRecord = uiState.activeRecord,
                                isAdminUser = uiState.isAdminUser,
                                adminRecords = uiState.localAdminRecords,
                                onToggleEngineActive = viewModel::toggleEngineActiveManual,
                                onToggleOnlyExpress = viewModel::toggleOnlyExpress,
                                onToggleOnlyAirportMode = viewModel::toggleOnlyAirportMode,
                                onToggleAirportExtended4km = viewModel::toggleAirportExtended4km,
                                onSetPanelExpanded = viewModel::setPanelExpandedManual,
                                onOpenSettings = { viewModel.selectTab(MainTab.DIDI) },
                                onLogout = viewModel::logout
                            )
                            MainTab.RULES -> RulesScreen(
                                config = uiState.ruleConfig,
                                onlyExpressEnabled = uiState.overlayState.onlyExpressEnabled,
                                simulator = uiState.simulator,
                                onToggleOnlyExpress = viewModel::toggleOnlyExpress,
                                onUpdateConfig = viewModel::updateRuleConfig,
                                onUpdateSimulator = viewModel::updateSimulatorInputs,
                                onRunSimulation = viewModel::runRuleSimulation
                            )
                            MainTab.ZONES -> ZonesScreen(
                                config = uiState.ruleConfig,
                                onAddBlockedZone = viewModel::addBlockedZone,
                                onRemoveBlockedZone = viewModel::removeBlockedZone,
                                onSavePriorityZone = viewModel::addOrUpdatePriorityZone,
                                onRemovePriorityZone = viewModel::removePriorityZone
                            )
                            MainTab.DIDI -> DidiAdapterScreen(
                                profile = uiState.calibrationProfile,
                                overlayState = uiState.overlayState,
                                parserResult = uiState.didiParserPreviewResult,
                                onRunParserTest = viewModel::runDidiParserTest
                            )
                        }
                    }
                }
            }
        }
    }
}
