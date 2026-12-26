package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// True iOS Dark / Apple TV+ OLED Palette
val StreamXDarkBg = Color(0xFF000000)             // systemBackground (dark)
val StreamXDarkBgSecondary = Color(0xFF0A0A0C)    // elevated dark canvas
val StreamXSurface = Color(0xFF1C1C1E)            // secondarySystemGroupedBackground
val StreamXSurfaceVariant = Color(0xFF2C2C2E)     // tertiarySystemGroupedBackground
val StreamXSurfaceElevated = Color(0xFF3A3A3C)    // quaternary fill
val StreamXBorder = Color(0x28FFFFFF)             // subtle specular rim
val IosSeparator = Color(0xFF38383A)              // opaqueSeparator (dark)
val IosSeparatorHairline = Color(0x4D545458)      // hairline divider

// iOS System Accents
val IosBlue = Color(0xFF0A84FF)
val IosIndigo = Color(0xFF5E5CE6)
val IosTeal = Color(0xFF64D2FF)
val IosOrange = Color(0xFFFF9F0A)
val IosMint = Color(0xFF63E6E2)

// Warm Gold / Amber Accents (Ratings & Hero highlights)
val StreamXAmber = Color(0xFFFF9F0A)
val StreamXAmberStart = Color(0xFFFFB340)
val StreamXAmberEnd = Color(0xFFFF8C00)
val StreamXAmberGlow = Color(0x33FF9F0A)
val StreamXAmberGradient = Brush.horizontalGradient(listOf(Color(0xFFFFB340), Color(0xFFFF9500)))

// Secondary Accents (mapped cleanly to iOS System colors)
val StreamXCyan = Color(0xFF0A84FF)               // iOS System Blue tint
val StreamXCyanGlow = Color(0x330A84FF)
val StreamXPurple = Color(0xFFBF5AF2)             // iOS Purple
val StreamXPink = Color(0xFFFF375F)               // iOS Pink
val StreamXGreen = Color(0xFF30D158)              // iOS Green
val StreamXRed = Color(0xFFFF453A)                // iOS Red

// Liquid Glass & Translucent Surfaces
val StreamXGlassSurface = Color(0x24FFFFFF)
val StreamXGlassFill = Color(0xBF1C1C1E)
val StreamXGlassBorder = Color(0x30FFFFFF)
val StreamXNavGlass = Color(0xCC161618)
val StreamXNavActivePill = Color(0x2EFFFFFF)
val IosGlassBorderBrush = Brush.verticalGradient(
    listOf(
        Color(0x52FFFFFF),
        Color(0x14FFFFFF),
        Color(0x22FFFFFF)
    )
)

// iOS Label Hierarchy
val StreamXTextPrimary = Color(0xFFFFFFFF)        // label
val StreamXTextSecondary = Color(0x99EBEBF5)      // secondaryLabel (60%)
val StreamXTextMuted = Color(0x66EBEBF5)          // tertiaryLabel (40%)
val StreamXCardGradientStart = Color(0x00000000)
val StreamXCardGradientEnd = Color(0xF5000000)
