package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.bridge.ActiveSessionInfo
import com.example.bridge.ShizukuEngineState
import com.example.bridge.StandaloneAdbState
import com.example.bridge.StandaloneEngineStatus
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLossless
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class SpatialDockItem(
    val destination: LauncherDestination,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val spatialDockItems = listOf(
    SpatialDockItem(
        destination = LauncherDestination.APPS,
        labelRes = R.string.nav_apps,
        selectedIcon = Icons.Rounded.Apps,
        unselectedIcon = Icons.Outlined.Apps,
        testTag = "nav_apps",
    ),
    SpatialDockItem(
        destination = LauncherDestination.PROFILES,
        labelRes = R.string.nav_profiles,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_profiles",
    ),
    SpatialDockItem(
        destination = LauncherDestination.ENGINE,
        labelRes = R.string.nav_engine,
        selectedIcon = Icons.Rounded.Terminal,
        unselectedIcon = Icons.Outlined.Terminal,
        testTag = "nav_engine",
    ),
    SpatialDockItem(
        destination = LauncherDestination.DIAGNOSTICS,
        labelRes = R.string.nav_diagnostics,
        selectedIcon = Icons.Rounded.HealthAndSafety,
        unselectedIcon = Icons.Outlined.HealthAndSafety,
        testTag = "nav_diagnostics",
    ),
)

@Composable
fun QuestBridgeApp(viewModel: LauncherViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var isExpandedCinemaPanel by remember { mutableStateOf(true) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.notifyMessage("已开启会话守护通知，封装启动后可随时一键返回或强退")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = uiState.destination != LauncherDestination.APPS) {
        viewModel.selectDestination(LauncherDestination.APPS)
    }

    val copyToClipboard: (String, String) -> Unit = remember(context) {
        { label, text ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
            viewModel.notifyMessage("已复制 $label 到剪贴板")
        }
    }

    val launchWithNotificationCheck: (AppWithProfile) -> Unit = remember(context, viewModel) {
        { item ->
            if (item.profile.enableSessionControl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            viewModel.launchWrapped(item)
        }
    }

    val envPreviewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_horizon_home_env_1798263627666)
    } else {
        null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Meta Quest 3 Horizon Home Spatial Environment Backdrop
        AsyncImage(
            model = R.drawable.img_horizon_home_env_1798263627666,
            contentDescription = null,
            placeholder = envPreviewPainter,
            error = envPreviewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x99040812),
                            Color(0x66060C18),
                            Color(0xB3040812),
                        ),
                    ),
                ),
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = Color(0xF0152036),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(16.dp),
                    )
                }
            },
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                val isWideViewport = maxWidth >= 600.dp
                val horizontalMargin by animateDpAsState(
                    targetValue = when {
                        !isWideViewport -> 10.dp
                        isExpandedCinemaPanel -> 18.dp
                        else -> 72.dp
                    },
                    animationSpec = tween(260),
                    label = "panel_margin",
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalMargin),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(modifier = Modifier.height(6.dp))

                    // Floating Meta Quest 3 Horizon OS 2D Spatial Glass Window
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = 1120.dp),
                        shape = RoundedCornerShape(26.dp),
                        color = Color(0xD80D1422),
                        border = BorderStroke(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x4DFFFFFF),
                                    Color(0x1A7DD3FC),
                                    Color(0x14FFFFFF),
                                ),
                            ),
                        ),
                        shadowElevation = 18.dp,
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Horizon OS Panel Top Header Strip
                            HorizonWindowHeader(
                                destination = uiState.destination,
                                standaloneStatus = uiState.standaloneStatus,
                                shizukuState = uiState.shizukuState,
                                shizukuUid = uiState.shizukuUid,
                                appCount = uiState.allApps.size,
                                isWide = isWideViewport,
                                onOpenEngine = { viewModel.selectDestination(LauncherDestination.ENGINE) },
                                onResetDpi = viewModel::resetDisplayDpi,
                                onRefresh = viewModel::scanInstalledApps,
                            )

                            // Thin Luminous Glass Hairline
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color(0x1FFFFFFF)),
                            )

                            // Main Spatial Content Body
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Crossfade(
                                    targetState = uiState.destination,
                                    animationSpec = tween(200),
                                    label = "horizon_panel_content",
                                ) { dest ->
                                    when (dest) {
                                        LauncherDestination.APPS -> AppsPanelScreen(
                                            state = uiState,
                                            isWidePanel = isWideViewport,
                                            onSearchChange = viewModel::updateSearchQuery,
                                            onFilterSelect = viewModel::selectFilter,
                                            onToggleSystemApps = viewModel::toggleShowSystemApps,
                                            onLaunchApp = launchWithNotificationCheck,
                                            onConfigureApp = viewModel::openProfileEditor,
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onResetDpi = viewModel::resetDisplayDpi,
                                            onForceStopActive = viewModel::forceStopActiveSession,
                                            onDismissSession = viewModel::dismissActiveSession,
                                        )

                                        LauncherDestination.PROFILES -> CompatProfilesScreen(
                                            state = uiState,
                                            onConfigureApp = viewModel::openProfileEditor,
                                            onResetProfile = viewModel::resetProfile,
                                            onLaunchApp = launchWithNotificationCheck,
                                        )

                                        LauncherDestination.ENGINE -> ShizukuEngineScreen(
                                            state = uiState,
                                            onConnectStandalone = viewModel::connectStandaloneEngine,
                                            onDisconnectStandalone = viewModel::disconnectStandaloneEngine,
                                            onRequestAuth = viewModel::requestShizukuAuthorization,
                                            onRefreshStatus = viewModel::refreshEnvironment,
                                            onOpenShizuku = viewModel::openShizukuApp,
                                            onResetDpi = viewModel::resetDisplayDpi,
                                            onCaptureCrashLogs = viewModel::captureCrashLogs,
                                            onCopyCommand = copyToClipboard,
                                        )

                                        LauncherDestination.DIAGNOSTICS -> DiagnosticsScreen(
                                            state = uiState,
                                            onRefreshEnvironment = viewModel::refreshEnvironment,
                                            onOpenEngineTab = { viewModel.selectDestination(LauncherDestination.ENGINE) },
                                            onCopyCommand = copyToClipboard,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Meta Quest 3 Iconic Window Grab Pill + Corner Resize Arcs
                    HorizonWindowGrabBar(
                        isExpanded = isExpandedCinemaPanel,
                        onToggleScale = { isExpandedCinemaPanel = !isExpandedCinemaPanel },
                    )

                    // Meta Quest 3 Universal Floating Pill Dock
                    HorizonUniversalDock(
                        current = uiState.destination,
                        activeSession = uiState.activeSession,
                        isWide = isWideViewport,
                        onSelect = viewModel::selectDestination,
                        onResetDpi = viewModel::resetDisplayDpi,
                        onForceStopActive = viewModel::forceStopActiveSession,
                    )
                }
            }
        }
    }

    val editingTarget = uiState.editingTarget
    if (editingTarget != null) {
        ProfileEditorSheet(
            item = editingTarget,
            adbScript = viewModel.buildAdbScriptFor(editingTarget),
            onDismiss = viewModel::closeProfileEditor,
            onSave = viewModel::saveProfile,
            onResetDefault = {
                viewModel.resetProfile(editingTarget.app.packageName, editingTarget.app.label)
            },
            onCleanLaunchNow = { mode ->
                viewModel.launchWithCleanOverride(editingTarget, mode)
            },
            onCopyAdbScript = { script -> copyToClipboard("ADB 启动脚本", script) },
        )
    }
}

