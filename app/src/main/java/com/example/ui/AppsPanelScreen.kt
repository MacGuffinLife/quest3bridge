package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.ActiveSessionInfo
import com.example.data.AppIconCache
import com.example.data.CompatStrategy
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLossless

@Composable
fun AppsPanelScreen(
    state: LauncherUiState,
    gridState: LazyGridState,
    isWidePanel: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (AppFilterMode) -> Unit,
    onToggleSystemApps: () -> Unit,
    onLaunchApp: (AppWithProfile) -> Unit,
    onConfigureApp: (AppWithProfile) -> Unit,
    onToggleFavorite: (AppWithProfile) -> Unit,
    onResetDpi: () -> Unit,
    onForceStopActive: () -> Unit,
    onDismissSession: () -> Unit,
) {
    val visibleApps = remember(
        state.allApps,
        state.searchQuery,
        state.filterMode,
        state.showSystemApps,
    ) { state.filteredApps }

    if (isWidePanel) {
        // Authentic Meta Quest 3 Horizon OS App Library Split Layout
        Row(modifier = Modifier.fillMaxSize()) {
            HorizonLibrarySidebar(
                state = state,
                onFilterSelect = onFilterSelect,
                onToggleSystemApps = onToggleSystemApps,
                onResetDpi = onResetDpi,
                onForceStopActive = onForceStopActive,
                onDismissSession = onDismissSession,
            )

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(Color(0x1AFFFFFF)),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                // Spatial Search & Quick Stats Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SpatialSearchField(
                        query = state.searchQuery,
                        onQueryChange = onSearchChange,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color(0x18FFFFFF),
                        border = BorderStroke(1.dp, Color(0x22FFFFFF)),
                    ) {
                        Text(
                            text = "显示 ${visibleApps.size} / ${state.allApps.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                SpatialAppTileGrid(
                    gridState = gridState,
                    isScanning = state.isScanning,
                    visibleApps = visibleApps,
                    launchingPackage = state.launchingPackage,
                    minTileSizeDp = 210,
                    onLaunchApp = onLaunchApp,
                    onConfigureApp = onConfigureApp,
                    onToggleFavorite = onToggleFavorite,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    } else {
        // Compact Fallback with Spatial Glass Tiles
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(
                    visible = state.activeSession != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    state.activeSession?.let { session ->
                        ActiveSessionCompactBar(
                            session = session,
                            onResetDpi = onResetDpi,
                            onForceStop = onForceStopActive,
                            onDismiss = onDismissSession,
                        )
                    }
                }

                SpatialSearchField(
                    query = state.searchQuery,
                    onQueryChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val filters = listOf(
                        AppFilterMode.ALL to R.string.filter_all,
                        AppFilterMode.MATCHED to R.string.filter_matched,
                        AppFilterMode.GMS to R.string.filter_gms,
                        AppFilterMode.FAVORITES to R.string.filter_favorites,
                    )
                    items(filters.size) { idx ->
                        val (mode, labelRes) = filters[idx]
                        FilterChip(
                            selected = state.filterMode == mode,
                            onClick = { onFilterSelect(mode) },
                            modifier = Modifier.testTag("filter_chip_${mode.name.lowercase()}"),
                            label = { Text(stringResource(labelRes)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.showSystemApps,
                            onClick = onToggleSystemApps,
                            modifier = Modifier.testTag("toggle_system_apps_chip"),
                            label = { Text("系统组件") },
                        )
                    }
                }
            }

            SpatialAppTileGrid(
                gridState = gridState,
                isScanning = state.isScanning,
                visibleApps = visibleApps,
                launchingPackage = state.launchingPackage,
                minTileSizeDp = 240,
                onLaunchApp = onLaunchApp,
                onConfigureApp = onConfigureApp,
                onToggleFavorite = onToggleFavorite,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HorizonLibrarySidebar(
    state: LauncherUiState,
    onFilterSelect: (AppFilterMode) -> Unit,
    onToggleSystemApps: () -> Unit,
    onResetDpi: () -> Unit,
    onForceStopActive: () -> Unit,
    onDismissSession: () -> Unit,
) {
    val (allCount, matchedCount, gmsCount, favCount) = remember(state.allApps, state.showSystemApps) {
        var all = 0
        var matched = 0
        var gms = 0
        var fav = 0
        for (item in state.allApps) {
            if (state.showSystemApps || !item.app.isSystemApp || item.app.hasBuiltInRule || item.profile.isFavorite) {
                all++
            }
            if (item.app.hasBuiltInRule || item.isCustomized) matched++
            if (item.profile.strategy == CompatStrategy.GMS_MICROG_GUIDE) gms++
            if (item.profile.isFavorite) fav++
        }
        intArrayOf(all, matched, gms, fav)
    }

    Column(
        modifier = Modifier
            .width(196.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "未知来源 · 空间库",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
        )

        SidebarFilterTile(
            label = stringResource(R.string.filter_all),
            count = allCount,
            icon = Icons.Rounded.GridView,
            selected = state.filterMode == AppFilterMode.ALL,
            testTag = "filter_chip_all",
            onClick = { onFilterSelect(AppFilterMode.ALL) },
        )
        SidebarFilterTile(
            label = stringResource(R.string.filter_matched),
            count = matchedCount,
            icon = Icons.Rounded.Verified,
            selected = state.filterMode == AppFilterMode.MATCHED,
            testTag = "filter_chip_matched",
            onClick = { onFilterSelect(AppFilterMode.MATCHED) },
        )
        SidebarFilterTile(
            label = stringResource(R.string.filter_gms),
            count = gmsCount,
            icon = Icons.Rounded.AutoAwesome,
            selected = state.filterMode == AppFilterMode.GMS,
            testTag = "filter_chip_gms",
            onClick = { onFilterSelect(AppFilterMode.GMS) },
        )
        SidebarFilterTile(
            label = stringResource(R.string.filter_favorites),
            count = favCount,
            icon = Icons.Rounded.Star,
            selected = state.filterMode == AppFilterMode.FAVORITES,
            testTag = "filter_chip_favorites",
            onClick = { onFilterSelect(AppFilterMode.FAVORITES) },
        )

        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x1AFFFFFF)),
        )
        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "显示系统组件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(
                checked = state.showSystemApps,
                onCheckedChange = { onToggleSystemApps() },
                modifier = Modifier.testTag("toggle_system_apps_chip"),
            )
        }

        Spacer(modifier = Modifier.weight(1f, fill = true))

        val session = state.activeSession
        if (session != null) {
            ActiveSessionCompactBar(
                session = session,
                onResetDpi = onResetDpi,
                onForceStop = onForceStopActive,
                onDismiss = onDismissSession,
            )
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0x18FFFFFF),
                border = BorderStroke(1.dp, Color(0x22FFFFFF)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "1080 × 680dp 自由面板",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "不改原包签名 · 零风控",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarFilterTile(
    label: String,
    count: Int,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
        } else {
            Color.Transparent
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else Color.Transparent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SpatialSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.testTag("search_apps_input"),
        singleLine = true,
        placeholder = {
            Text(
                text = stringResource(R.string.search_apps_placeholder),
                style = MaterialTheme.typography.bodySmall,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("clear_search_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_clear_search),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color(0x260F172A),
            unfocusedContainerColor = Color(0x1F0F172A),
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color(0x26FFFFFF),
        ),
    )
}

@Composable
private fun SpatialAppTileGrid(
    gridState: LazyGridState,
    isScanning: Boolean,
    visibleApps: List<AppWithProfile>,
    launchingPackage: String?,
    minTileSizeDp: Int,
    onLaunchApp: (AppWithProfile) -> Unit,
    onConfigureApp: (AppWithProfile) -> Unit,
    onToggleFavorite: (AppWithProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = minTileSizeDp.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("apps_panel_grid"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isScanning) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "正在扫描空间应用库…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else if (visibleApps.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0x1FFFFFFF),
                    border = BorderStroke(1.dp, Color(0x26FFFFFF)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "当前分类暂无侧载应用",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "可开启左侧「显示系统组件」查看本机全部可封装应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(
                items = visibleApps,
                key = { it.app.packageName },
                contentType = { "app_tile" },
            ) { item ->
                val isThisLaunching = launchingPackage == item.app.packageName
                HorizonSpatialAppTile(
                    item = item,
                    isLaunching = isThisLaunching,
                    launchEnabled = launchingPackage == null,
                    onLaunch = { onLaunchApp(item) },
                    onConfigure = { onConfigureApp(item) },
                    onToggleFavorite = { onToggleFavorite(item) },
                )
            }
        }
    }
}

@Composable
private fun HorizonSpatialAppTile(
    item: AppWithProfile,
    isLaunching: Boolean,
    launchEnabled: Boolean,
    onLaunch: () -> Unit,
    onConfigure: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val profile = item.profile
    val (badgeBg, badgeColor) = when (profile.strategy) {
        CompatStrategy.STANDALONE_ENGINE -> EmeraldContainer to EmeraldLossless
        CompatStrategy.LOSSLESS_PANEL -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
        CompatStrategy.PRIVILEGED_SHIZUKU -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        CompatStrategy.GMS_MICROG_GUIDE -> AmberContainer to AmberGms
    }

    val borderColor = if (item.app.hasBuiltInRule || item.isCustomized) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        Color(0x28FFFFFF)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0x261E293B),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_card_${item.app.packageName}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top App Icon + Title + Favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpatialAppIcon(
                    packageName = item.app.packageName,
                    contentDescription = stringResource(R.string.cd_app_icon, item.app.label),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.app.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite_btn_${item.app.packageName}"),
                ) {
                    Icon(
                        imageVector = if (profile.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(R.string.cd_favorite_toggle),
                        tint = if (profile.isFavorite) AmberGms else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Spatial Spec Badges
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallSpecBadge(
                    text = profile.strategy.shortBadge,
                    bg = badgeBg.copy(alpha = 0.85f),
                    fg = badgeColor,
                )
                SmallSpecBadge(
                    text = profile.aspectPreset.ratioText,
                    bg = Color(0x26FFFFFF),
                    fg = MaterialTheme.colorScheme.onSurface,
                )
                if (profile.preLaunchCleanMode.shortBadge.isNotEmpty()) {
                    SmallSpecBadge(
                        text = profile.preLaunchCleanMode.shortBadge,
                        bg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        fg = MaterialTheme.colorScheme.secondary,
                    )
                } else {
                    SmallSpecBadge(
                        text = if (profile.customDpi > 0) "${profile.customDpi}dpi" else "默认",
                        bg = Color(0x1AFFFFFF),
                        fg = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Bottom Horizon Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onConfigure,
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("configure_btn_${item.app.packageName}"),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("配置", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }

                Button(
                    onClick = onLaunch,
                    enabled = launchEnabled,
                    modifier = Modifier
                        .weight(1.15f)
                        .testTag("launch_btn_${item.app.packageName}"),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    if (isLaunching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("启动中", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("启动", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveSessionCompactBar(
    session: ActiveSessionInfo,
    onResetDpi: () -> Unit,
    onForceStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_session_card"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = EmeraldLossless,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = session.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dismiss_session_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "隐藏托管条",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = onResetDpi,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("session_reset_dpi_button"),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("DPI", style = MaterialTheme.typography.labelSmall)
                }
                Button(
                    onClick = onForceStop,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("session_force_stop_button"),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralContainer,
                        contentColor = CoralDanger,
                    ),
                ) {
                    Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("强退", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun SpatialAppIcon(
    packageName: String,
    contentDescription: String,
) {
    val context = LocalContext.current
    val cached = remember(packageName) { AppIconCache.getCached(packageName) }
    val bitmap by produceState<ImageBitmap?>(initialValue = cached, key1 = packageName) {
        if (value == null) {
            value = AppIconCache.getOrLoad(context, packageName)
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0x330F172A),
        border = BorderStroke(1.dp, Color(0x2EFFFFFF)),
        modifier = Modifier.size(46.dp),
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .clip(RoundedCornerShape(11.dp)),
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Rounded.SettingsSuggest,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
fun SmallSpecBadge(
    text: String,
    bg: Color,
    fg: Color,
) {
    Surface(
        shape = CircleShape,
        color = bg,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}
