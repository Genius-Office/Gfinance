package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = MintAccent,
    onPrimary = SlateGrey900,
    primaryContainer = DarkGreenContainer,
    onPrimaryContainer = PaleGreenContainer,
    secondary = NavyAccent,
    onSecondary = PureWhite,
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
    outline = SlateGrey600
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
    outline = SlateGrey300
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Keep intentional brand identity of green, navy, grey, white
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
