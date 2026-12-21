package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CinemaDarkColorScheme = darkColorScheme(
    primary = OpticalCyan,
    onPrimary = OnOpticalCyan,
    primaryContainer = OpticalCyanContainer,
    onPrimaryContainer = InkPrimary,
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
    onErrorContainer = InkPrimary
)

private val CinemaLightColorScheme = lightColorScheme(
    primary = LabCyan,
    onPrimary = LabSurface,
    primaryContainer = LabSurfaceHigh,
    onPrimaryContainer = LabInk,
    secondary = LockEmerald,
    onSecondary = LabSurface,
    secondaryContainer = LabSurfaceHigh,
    onSecondaryContainer = LabInk,
    tertiary = DriftAmber,
    onTertiary = LabInk,
    tertiaryContainer = LabSurfaceHigh,
    onTertiaryContainer = LabInk,
    background = LabPaper,
    onBackground = LabInk,
    surface = LabSurface,
    onSurface = LabInk,
    surfaceVariant = LabSurfaceHigh,
    onSurfaceVariant = LabInkSecondary,
    surfaceContainerLowest = LabPaper,
    surfaceContainerLow = LabSurface,
    surfaceContainer = LabSurfaceHigh,
    surfaceContainerHigh = LabSurfaceHigh,
    surfaceContainerHighest = LabBorder,
    outline = LabBorder,
    outlineVariant = LabBorder,
    error = SignalCrimson,
    onError = LabSurface,
    errorContainer = LabSurfaceHigh,
    onErrorContainer = SignalCrimson
)

// Clean matte cinema corners — restrained and tactile
val PhaseSyncShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun PhaseSyncTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CinemaDarkColorScheme else CinemaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PhaseSyncTypography,
        shapes = PhaseSyncShapes,
        content = content
    )
}