@Composable
private fun HorizonWindowHeader(
    destination: LauncherDestination,
    standaloneStatus: StandaloneEngineStatus,
    shizukuState: ShizukuEngineState,
    shizukuUid: Int?,
    appCount: Int,
    isWide: Boolean,
    onOpenEngine: () -> Unit,
    onResetDpi: () -> Unit,
    onRefresh: () -> Unit,
) {
    val isStandaloneReady = standaloneStatus.state == StandaloneAdbState.CONNECTED
    val isShizukuReady = shizukuState == ShizukuEngineState.READY
    val isReady = isStandaloneReady || isShizukuReady
    val statusColor = if (isReady) EmeraldLossless else AmberGms
    val statusBg = if (isReady) EmeraldContainer else AmberContainer
    val statusLabel = when {
        isStandaloneReady -> "独立引擎就绪"
        standaloneStatus.state == StandaloneAdbState.RECONNECTING -> "自动重连中…"
        standaloneStatus.state == StandaloneAdbState.AWAITING_AUTHORIZATION -> "等待弹窗允许"
        isShizukuReady -> "Shizuku UID ${shizukuUid ?: 2000}"
        else -> "点击连接独立引擎"
    }

    val panelTitle = when (destination) {
        LauncherDestination.APPS -> "应用库 · $appCount"
        LauncherDestination.PROFILES -> "兼容档案库"
        LauncherDestination.ENGINE -> "独立内置引擎"
        LauncherDestination.DIAGNOSTICS -> "Horizon OS 诊断"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            ) {
                Text(
                    text = "QB",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "QuestBridge",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.testTag("app_version_badge"),
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} · ${BuildConfig.BUILD_LABEL}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1,
                        )
                    }
                    if (isWide) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0x1FFFFFFF),
                        ) {
                            Text(
                                text = "HORIZON 2D PANEL · $panelTitle",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                onClick = onOpenEngine,
                shape = CircleShape,
                color = statusBg.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                modifier = Modifier.testTag("hero_engine_status_pill"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
            }

            IconButton(
                onClick = onResetDpi,
                modifier = Modifier.testTag("hero_reset_dpi_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = stringResource(R.string.action_reset_dpi),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }

            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("hero_refresh_apps_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.action_refresh_engine),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun HorizonWindowGrabBar(
    isExpanded: Boolean,
    onToggleScale: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 1120.dp)
            .padding(top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left Quest 3 Corner Resize Arc
        Canvas(modifier = Modifier.size(22.dp)) {
            drawArc(
                color = Color(0x66FFFFFF),
                startAngle = 90f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(4f, -size.height * 0.45f),
                size = Size(size.width * 1.15f, size.height * 1.15f),
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        // Center Translucent White Spatial Window Grab Pill
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(onClick = onToggleScale)
                .testTag("horizon_window_grab_bar")
                .padding(horizontal = 24.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(if (isExpanded) 86.dp else 60.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color(0x99FFFFFF)),
            )
        }

        // Right Quest 3 Corner Resize Arc
        Canvas(modifier = Modifier.size(22.dp)) {
            drawArc(
                color = Color(0x66FFFFFF),
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(-size.width * 0.25f, -size.height * 0.45f),
                size = Size(size.width * 1.15f, size.height * 1.15f),
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun HorizonUniversalDock(
    current: LauncherDestination,
    activeSession: ActiveSessionInfo?,
    isWide: Boolean,
    onSelect: (LauncherDestination) -> Unit,
    onResetDpi: () -> Unit,
    onForceStopActive: () -> Unit,
) {
    val context = LocalContext.current
    var clockText by remember { mutableStateOf(formatCurrentTime()) }
    val batteryLevel = remember(context) { readBatteryPercentage(context) }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatCurrentTime()
            delay(30_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xE6101829),
            border = BorderStroke(1.dp, Color(0x33FFFFFF)),
            shadowElevation = 20.dp,
            modifier = Modifier.testTag("horizon_universal_dock"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Quest 3 Universal Menu Left Status Cluster (Time + Wi-Fi + Battery)
                if (isWide) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0x1AFFFFFF),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = clockText,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Icon(
                                imageVector = Icons.Rounded.BatteryStd,
                                contentDescription = null,
                                tint = EmeraldLossless,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "$batteryLevel%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(26.dp)
                            .background(Color(0x26FFFFFF)),
                    )
                }

                // Spatial Dock Destination Orbs
                spatialDockItems.forEach { item ->
                    val selected = current == item.destination
                    Surface(
                        onClick = { onSelect(item.destination) },
                        shape = CircleShape,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color(0x14FFFFFF)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        ),
                        modifier = Modifier.testTag(item.testTag),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(
                                horizontal = if (isWide && selected) 14.dp else 12.dp,
                                vertical = 10.dp,
                            ),
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = stringResource(item.labelRes),
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                            if (isWide && selected) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(item.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(Color(0x26FFFFFF)),
                )

                // Quick Recovery Orb (DPI Reset or Force-Stop Active Session)
                if (activeSession != null) {
                    Surface(
                        onClick = onForceStopActive,
                        shape = CircleShape,
                        color = CoralContainer,
                        border = BorderStroke(1.dp, CoralDanger.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("dock_force_stop_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StopCircle,
                                contentDescription = stringResource(R.string.action_force_stop),
                                tint = CoralDanger,
                                modifier = Modifier.size(20.dp),
                            )
                            if (isWide) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "强退 ${activeSession.displayName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CoralDanger,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    IconButton(
                        onClick = onResetDpi,
                        modifier = Modifier.testTag("dock_reset_dpi_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.action_reset_dpi),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatCurrentTime(): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}

private fun readBatteryPercentage(context: Context): Int {
    val batteryStatus = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull() ?: return 100
    val level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    return if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
}
