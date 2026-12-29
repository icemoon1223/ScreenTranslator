package com.screentranslator.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.screentranslator.app.ui.components.BatteryKeepAliveCard
import com.screentranslator.app.ui.components.EngineSettingsCard
import com.screentranslator.app.ui.components.FloatingBallToggleCard
import com.screentranslator.app.ui.components.PermissionStatusCard
import com.screentranslator.app.util.PermissionUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    // Refresh permission statuses every time the user returns from system settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                viewModel.refreshDownloadedModels()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeStatusMessage()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(
                            text = "屏译",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "跨应用全局屏幕实时翻译工具",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FloatingBallToggleCard(
                    isRunning = uiState.overlayRunning,
                    onToggle = { viewModel.toggleFloatingBall() }
                )
            }

            item {
                PermissionStatusCard(
                    permissions = uiState.permissions,
                    onOpenOverlaySettings = { PermissionUtils.openOverlaySettings(context) },
                    onOpenAccessibilitySettings = { PermissionUtils.openAccessibilitySettings(context) },
                    onToggleScreenCapture = { viewModel.requestScreenCaptureOrStop() },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }

            item {
                BatteryKeepAliveCard(
                    isUnrestricted = uiState.permissions.batteryUnrestricted,
                    onOpenBatterySettings = { PermissionUtils.openBatteryOptimizationSettings(context) }
                )
            }

            item {
                EngineSettingsCard(
                    settings = uiState.settings,
                    modelStatuses = uiState.modelStatuses,
                    cacheSize = uiState.cacheSize,
                    testingGemini = uiState.testingGemini,
                    onEngineChange = viewModel::updateEngineType,
                    onExtractionModeChange = viewModel::updateExtractionMode,
                    onSourceLanguageChange = viewModel::updateSourceLanguage,
                    onTargetLanguageChange = viewModel::updateTargetLanguage,
                    onSaveApiKey = viewModel::saveGeminiApiKey,
                    onModelChange = viewModel::updateGeminiModel,
                    onOpacityChange = viewModel::updateOverlayOpacity,
                    onDownloadModel = viewModel::downloadLanguageModel,
                    onDeleteModel = viewModel::deleteLanguageModel,
                    onTestGemini = viewModel::testGeminiConnection,
                    onClearCache = viewModel::clearTranslationCache
                )
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "提示：点击译文覆盖层空白处或按系统返回键即可立即关闭并恢复操作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
