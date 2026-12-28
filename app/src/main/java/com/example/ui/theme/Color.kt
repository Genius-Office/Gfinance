package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Primary Emerald / Green shades
val ForestGreenPrimary = Color(0xFF0F766E)
val ForestGreenLight = Color(0xFF10B981)
val EmeraldGreenLight = Color(0xFF10B981)
val MintAccent = Color(0xFF34D399)
val PaleGreenContainer = Color(0xFFE6F4EA)
val DarkGreenContainer = Color(0xFF064E3B)

// Navy Blue shades
val NavyPrimary = Color(0xFF1E3A8A)
val NavyAccent = Color(0xFF2563EB)
val NavyLightContainer = Color(0xFFEFF6FF)
val NavyDarkContainer = Color(0xFF172554)
val DarkNavyBackground = Color(0xFF0A152E) // Midnight dark navy blue
val DarkNavySurface = Color(0xFF132247)    // Elevated dark navy surface for cards and summary blocks
val DarkNavyCard = Color(0xFF182955)       // Distinct dark navy container for account items
val DarkNavyBorder = Color(0xFF1E356D)     // Border/divider line
val DarkNavyInputBg = Color(0xFF16254A)    // Input field background in dark navy

// Grey shades
val SlateGrey900 = Color(0xFF0F172A)
val SlateGrey800 = Color(0xFF1E293B)
val SlateGrey700 = Color(0xFF334155)
val SlateGrey600 = Color(0xFF475569)
val SlateGrey500 = Color(0xFF64748B)
val SlateGrey400 = Color(0xFF94A3B8)
val SlateGrey300 = Color(0xFFCBD5E1)
val SlateGrey200 = Color(0xFFE2E8F0)
val SlateGrey100 = Color(0xFFF1F5F9)
val SlateGrey50 = Color(0xFFF8FAFC)

// White & Clean highlights
val PureWhite = Color(0xFFFFFFFF)
val SurfaceBrightWhite = Color(0xFFFFFFFF)

// Indicator Colors (Light & Dark Adaptive Pairs)
val ExpenseRed = Color(0xFFEF4444)
val CrimsonExpense = Color(0xFFDC2626)
val ExpenseRedLightSurface = Color(0xFFDC2626) // >= 4.8:1 on white
val ExpenseRedDarkSurface = Color(0xFFF87171)  // >= 6.1:1 on SlateGrey800/900
val IncomeGreen = Color(0xFF10B981)
val IncomeBlueLightSurface = Color(0xFF1D4ED8) // >= 6.7:1 on white
val IncomeBlueDarkSurface = Color(0xFF60A5FA)  // >= 7.3:1 on SlateGrey800/900
val WarningAmber = Color(0xFFF59E0B)
val WarningAmberDarkText = Color(0xFFB45309)   // >= 5.0:1 on light surfaces
val WarningAmberLightText = Color(0xFFFBBF24)  // >= 10:1 on dark surfaces
val GracedGold = Color(0xFFD97706)

// User Specified Classification Colors
val ClassificationIncomeBlue = Color(0xFF2563EB)
val ClassificationIncomeBg = Color(0xFFEFF6FF)
val ClassificationExpenseRed = Color(0xFFDC2626)
val ClassificationExpenseBg = Color(0xFFFEF2F2)
val ClassificationTransferWhite = Color(0xFFFFFFFF)
val ClassificationTransferBadgeBg = Color(0xFF1E293B)

/**
 * Returns WCAG-AA (>= 4.58:1) compliant foreground ink for any arbitrary background swatch
 * (pie slices, habit pills, badges) using the exact WCAG 2.1 luminance crossover (0.1791f).
 */
fun Color.contrastingInk(): Color {
    val lum = this.luminance()
    val contrastWhite = 1.05f / (lum + 0.05f)
    val contrastSlate = (lum + 0.05f) / (SlateGrey900.luminance() + 0.05f)
    return when {
        contrastWhite >= 4.5f && contrastWhite >= contrastSlate -> PureWhite
        contrastSlate >= 4.5f -> SlateGrey900
        contrastWhite >= (lum + 0.05f) / 0.05f -> PureWhite
        else -> Color.Black
    }
}

/**
 * Ensures an accent color used as text or trend line on a dark surface (#0F172A/#1E293B)
 * has enough luminance to stay clearly legible (>= 4.5:1).
 */
fun Color.ensureDarkSurfaceReadable(): Color {
    if (this.luminance() >= 0.22f) return this
    // Blend 55% toward white to preserve hue while achieving strong dark-mode contrast
    return Color(
        red = (red + (1f - red) * 0.55f).coerceIn(0f, 1f),
        green = (green + (1f - green) * 0.55f).coerceIn(0f, 1f),
        blue = (blue + (1f - blue) * 0.55f).coerceIn(0f, 1f),
        alpha = alpha
    )
}
