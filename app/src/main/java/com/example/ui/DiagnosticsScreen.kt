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
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.bridge.ShizukuEngineState
import com.example.bridge.StandaloneAdbState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLossless

private data class QuestCompatIssue(
    val code: String,
    val title: String,
    val impactRate: String,
    val symptom: String,
    val affectedApps: String,
    val solutionLayer: String,
    val mitigation: String,
)

private val eightCoreIssues = listOf(
    QuestCompatIssue(
        code = "01",
        title = "GMS（Google 移动服务）缺失",
        impactRate = "~38%",
        symptom = "启动闪退（IllegalStateException）",
        affectedApps = "YouTube、Google Docs、依赖 FCM / Play Core 应用",
        solutionLayer = "第三层 · GMS 专项",
        mitigation = "自动识别 Google 包名并路由至 microG Companion 或 Web 壳替代方案，避免破坏风控软件签名。",
    ),
    QuestCompatIssue(
        code = "02",
        title = "返回键映射冲突与沉浸态死锁",
        impactRate = "~42%",
        symptom = "全屏无法退出、手柄 B 键被吞噬",
        affectedApps = "国产 3D 手游、全屏播放器、强制沉浸式 App",
        solutionLayer = "第一层 + 第二层",
        mitigation = "启动时挂载持久化会话控制通知，支持一键返回 QuestBridge 或通过 Shizuku 1 秒 am force-stop 强退。",
    ),
    QuestCompatIssue(
        code = "03",
        title = "不可缩放窗口与 VirtualDisplay 分配失败",
        impactRate = "~27%",
        symptom = "无法打开、黑屏退回桌面",
        affectedApps = "锁定竖屏或 resizeableActivity=false 的老旧 APK",
        solutionLayer = "第一层 + 第二层",
        mitigation = "优先通过 Shizuku 下发 --windowingMode 5 强制自由窗口，降级时通过 ActivityOptions.setLaunchBounds 约束边界。",
    ),
    QuestCompatIssue(
        code = "04",
        title = "系统权限设置页被裁剪或静默拒绝",
        impactRate = "~31%",
        symptom = "ActivityNotFoundException / 卡死",
        affectedApps = "WPS、网盘、本地播放器、企业 OA",
        solutionLayer = "第二层 · Shizuku",
        mitigation = "启动前白名单化执行 pm grant 与 appops set MANAGE_EXTERNAL_STORAGE allow 静默预授权。",
    ),
    QuestCompatIssue(
        code = "05",
        title = "空间面板 DPI 错配与射线触控偏移",
        impactRate = "~55%",
        symptom = "字体极大/极小、瀑布流裁切",
        affectedApps = "微信、小红书、哔哩哔哩、电商资讯 App",
        solutionLayer = "第二层 · 单包 DPI",
        mitigation = "按 AppCompatProfile 自动注入单包专属 wm density（如 280/320），退出或回到启动器一键 wm density reset。",
    ),
    QuestCompatIssue(
        code = "06",
        title = "失焦触发激进内存查杀（LMKD）",
        impactRate = "~46%",
        symptom = "切换 20 秒即断连、重载崩溃",
        affectedApps = "微信、QQ、在线文档、音乐/下载工具",
        solutionLayer = "第二层 · 待机桶保活",
        mitigation = "启动前自动执行 am set-standby-bucket <pkg> active 提升前台活跃等级，显著降低失焦冻结概率。",
    ),
    QuestCompatIssue(
        code = "07",
        title = "缺失手机硬件传感器 / 电话模块",
        impactRate = "~19%",
        symptom = "启动闪退（空指针）",
        affectedApps = "传统金融组件、导航地图、读取基带/GPS 老 SDK",
        solutionLayer = "档案库标注",
        mitigation = "针对强风控软件严禁 Hook 以防封号，档案库明确标注无损策略并建议搭配网页版降级使用。",
    ),
    QuestCompatIssue(
        code = "08",
        title = "内置 WebView 滞后与缺少 Widevine L1",
        impactRate = "~24%",
        symptom = "页面白屏 / 版权流媒体报错",
        affectedApps = "小程序容器、企业 H5 审批、高清流媒体",
        solutionLayer = "降级路由",
        mitigation = "办公 OA 与流媒体档案内置 Web 壳降级提示与 16:9 巨幕模式配置。",
    ),
)

