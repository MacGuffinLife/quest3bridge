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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BuiltInCompatRules
import com.example.data.BuiltInRuleTemplate
import com.example.data.CompatStrategy
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLossless

@Composable
fun CompatProfilesScreen(
    state: LauncherUiState,
    onConfigureApp: (AppWithProfile) -> Unit,
    onResetProfile: (String, String) -> Unit,
    onLaunchApp: (AppWithProfile) -> Unit,
) {
    val installedByPkg = remember(state.allApps) {
        state.allApps.associateBy { it.app.packageName }
    }
    val matchedByRulePrefix = remember(state.allApps) {
        BuiltInCompatRules.allTemplates.associate { rule ->
            rule.packagePrefix to state.allApps.firstOrNull {
                it.app.packageName == rule.packagePrefix || it.app.packageName.startsWith("${rule.packagePrefix}.")
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("compat_profiles_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "分层混合兼容档案库",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = "按包名自动路由：风控/手游锁定无损原包通道，海外 GMS 应用提供专项桥接策略",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 4-Layer Hybrid Architecture Summary
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ArchitectureLayerCard(
                    layerTag = "方案四 · 完全独立（推荐）",
                    title = "QuestBridge 内置自研 ADB 引擎（免安装 Shizuku）",
                    detail = "直接内嵌原生 RSA-2048 ADB 协议客户端，连接本机 127.0.0.1:5555 即可独立执行清存储/清缓存/DPI/强退与崩溃抓包，彻底告别 Shizuku 无法配对与崩溃问题。",
                    accentColor = EmeraldLossless,
                    accentBg = EmeraldContainer,
                )
                ArchitectureLayerCard(
                    layerTag = "第一层 · 零依赖兜底",
                    title = "智能窗口套壳启动器（100% 无损原包）",
                    detail = "Horizon OS 2D Panel 规范 + ActivityOptions 窗口边界 + 会话控制通知栏，无需任何授权也能即装即用。",
                    accentColor = MaterialTheme.colorScheme.secondary,
                    accentBg = MaterialTheme.colorScheme.secondaryContainer,
                )
                ArchitectureLayerCard(
                    layerTag = "第二层 · 可选备选",
                    title = "外部 Shizuku UID 2000 提权兼容",
                    detail = "如果本机已运行 Shizuku，亦可作为备选通道自动无缝接管。",
                    accentColor = MaterialTheme.colorScheme.primary,
                    accentBg = MaterialTheme.colorScheme.primaryContainer,
                )
                ArchitectureLayerCard(
                    layerTag = "第三层 · 按需专项",
                    title = "GMS / microG 兼容引导通道",
                    detail = "仅针对 YouTube、Google Docs 等强依赖 GMS 的应用提供 microG Companion 或 Web 壳替代路径，严格与微信/银行/手游隔离。",
                    accentColor = AmberGms,
                    accentBg = AmberContainer,
                )
            }
        }

        // User Customized Saved Profiles
        if (state.savedProfiles.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "已保存的本地档案 (${state.savedProfiles.size})",
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            items(state.savedProfiles, key = { "saved_${it.packageName}" }) { profile ->
                val installedMatch = installedByPkg[profile.packageName]
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = profile.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            SmallSpecBadge(
                                text = profile.strategy.shortBadge,
                                bg = MaterialTheme.colorScheme.primaryContainer,
                                fg = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallSpecBadge(
                                text = profile.aspectPreset.label,
                                bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                fg = MaterialTheme.colorScheme.onSurface,
                            )
                            SmallSpecBadge(
                                text = if (profile.customDpi > 0) "${profile.customDpi} DPI" else "默认 DPI",
                                bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                                fg = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (profile.enableKeepAlive) {
                                SmallSpecBadge(
                                    text = "后台保活",
                                    bg = MaterialTheme.colorScheme.secondaryContainer,
                                    fg = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onResetProfile(profile.packageName, profile.displayName) },
                                modifier = Modifier.testTag("reset_saved_${profile.packageName}"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("重置")
                            }
                            if (installedMatch != null) {
                                OutlinedButton(
                                    onClick = { onConfigureApp(installedMatch) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("编辑")
                                }
                                Button(
                                    onClick = { onLaunchApp(installedMatch) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("启动")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Built-in Quest 3 Rulebook
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "内置 Quest 3 典型应用兼容规则库 (${BuiltInCompatRules.allTemplates.size})",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        items(BuiltInCompatRules.allTemplates, key = { it.packagePrefix }) { rule ->
            val matchedInstalled = matchedByRulePrefix[rule.packagePrefix]
            BuiltInRuleCard(
                rule = rule,
                isInstalled = matchedInstalled != null,
                onOpenAppConfig = matchedInstalled?.let { item -> { onConfigureApp(item) } },
            )
        }
    }
}

@Composable
private fun ArchitectureLayerCard(
    layerTag: String,
    title: String,
    detail: String,
    accentColor: Color,
    accentBg: Color,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallSpecBadge(text = layerTag, bg = accentBg, fg = accentColor)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BuiltInRuleCard(
    rule: BuiltInRuleTemplate,
    isInstalled: Boolean,
    onOpenAppConfig: (() -> Unit)?,
) {
    val (badgeBg, badgeFg) = when (rule.strategy) {
        CompatStrategy.STANDALONE_ENGINE -> EmeraldContainer to EmeraldLossless
        CompatStrategy.LOSSLESS_PANEL -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
        CompatStrategy.PRIVILEGED_SHIZUKU -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        CompatStrategy.GMS_MICROG_GUIDE -> AmberContainer to AmberGms
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (rule.strategy.isLossless) Icons.Rounded.Security else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = rule.categoryName,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        text = rule.packagePrefix,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isInstalled) {
                    SmallSpecBadge(
                        text = "本机已安装",
                        bg = EmeraldContainer,
                        fg = EmeraldLossless,
                    )
                }
            }

            Text(
                text = "核心痛点：${rule.painPoint}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "匹配策略：${rule.notes}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallSpecBadge(text = rule.strategy.shortBadge, bg = badgeBg, fg = badgeFg)
                    SmallSpecBadge(
                        text = rule.aspectPreset.ratioText,
                        bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                        fg = MaterialTheme.colorScheme.onSurface,
                    )
                    if (rule.customDpi > 0) {
                        SmallSpecBadge(
                            text = "${rule.customDpi} DPI",
                            bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                            fg = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (onOpenAppConfig != null) {
                    OutlinedButton(
                        onClick = onOpenAppConfig,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("微调", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
