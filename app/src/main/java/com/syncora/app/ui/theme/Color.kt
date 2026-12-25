package com.syncora.app.ui.theme

import androidx.compose.ui.graphics.Color

// Syncora Warm Cinema Velvet Palette (OLED-safe charcoal + warm coral accent)
// Designed for low-light watch rooms without harsh pure-white glare or flat gray monotony.
val CarbonVoid = Color(0xFF0C0D10)
val ObsidianBg = Color(0xFF121316)          // Anti-smear OLED charcoal for scrolling UI
val GraphiteSurface = Color(0xFF1B1E24)     // Level 1 matte card/panel surface
val SlateSurfaceElevated = Color(0xFF242832)// Level 2 elevated surface
val SlateSurfaceHigh = Color(0xFF2F3440)    // Active/selected surface
val HairlineBorder = Color(0x1FFFFFFF)      // Crisp 12% subtle outline
val HairlineBorderSubtle = Color(0x14FFFFFF)// Calm 8% hairline divider

// Primary Warm Cinema Coral (desaturated ~20% for night-time comfort, >6.3:1 contrast on #140B09)
val OpticalCyan = Color(0xFFF26B4E)
val OpticalCyanDim = Color(0xFFF58268)
val OpticalCyanContainer = Color(0xFF38201B)
val OnOpticalCyan = Color(0xFF140B09)

// Unified Brand Tokens (kept aliases for existing callers)
val SyncoraAqua = Color(0xFFF26B4E)
val SyncoraLavender = Color(0xFFF7A08A)
val SyncoraOrchid = Color(0xFFB0B5C0)

// Secondary Calm Emerald (strictly synced / speaking / live)
val LockEmerald = Color(0xFF34D399)
val LockEmeraldContainer = Color(0xFF142921)
val OnLockEmerald = Color(0xFF0B1F17)

// Warning Warm Amber (drift / adjusting / ducking)
val DriftAmber = Color(0xFFF5B841)
val DriftAmberContainer = Color(0xFF2E2412)

// Destructive / Live Record Soft Crimson
val SignalCrimson = Color(0xFFEF5A5A)
val SignalCrimsonContainer = Color(0xFF32181A)

// Warm Off-White Inks (reduces halation on dark surfaces vs stark #FFFFFF)
val InkPrimary = Color(0xFFF2EFEA)
val InkSecondary = Color(0xFFB0B5C0)
val InkMuted = Color(0xFF858B98)
val InkDisabled = Color(0xFF565C68)

// Clean Warm Light Mode option (crisp linen-stone instead of muddy gray)
val LabPaper = Color(0xFFF7F5F2)
val LabSurface = Color(0xFFFFFFFF)
val LabSurfaceHigh = Color(0xFFEEECE7)
val LabBorder = Color(0xFFDAD6CE)
val LabCyan = Color(0xFFD95338)
val LabLink = Color(0xFF15805D)
val LabInk = Color(0xFF1A1715)
val LabInkSecondary = Color(0xFF5C5752)

// Translucent Glass tokens (reserved strictly for floating chrome & sheets)
val GlassDarkSurface = Color(0xD91D2027)
val GlassDarkElevated = Color(0xE6262A34)
val GlassLightSurface = Color(0xEBFFFFFF)
val GlassLightElevated = Color(0xF2F7F5F2)
val GlassSpecularTop = Color(0x28FFFFFF)
val GlassSpecularBottom = Color(0x0AFFFFFF)
val DiscordGreen = Color(0xFF34D399)
val DiscordGreenGlow = Color(0xFF6EE7B7)
