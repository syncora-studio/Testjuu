package com.syncora.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

private val CinemaDarkColorScheme = darkColorScheme(
    primary = PrimaryIvory,
    onPrimary = OnPrimaryIvory,
    primaryContainer = PrimaryIvoryContainer,
    onPrimaryContainer = InkPrimary,
    secondary = LockEmerald,
    onSecondary = OnLockEmerald,
    secondaryContainer = LockEmeraldContainer,
    onSecondaryContainer = LockEmerald,
    tertiary = OpticalCyan,
    onTertiary = OnOpticalCyan,
    tertiaryContainer = OpticalCyanContainer,
    onTertiaryContainer = InkPrimary,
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
    primary = LabInk,
    onPrimary = LabSurface,
    primaryContainer = LabSurfaceHigh,
    onPrimaryContainer = LabInk,
    secondary = LabLink,
    onSecondary = LabSurface,
    secondaryContainer = LabSurfaceHigh,
    onSecondaryContainer = LabInk,
    tertiary = LabCyan,
    onTertiary = LabSurface,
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

// Smooth cinema corners
val PhaseSyncShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PhaseSyncTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isArabic = configuration.locales.get(0)?.language == "ar"
    val typography = remember(isArabic) { buildSyncoraTypography(isArabic) }
    val colorScheme = if (darkTheme) CinemaDarkColorScheme else CinemaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = PhaseSyncShapes,
        content = content
    )
}
