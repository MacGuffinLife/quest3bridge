package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class CompatStrategy(
    val displayName: String,
    val shortBadge: String,
    val description: String,
    val isLossless: Boolean,
) {
    LOSSLESS_PANEL(
        displayName = "方案一 · 窗口套壳无损",
        shortBadge = "套壳无损",
        description = "通过 2D Panel 窗口边界 + 会话控制栏启动，不改原包签名，零风控风险",
        isLossless = true,
    ),
    PRIVILEGED_SHIZUKU(
        displayName = "方案二 · Shizuku 提权无损",
        shortBadge = "UID2000 无损",
        description = "通过 Shizuku UID 2000 预授权限、自由窗口、单包 DPI 覆盖与待机桶保活，未激活自动降级方案一",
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

@Entity(tableName = "app_compat_profiles")
data class AppCompatProfile(
    @PrimaryKey val packageName: String,
    val displayName: String,
    val strategyName: String = CompatStrategy.PRIVILEGED_SHIZUKU.name,
    val aspectPresetName: String = AspectPreset.FREEFORM_AUTO.name,
    val customDpi: Int = 0, // 0 means system default
    val enableSessionControl: Boolean = true,
    val enableKeepAlive: Boolean = false,
    val forceFreeformWindow: Boolean = true,
    val autoGrantPermissions: Boolean = false,
    val preGrantPermissions: String = "",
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

    val permissionList: List<String>
        get() = preGrantPermissions
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
