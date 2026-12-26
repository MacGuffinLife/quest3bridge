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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.BridgeCommandLog
import com.example.bridge.ShizukuEngineState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLossless
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ShizukuEngineScreen(
    state: LauncherUiState,
    onRequestAuth: () -> Unit,
    onRefreshStatus: () -> Unit,
    onOpenShizuku: () -> Unit,
    onResetDpi: () -> Unit,
    onCaptureCrashLogs: () -> Unit,
    onCopyCommand: (String, String) -> Unit,
) {
    val isReady = state.shizukuState == ShizukuEngineState.READY
    val statusColor = if (isReady) EmeraldLossless else AmberGms
    val statusBg = if (isReady) EmeraldContainer else AmberContainer

    val statusHeadline = when (state.shizukuState) {
        ShizukuEngineState.READY -> "UID ${state.shizukuUid ?: 2000} 提权桥接已连接"
        ShizukuEngineState.BINDING -> "正在绑定 ShizukuUserService…"
        ShizukuEngineState.UNAUTHORIZED -> "已检测到 Shizuku，等待授权绑定"
        ShizukuEngineState.NOT_RUNNING -> "Shizuku 已安装，等待无线调试激活"
        ShizukuEngineState.NOT_INSTALLED -> "未检测到 Shizuku（当前自动走方案一兜底）"
    }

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
                    text = "Shizuku UID 2000 提权引擎",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = "免 Root 跨进程 AIDL 白名单执行，支持静默授权、自由窗口、单包 DPI 切换与 1 秒强退",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Engine Status Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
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
                            color = statusBg,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = statusHeadline,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (isReady) {
                                    "AIDL 白名单通道活跃：pm grant / appops / wm density / am start / am force-stop"
                                } else {
                                    "无损降级保护已生效：启动应用时自动改用方案一窗口边界封装"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRequestAuth,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("shizuku_authorize_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_authorize_shizuku))
                        }

                        OutlinedButton(
                            onClick = onRefreshStatus,
                            modifier = Modifier.testTag("shizuku_refresh_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("刷新")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenShizuku,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_shizuku_app_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("打开 Shizuku")
                        }

                        OutlinedButton(
                            onClick = onResetDpi,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("engine_reset_dpi_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("重置 DPI")
                        }
                    }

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
                }
            }
        }

        // Quest 3 3-Step Activation Checklist
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Quest 3 无线调试一键激活指引（约 10 秒）",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    ActivationStepRow(
                        index = "01",
                        title = "侧载 Shizuku APK 并开启开发者模式",
                        subtitle = "在 Quest 3 手机 App 中开启开发者模式，侧载 Shizuku 与 QuestBridge。",
                    )
                    ActivationStepRow(
                        index = "02",
                        title = "无线调试配对或电脑 ADB 激活",
                        subtitle = "重启头显后在系统设置打开「无线调试」完成配对，或连接电脑执行下方一行激活命令。",
                    )
                    ActivationStepRow(
                        index = "03",
                        title = "返回此处点击「请求 Shizuku 授权」",
                        subtitle = "授权后自动通过 AIDL 绑定独立 UID 2000 进程，解锁全部兼容修复能力。",
                    )

                    AdbCommandCopyBox(
                        title = "电脑端 ADB 激活 Shizuku 服务",
                        command = "adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh",
                        onCopy = {
                            onCopyCommand(
                                "Shizuku 激活命令",
                                "adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh",
                            )
                        },
                    )
                    AdbCommandCopyBox(
                        title = "紧急恢复 Quest 3 默认分辨率与 DPI",
                        command = "adb shell wm density reset && adb shell wm size reset",
                        onCopy = {
                            onCopyCommand(
                                "DPI 恢复命令",
                                "adb shell wm density reset && adb shell wm size reset",
                            )
                        },
                    )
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
                        text = "暂无执行记录。封装启动任意应用或点击「重置 DPI」后，所有白名单指令与返回值将实时显示在此控制台。",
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
private fun ActivationStepRow(index: String, title: String, subtitle: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Text(
                text = index,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
