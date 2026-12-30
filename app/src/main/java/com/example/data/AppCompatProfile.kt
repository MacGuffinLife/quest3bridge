package com.example.data

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class CompatStrategy(
    val displayName: String,
    val shortBadge: String,
    val description: String,
    val isLossless: Boolean,
) {
    STANDALONE_ENGINE(
        displayName = "方案四 · 完全独立内置引擎（免 Shizuku）",
        shortBadge = "独立自研",
        description = "无需安装 Shizuku 等任何外部软件，由 QuestBridge 内置本地 ADB 引擎独立完成清存储/清缓存/DPI/强退，未连接时自动降级方案一",
        isLossless = true,
    ),
    LOSSLESS_PANEL(
        displayName = "方案一 · 窗口套壳无损",
        shortBadge = "套壳无损",
        description = "通过 2D Panel 窗口边界 + 会话控制栏启动，不改原包签名，零风控风险",
        isLossless = true,
    ),
    PRIVILEGED_SHIZUKU(
        displayName = "方案二 · 外部 Shizuku 提权（可选）",
        shortBadge = "Shizuku",
        description = "备选方案：通过外部 Shizuku UID 2000 执行预授权限、冷启动清理与 DPI 覆盖",
        isLossless = true,
    ),
    GMS_MICROG_GUIDE(
        displayName = "方案三 · GMS / microG 专项",
        shortBadge = "GMS 专项",
        description = "针对强依赖 GMS 的海外应用，引导搭配 microG Companion 或兼容补丁运行",
        isLossless = false,
    ),
}

enum class AspectPreset(
    val label: String,
    val ratioText: String,
    val widthDp: Int,
    val heightDp: Int,
) {
    LANDSCAPE_16_9("16:9 巨幕", "16:9", 1280, 720),
    PORTRAIT_9_16("9:16 竖屏", "9:16", 540, 960),
    TABLET_4_3("4:3 办公", "4:3", 1024, 768),
    SQUARE_1_1("1:1 方形", "1:1", 760, 760),
    FREEFORM_AUTO("自适应自由", "AUTO", 1080, 680),
}

enum class PreLaunchCleanMode(
    val label: String,
    val shortBadge: String,
    val description: String,
) {
    NONE(
        label = "常规启动",
        shortBadge = "",
        description = "保留现有进程与缓存直接拉起",
    ),
    FORCE_STOP_COLD(
        label = "强停冷启动",
        shortBadge = "冷启动",
        description = "启动前自动 am force-stop 重建任务栈，解决 Quest 3 切后台后二次打不开",
    ),
    CLEAR_CACHE_ONLY(
        label = "清缓存冷启动（保登录）",
        shortBadge = "清缓存",
        description = "启动前强停并执行 pm clear --cache-only，清理损坏的 WebView/开屏/着色器缓存，尽量保留账号",
    ),
    CLEAR_ALL_DATA(
        label = "清存储冷启动（必开）",
        shortBadge = "清存储",
        description = "启动前自动执行 pm clear 重置应用存储，专治红果短剧等仅清存储后可打开的顽固应用（需重新登录）",
    ),
}

@Immutable
@Entity(tableName = "app_compat_profiles")
data class AppCompatProfile(
    @PrimaryKey val packageName: String,
    val displayName: String,
    val strategyName: String = CompatStrategy.STANDALONE_ENGINE.name,
    val aspectPresetName: String = AspectPreset.FREEFORM_AUTO.name,
    val customDpi: Int = 0, // 0 means system default
    val enableSessionControl: Boolean = true,
    val enableKeepAlive: Boolean = false,
    val forceFreeformWindow: Boolean = true,
    val autoGrantPermissions: Boolean = false,
    val preGrantPermissions: String = "",
    val preLaunchCleanModeName: String = PreLaunchCleanMode.FORCE_STOP_COLD.name,
    val isFavorite: Boolean = false,
    val ruleTag: String = "自定义",
    val notes: String = "",
    val lastLaunchedAt: Long = 0L,
) {
    val strategy: CompatStrategy
        get() = CompatStrategy.entries.firstOrNull { it.name == strategyName }
            ?: CompatStrategy.LOSSLESS_PANEL

    val aspectPreset: AspectPreset
        get() = AspectPreset.entries.firstOrNull { it.name == aspectPresetName }
            ?: AspectPreset.FREEFORM_AUTO

    val preLaunchCleanMode: PreLaunchCleanMode
        get() = PreLaunchCleanMode.entries.firstOrNull { it.name == preLaunchCleanModeName }
            ?: PreLaunchCleanMode.FORCE_STOP_COLD

    val permissionList: List<String>
        get() = preGrantPermissions
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