@Composable
fun DiagnosticsScreen(
    state: LauncherUiState,
    onRefreshEnvironment: () -> Unit,
    onOpenEngineTab: () -> Unit,
    onCopyCommand: (String, String) -> Unit,
) {
    val env = state.environment

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("diagnostics_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Horizon OS 兼容诊断中心",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = "实时检测当前设备运行环境与 Quest 3 八大兼容问题缓解矩阵",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = onRefreshEnvironment,
                    modifier = Modifier.testTag("diagnostics_refresh_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("重测")
                }
            }
        }

        // Device Telemetry Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "本机环境指纹",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    if (env != null) {
                        TelemetryRow(
                            "QuestBridge 版本",
                            "v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_LABEL})",
                            highlightOk = true,
                        )
                        TelemetryRow("本应用包名", BuildConfig.APPLICATION_ID)
                        TelemetryRow("设备型号", "${env.manufacturer} ${env.model}")
                        TelemetryRow(
                            "系统形态",
                            if (env.isQuestDevice) "Meta Quest Horizon OS" else "标准 Android（兼容预览模式）",
                        )
                        TelemetryRow("Android 版本", "Android ${env.androidVersion} (API ${env.apiLevel})")
                        TelemetryRow("当前分辨率 / DPI", "${env.screenWidthPx}×${env.screenHeightPx} · ${env.currentDensityDpi} dpi")
                        TelemetryRow(
                            "GMS 框架",
                            if (env.hasGmsInstalled) "已检测到 GMS" else "缺失 GMS（需按需走 microG 通道）",
                            highlightOk = env.hasGmsInstalled,
                        )
                        TelemetryRow(
                            "microG Companion",
                            if (env.isMicroGInstalled) "已安装" else "未安装（仅海外 GMS 应用需要）",
                            highlightOk = env.isMicroGInstalled,
                        )
                        TelemetryRow(
                            "内置独立引擎（方案四）",
                            when (state.standaloneStatus.state) {
                                StandaloneAdbState.CONNECTED -> "已直连 ${state.standaloneStatus.host}:${state.standaloneStatus.port}（保活中）"
                                StandaloneAdbState.RECONNECTING -> "后台断线自动重连中…"
                                StandaloneAdbState.AWAITING_AUTHORIZATION -> "等待 Quest 弹窗点允许"
                                StandaloneAdbState.CONNECTING -> "正在握手连接…"
                                StandaloneAdbState.FAILED -> "未连通（需开启 5555 端口）"
                                StandaloneAdbState.DISCONNECTED -> "未连接（点击引擎页一键直连）"
                            },
                            highlightOk = state.standaloneStatus.state == StandaloneAdbState.CONNECTED,
                        )
                        TelemetryRow(
                            "外置 Shizuku（可选）",
                            when (state.shizukuState) {
                                ShizukuEngineState.READY -> "UID ${state.shizukuUid ?: 2000} 已就绪"
                                ShizukuEngineState.UNAUTHORIZED -> "待授权"
                                ShizukuEngineState.NOT_RUNNING -> "未启动"
                                else -> "未安装（已被方案四替代）"
                            },
                            highlightOk = state.shizukuState == ShizukuEngineState.READY,
                        )
                    }

                    Button(
                        onClick = onOpenEngineTab,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("前往独立内置引擎管理")
                    }
                }
            }
        }

        // Quick ADB Deployment Reference
        item {
            AdbCommandCopyBox(
                title = "Quest 3 ADB 快速侧载部署命令",
                command = "adb install -r app-debug.apk",
                onCopy = { onCopyCommand("ADB 部署命令", "adb install -r app-debug.apk") },
            )
        }

        // Eight Core Issues Matrix
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Meta Quest 3 八大核心兼容问题与策略映射",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        items(eightCoreIssues, key = { it.code }) { issue ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            SmallSpecBadge(
                                text = "#${issue.code}",
                                bg = MaterialTheme.colorScheme.primaryContainer,
                                fg = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = issue.title,
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        SmallSpecBadge(
                            text = "影响 ${issue.impactRate}",
                            bg = AmberContainer,
                            fg = AmberGms,
                        )
                    }

                    Text(
                        text = "典型症状：${issue.symptom} · 常见应用：${issue.affectedApps}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SmallSpecBadge(
                            text = issue.solutionLayer,
                            bg = EmeraldContainer,
                            fg = EmeraldLossless,
                        )
                    }
                    Text(
                        text = issue.mitigation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(
    label: String,
    value: String,
    highlightOk: Boolean? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = when (highlightOk) {
                true -> EmeraldLossless
                false -> AmberGms
                null -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}
