package com.distracted.app.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.distracted.app.DistractedApplication
import com.distracted.app.system.BlockerMonitorService
import com.distracted.app.system.WatchdogWorker
import com.distracted.app.ui.components.ProtectionGateDialog
import com.distracted.app.ui.screens.DashboardScreen
import com.distracted.app.ui.screens.ProtectionScreen
import com.distracted.app.ui.screens.RulesScreen
import com.distracted.app.ui.theme.DistractedTheme
import com.distracted.app.ui.theme.ObsidianBg
import com.distracted.app.ui.theme.SlateSurface

private data class NavTab(
    val label: String,
    val icon: ImageVector
)

class MainActivity : ComponentActivity() {

    private val appContainer
        get() = (application as DistractedApplication).container

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(appContainer)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlockerMonitorService.ensureRunning(this)
        WatchdogWorker.schedule(this)

        setContent {
            DistractedTheme {
                DistractedAppRoot(
                    viewModel = viewModel,
                    appContainer = appContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DistractedAppRoot(
    viewModel: MainViewModel,
    appContainer: com.distracted.app.di.AppContainer
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = remember {
        listOf(
            NavTab("Dashboard", Icons.Default.Dashboard),
            NavTab("Rules", Icons.Default.Gavel),
            NavTab("Vault", Icons.Default.Lock)
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissionsAndUsage()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setUiVisible(true)
                Lifecycle.Event.ON_RESUME -> viewModel.refreshPermissionsAndUsage()
                Lifecycle.Event.ON_STOP -> viewModel.setUiVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.setUiVisible(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Distracted",
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianBg
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = SlateSurface) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> DashboardScreen(
                    state = state,
                    appsProvider = appContainer.installedAppsProvider,
                    permissionChecker = appContainer.permissionChecker,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            appContainer.permissionChecker.openAppNotificationSettings()
                        }
                    },
                    onGoToRules = { selectedTab = 1 },
                    onApplyPending = viewModel::applyPendingChange,
                    onCancelPending = viewModel::cancelPendingChange,
                    onLockPartnerSessionNow = viewModel::endPartnerSessionNow
                )

                1 -> RulesScreen(
                    state = state,
                    appsProvider = appContainer.installedAppsProvider,
                    onSaveRule = viewModel::saveRule,
                    onToggleRule = viewModel::toggleRuleEnabled,
                    onDeleteRule = viewModel::deleteRule,
                    onAddPreset = viewModel::addQuickPreset
                )

                2 -> ProtectionScreen(
                    state = state,
                    permissionChecker = appContainer.permissionChecker,
                    onToggleStrictMode = viewModel::toggleStrictMode,
                    onUpdateBlockScreen = viewModel::updateBlockScreenContent,
                    onSelectMode = viewModel::updateProtectionMode,
                    onSelectCooldownHours = viewModel::updateCooldownHours,
                    onSetPartnerPin = viewModel::setPartnerPin,
                    onToggleTamperGuard = viewModel::toggleTamperGuard,
                    onUnlockPartnerSession = viewModel::unlockPartnerSession,
                    onLockPartnerSessionNow = viewModel::endPartnerSessionNow,
                    onApplyPending = viewModel::applyPendingChange,
                    onCancelPending = viewModel::cancelPendingChange
                )
            }
        }
    }

    state.pendingGateMutation?.let { mutation ->
        ProtectionGateDialog(
            mutation = mutation,
            config = state.protectionConfig,
            pinError = state.gatePinError,
            onAuthorizeWithPin = viewModel::authorizePendingGateWithPin,
            onQueueCooldown = viewModel::queuePendingGateForCooldown,
            onDismiss = viewModel::dismissGateDialog
        )
    }
}
