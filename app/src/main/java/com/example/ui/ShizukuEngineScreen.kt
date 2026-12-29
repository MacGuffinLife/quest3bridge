package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.BridgeCommandLog
import com.example.bridge.ShizukuEngineState
import com.example.bridge.StandaloneAdbState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLossless
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ShizukuEngineScreen(
    state: LauncherUiState,
    onConnectStandalone: (String, Int) -> Unit,
    onDisconnectStandalone: () -> Unit,
    onRequestAuth: () -> Unit,
    onRefreshStatus: () -> Unit,
    onOpenShizuku: () -> Unit,
    onResetDpi: () -> Unit,
    onCaptureCrashLogs: () -> Unit,
    onCopyCommand: (String, String) -> Unit,
) {
    val standalone = state.standaloneStatus
    val isStandaloneConnected = standalone.state == StandaloneAdbState.CONNECTED
    val isStandaloneBusy = standalone.state == StandaloneAdbState.CONNECTING ||
        standalone.state == StandaloneAdbState.RECONNECTING ||
        standalone.state == StandaloneAdbState.AWAITING_AUTHORIZATION

    var hostInput by remember(standalone.host) { mutableStateOf(standalone.host) }
    var portInput by remember(standalone.port) { mutableStateOf(standalone.port.toString()) }

    val standaloneAccent = when (standalone.state) {
        StandaloneAdbState.CONNECTED -> EmeraldLossless
        StandaloneAdbState.FAILED -> CoralDanger
        else -> MaterialTheme.colorScheme.primary
    }
    val standaloneBg = when (standalone.state) {
        StandaloneAdbState.CONNECTED -> EmeraldContainer
        StandaloneAdbState.FAILED -> CoralContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    val isShizukuReady = state.shizukuState == ShizukuEngineState.READY
    val shizukuColor = if (isShizukuReady) EmeraldLossless else AmberGms

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("shizuku_engine_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "方案四 · 完全独立内置引擎（免 Shizuku）",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = "无需安装或配对 Shizuku，由 QuestBridge 自身内置 ADB 引擎直连本机，直接完成清存储、清缓存、DPI 与强退",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // PRIMARY CARD: Built-in Standalone Engine (Zero External Software)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.5.dp, standaloneAccent.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("standalone_engine_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = standaloneBg,
                            modifier = Modifier.size(48.dp),
                        ) {
                            if (isStandaloneBusy) {
                                CircularProgressIndicator(
                                    color = standaloneAccent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.padding(12.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = if (isStandaloneConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = standaloneAccent,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (standalone.state) {
                                    StandaloneAdbState.CONNECTED -> "内置独立引擎已就绪（UID 2000 · 心跳保活中）"
                                    StandaloneAdbState.CONNECTING -> "正在直连本机 ADB 端口…"
                                    StandaloneAdbState.RECONNECTING -> "检测到后台断线，正在自动秒连…"
                                    StandaloneAdbState.AWAITING_AUTHORIZATION -> "等待 Quest 3 弹窗点击「始终允许」…"
                                    StandaloneAdbState.FAILED -> "本地端口未开启或连接失败"
                                    StandaloneAdbState.DISCONNECTED -> "独立引擎待连接（推荐，可卸载 Shizuku）"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = standalone.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (standalone.autoReconnectEnabled || !standalone.lastDisconnectReason.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (standalone.autoReconnectEnabled) {
                                        SmallSpecBadge(
                                            text = if (standalone.reconnectCount > 0) {
                                                "断线自动秒连 · 已恢复 ${standalone.reconnectCount} 次"
                                            } else {
                                                "20s 心跳保活 + 断线自动秒连"
                                            },
                                            bg = EmeraldContainer,
                                            fg = EmeraldLossless,
                                        )
                                    }
                                    if (!standalone.lastDisconnectReason.isNullOrBlank()) {
                                        SmallSpecBadge(
                                            text = "上次中断：${standalone.lastDisconnectReason}",
                                            bg = AmberContainer,
                                            fg = AmberGms,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Host & Port Config Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text("本机地址") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { portInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("端口") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        )
                    }

                    // Primary Connect / Disconnect + Quick Tools
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isStandaloneConnected) {
                            Button(
                                onClick = onDisconnectStandalone,
                                modifier = Modifier
                                    .weight(1.2f)
                                    .testTag("standalone_disconnect_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CoralContainer,
                                    contentColor = CoralDanger,
                                ),
                            ) {
                                Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("断开独立引擎")
                            }
                        } else {
                            Button(
                                onClick = {
                                    val port = portInput.toIntOrNull() ?: 5555
                                    onConnectStandalone(hostInput, port)
                                },
                                enabled = !isStandaloneBusy,
                                modifier = Modifier
                                    .weight(1.2f)
                                    .testTag("standalone_connect_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isStandaloneBusy) "连接中…" else "一键直连内置引擎")
                            }
                        }

                        OutlinedButton(
                            onClick = onResetDpi,
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("engine_reset_dpi_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("重置 DPI")
                        }
                    }

                    // 1-Tap Crash Log Catcher
                    OutlinedButton(
                        onClick = onCaptureCrashLogs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("capture_crash_logs_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("捕获最近闪退日志（定位红果短剧等二次打不开原因）")
                    }

                    val crashDump = state.lastCrashDump
                    if (!crashDump.isNullOrBlank()) {
                        AdbCommandCopyBox(
                            title = "最近一次系统崩溃缓冲区日志（点击右侧复制）",
                            command = crashDump.take(1200),
                            onCopy = { onCopyCommand("闪退日志", crashDump) },
                        )
                    }

                    // Simple 2-step guide for opening 5555 without Shizuku
                    AdbCommandCopyBox(
                        title = "首次开启 5555 端口（插线跑一次或 SideQuest 点 Enable Wireless ADB，然后即可拔线完全独立运行）",
                        command = "adb -d tcpip 5555",
                        onCopy = { onCopyCommand("开启独立引擎端口", "adb -d tcpip 5555") },
                    )
                }
            }
        }

        // SECONDARY CARD: Optional Legacy Shizuku Bridge
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = shizukuColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "备选通道：外部 Shizuku（可不装）",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        SmallSpecBadge(
                            text = if (isShizukuReady) "UID ${state.shizukuUid ?: 2000}" else "未启用",
                            bg = if (isShizukuReady) EmeraldContainer else AmberContainer,
                            fg = shizukuColor,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRequestAuth,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("shizuku_authorize_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("授权 Shizuku")
                        }
                        OutlinedButton(
                            onClick = onOpenShizuku,
                            modifier = Modifier.testTag("open_shizuku_app_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        OutlinedButton(
                            onClick = onRefreshStatus,
                            modifier = Modifier.testTag("shizuku_refresh_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Live Telemetry Log Console
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "白名单执行遥测日志 (${state.commandLogs.size})",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        if (state.commandLogs.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "暂无执行记录。点击上方「一键直连内置引擎」或封装启动任意应用后，所有指令与返回结果将实时显示在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.commandLogs, key = { it.id }) { log ->
                CommandLogRow(log = log)
            }
        }
    }
}

@Composable
fun AdbCommandCopyBox(
    title: String,
    command: String,
    onCopy: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = command,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag("copy_cmd_${title.hashCode()}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy_adb),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CommandLogRow(log: BridgeCommandLog) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (log.isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (log.isSuccess) EmeraldLossless else CoralDanger,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "[${log.timestamp}] $ ${log.command}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = log.result,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
