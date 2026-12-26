package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemePreference(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light Mode"),
    DARK("Dark Mode")
}

@Immutable
data class FinanceSemanticColors(
    val isDark: Boolean,
    val income: Color,
    val incomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val positive: Color,
    val positiveContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val transfer: Color,
    val transferContainer: Color,
    val heroCardContainer: Color,
    val heroCardBorder: Color,
    val cardBorder: Color,
    val subtleText: Color
)

private val LightFinanceColors = FinanceSemanticColors(
    isDark = false,
    income = IncomeBlueLightSurface,
    incomeContainer = NavyLightContainer,
    expense = ExpenseRedLightSurface,
    expenseContainer = ClassificationExpenseBg,
    positive = ForestGreenPrimary,
    positiveContainer = PaleGreenContainer,
    warning = WarningAmberDarkText,
    onWarning = PureWhite,
    warningContainer = Color(0xFFFEF3C7),
    transfer = SlateGrey800,
    transferContainer = SlateGrey100,
    heroCardContainer = DarkNavySurface,
    heroCardBorder = DarkNavyBorder,
    cardBorder = SlateGrey200,
    subtleText = SlateGrey600
)

private val DarkFinanceColors = FinanceSemanticColors(
    isDark = true,
    income = IncomeBlueDarkSurface,
    incomeContainer = Color(0xFF1E3A8A).copy(alpha = 0.28f),
    expense = ExpenseRedDarkSurface,
    expenseContainer = Color(0xFF7F1D1D).copy(alpha = 0.32f),
    positive = MintAccent,
    positiveContainer = DarkGreenContainer,
    warning = WarningAmberLightText,
    onWarning = SlateGrey900,
    warningContainer = Color(0xFF78350F).copy(alpha = 0.35f),
    transfer = SlateGrey200,
    transferContainer = SlateGrey700,
    heroCardContainer = DarkNavySurface,
    heroCardBorder = DarkNavyBorder,
    cardBorder = SlateGrey700,
    subtleText = SlateGrey300
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }
val LocalAnimationsEnabled = staticCompositionLocalOf { true }

private val DarkColorScheme = darkColorScheme(
    primary = MintAccent,
    onPrimary = SlateGrey900,
    primaryContainer = DarkGreenContainer,
    onPrimaryContainer = PaleGreenContainer,
    secondary = IncomeBlueDarkSurface,
    onSecondary = SlateGrey900,
    secondaryContainer = NavyDarkContainer,
    onSecondaryContainer = NavyLightContainer,
    tertiary = SlateGrey300,
    onTertiary = SlateGrey900,
    background = SlateGrey900,
    onBackground = SlateGrey100,
    surface = SlateGrey800,
    onSurface = PureWhite,
    surfaceVariant = SlateGrey700,
    onSurfaceVariant = SlateGrey200,
    surfaceContainerLowest = Color(0xFF0A1120),
    surfaceContainerLow = Color(0xFF131D31),
    surfaceContainer = SlateGrey800,
    surfaceContainerHigh = Color(0xFF243247),
    surfaceContainerHighest = SlateGrey700,
    outline = SlateGrey500,
    outlineVariant = SlateGrey700,
    error = ExpenseRedDarkSurface,
    onError = SlateGrey900,
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    inverseSurface = SlateGrey100,
    inverseOnSurface = SlateGrey900
)

private val LightColorScheme = lightColorScheme(
    primary = ForestGreenPrimary,
    onPrimary = PureWhite,
    primaryContainer = PaleGreenContainer,
    onPrimaryContainer = DarkGreenContainer,
    secondary = NavyPrimary,
    onSecondary = PureWhite,
    secondaryContainer = NavyLightContainer,
    onSecondaryContainer = NavyDarkContainer,
    tertiary = SlateGrey600,
    onTertiary = PureWhite,
    background = SlateGrey50,
    onBackground = SlateGrey900,
    surface = PureWhite,
    onSurface = SlateGrey900,
    surfaceVariant = SlateGrey100,
    onSurfaceVariant = SlateGrey700,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SlateGrey50,
    surfaceContainer = SlateGrey100,
    surfaceContainerHigh = Color(0xFFE9EEF5),
    surfaceContainerHighest = SlateGrey200,
    outline = SlateGrey400,
    outlineVariant = SlateGrey200,
    error = CrimsonExpense,
    onError = PureWhite,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    inverseSurface = SlateGrey900,
    inverseOnSurface = SlateGrey50
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    animationsEnabled: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val financeColors = if (darkTheme) DarkFinanceColors else LightFinanceColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalFinanceColors provides financeColors,
        LocalAnimationsEnabled provides animationsEnabled
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
