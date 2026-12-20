package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ScientificDarkColorScheme = darkColorScheme(
    primary = OpticalCyan,
    onPrimary = OnOpticalCyan,
    primaryContainer = OpticalCyanContainer,
    onPrimaryContainer = OpticalCyan,
    secondary = LockEmerald,
    onSecondary = OnLockEmerald,
    secondaryContainer = LockEmeraldContainer,
    onSecondaryContainer = LockEmerald,
    tertiary = DriftAmber,
    onTertiary = CarbonVoid,
    tertiaryContainer = DriftAmberContainer,
    onTertiaryContainer = DriftAmber,
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = GraphiteSurface,
    onSurface = InkPrimary,
    surfaceVariant = SlateSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CarbonVoid,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = SlateSurfaceElevated,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = SlateSurfaceHigh,
    outline = HairlineBorder,
    outlineVariant = HairlineBorderSubtle,
    error = SignalCrimson,
    onError = InkPrimary,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = SignalCrimson
)

private val ScientificLightColorScheme = lightColorScheme(
    primary = LabCyan,
    onPrimary = LabSurface,
    background = LabPaper,
    onBackground = LabInk,
    surface = LabSurface,
    onSurface = LabInk,
    surfaceVariant = LabSurfaceHigh,
    onSurfaceVariant = LabInkSecondary,
    outline = LabBorder,
    error = SignalCrimson,
    onError = LabSurface
)

// Precision instrument corners — crisp and technical instead of rounded bubbles
val PhaseSyncShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp)
)

@Composable
fun PhaseSyncTheme(
    darkTheme: Boolean = true, // Pure scientific instrument defaults to obsidian carbon dark mode
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ScientificDarkColorScheme else ScientificLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PhaseSyncTypography,
        shapes = PhaseSyncShapes,
        content = content
    )
}
