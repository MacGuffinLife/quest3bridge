package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppCompatProfile
import com.example.data.AspectPreset
import com.example.data.CompatStrategy
import com.example.data.PreLaunchCleanMode
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGms
import kotlin.math.roundToInt

private val whitelistedPermOptions = listOf(
    "android.permission.CAMERA" to "相机",
    "android.permission.RECORD_AUDIO" to "麦克风",
    "MANAGE_EXTERNAL_STORAGE" to "全盘文件(appops)",
    "android.permission.READ_MEDIA_IMAGES" to "图片相册",
)

private val quickDpiPresets = listOf(0, 240, 280, 320, 360, 420)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileEditorSheet(
    item: AppWithProfile,
    adbScript: String,
    onDismiss: () -> Unit,
    onSave: (AppCompatProfile) -> Unit,
    onResetDefault: () -> Unit,
    onCleanLaunchNow: (PreLaunchCleanMode) -> Unit,
    onCopyAdbScript: (String) -> Unit,
) {
    val initial = item.profile
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedStrategy by remember(initial) { mutableStateOf(initial.strategy) }
    var selectedAspect by remember(initial) { mutableStateOf(initial.aspectPreset) }
    var selectedCleanMode by remember(initial) { mutableStateOf(initial.preLaunchCleanMode) }
    var customDpi by remember(initial) { mutableIntStateOf(initial.customDpi) }
    var enableKeepAlive by remember(initial) { mutableStateOf(initial.enableKeepAlive) }
    var forceFreeform by remember(initial) { mutableStateOf(initial.forceFreeformWindow) }
    var autoGrant by remember(initial) { mutableStateOf(initial.autoGrantPermissions) }
    var enableSessionControl by remember(initial) { mutableStateOf(initial.enableSessionControl) }
    var selectedPerms by remember(initial) { mutableStateOf(initial.permissionList.toSet()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("profile_editor_sheet"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            item(key = "sheet_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.app.label,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = item.app.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_profile_sheet_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_sheet),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // 0. Pre-Launch Recovery / Clean Mode (Dedicated Fix for Second-Launch Failures like 红果短剧)
            item(key = "sheet_clean_mode") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "启动前防闪退清理（专治二次打不开 / 仅清存储可开）",
                    style = MaterialTheme.typography.titleSmall,
                    color = AmberGms,
                )
                PreLaunchCleanMode.entries.forEach { mode ->
                    val selected = selectedCleanMode == mode
                    Surface(
                        onClick = { selectedCleanMode = mode },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clean_mode_${mode.name.lowercase()}"),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Instant One-Tap Clean Storage & Launch Action
                Button(
                    onClick = { onCleanLaunchNow(PreLaunchCleanMode.CLEAR_ALL_DATA) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clean_storage_launch_now_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberContainer,
                        contentColor = AmberGms,
                    ),
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("立即清除存储并冷启动（红果短剧等顽固 App 一键急救）")
                }
                }
            }

            // 1. Strategy Selector
            item(key = "sheet_strategy") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.profile_strategy_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                CompatStrategy.entries.forEach { strategy ->
                    val selected = selectedStrategy == strategy
                    Surface(
                        onClick = { selectedStrategy = strategy },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("strategy_option_${strategy.name.lowercase()}"),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = strategy.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strategy.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                }
            }

            // 2. Aspect Ratio Selector
            item(key = "sheet_aspect") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.profile_aspect_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AspectPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedAspect == preset,
                            onClick = { selectedAspect = preset },
                            modifier = Modifier.testTag("aspect_chip_${preset.name.lowercase()}"),
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
                }
            }

            // 3. Per-App DPI Override
            item(key = "sheet_dpi") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.profile_dpi_label),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (customDpi == 0) "跟随系统默认" else "$customDpi DPI",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    quickDpiPresets.forEach { dpi ->
                        FilterChip(
                            selected = customDpi == dpi,
                            onClick = { customDpi = dpi },
                            label = { Text(if (dpi == 0) "默认" else "$dpi") },
                        )
                    }
                }

                Slider(
                    value = if (customDpi == 0) 160f else customDpi.toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 20f).roundToInt() * 20).coerceIn(160, 480)
                        customDpi = if (snapped <= 160) 0 else snapped
                    },
                    valueRange = 160f..480f,
                    modifier = Modifier.testTag("dpi_slider"),
                )
                }
            }

            // 4. Switches
            item(key = "sheet_switches") {
                Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileSwitchRow(
                        label = stringResource(R.string.profile_keep_alive),
                        checked = enableKeepAlive,
                        onCheckedChange = { enableKeepAlive = it },
                        testTag = "switch_keep_alive",
                    )
                    ProfileSwitchRow(
                        label = stringResource(R.string.profile_freeform_mode),
                        checked = forceFreeform,
                        onCheckedChange = { forceFreeform = it },
                        testTag = "switch_freeform",
                    )
                    ProfileSwitchRow(
                        label = stringResource(R.string.profile_control_notification),
                        checked = enableSessionControl,
                        onCheckedChange = { enableSessionControl = it },
                        testTag = "switch_session_control",
                    )
                    ProfileSwitchRow(
                        label = stringResource(R.string.profile_auto_permissions),
                        checked = autoGrant,
                        onCheckedChange = { autoGrant = it },
                        testTag = "switch_auto_grant",
                    )

                    if (autoGrant) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            whitelistedPermOptions.forEach { (perm, title) ->
                                val active = perm in selectedPerms
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        selectedPerms = if (active) selectedPerms - perm else selectedPerms + perm
                                    },
                                    label = { Text(title) },
                                )
                            }
                        }
                    }
                }
                }
            }

            // 5. ADB Script Preview
            item(key = "sheet_adb_script") {
                AdbCommandCopyBox(
                    title = "对应 ADB 手动命令脚本（无 Shizuku 时亦可复制执行）",
                    command = adbScript,
                    onCopy = { onCopyAdbScript(adbScript) },
                )
            }

            // 6. Action Buttons
            item(key = "sheet_actions") {
                Column {
                    Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onResetDefault,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_reset_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.profile_reset_default))
                }

                Button(
                    onClick = {
                        onSave(
                            initial.copy(
                                strategyName = selectedStrategy.name,
                                aspectPresetName = selectedAspect.name,
                                preLaunchCleanModeName = selectedCleanMode.name,
                                customDpi = customDpi,
                                enableKeepAlive = enableKeepAlive,
                                forceFreeformWindow = forceFreeform,
                                autoGrantPermissions = autoGrant,
                                preGrantPermissions = selectedPerms.joinToString(","),
                                enableSessionControl = enableSessionControl,
                            ),
                        )
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("profile_save_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.profile_save))
                }
            }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun ProfileSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
