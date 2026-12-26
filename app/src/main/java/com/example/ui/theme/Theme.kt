package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val QuestBridgeDarkColorScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = OnCyanElectric,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanElectric,
    secondary = IndigoSpatial,
    onSecondary = OnIndigoSpatial,
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = IndigoSpatial,
    tertiary = EmeraldLossless,
    onTertiary = OnCyanElectric,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldLossless,
    error = CoralDanger,
    onError = OnCyanElectric,
    errorContainer = CoralContainer,
    onErrorContainer = CoralDanger,
    background = ObsidianCanvas,
    onBackground = SlateTextPrimary,
    surface = ObsidianSurface,
    onSurface = SlateTextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateTextSecondary,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
)

private val QuestBridgeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun QuestBridgeTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = QuestBridgeDarkColorScheme,
        typography = QuestBridgeTypography,
        shapes = QuestBridgeShapes,
        content = content,
    )
}
