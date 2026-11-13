package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StreamXColorScheme = darkColorScheme(
    primary = StreamXAmber,
    onPrimary = Color.Black,
    primaryContainer = StreamXSurfaceElevated,
    onPrimaryContainer = StreamXAmber,
    secondary = StreamXCyan,
    onSecondary = StreamXDarkBg,
    secondaryContainer = StreamXSurfaceVariant,
    onSecondaryContainer = StreamXCyan,
    tertiary = StreamXPurple,
    onTertiary = StreamXDarkBg,
    background = StreamXDarkBg,
    onBackground = StreamXTextPrimary,
    surface = StreamXSurface,
    onSurface = StreamXTextPrimary,
    surfaceVariant = StreamXSurfaceVariant,
    onSurfaceVariant = StreamXTextSecondary,
    outline = StreamXBorder,
    error = StreamXRed,
    onError = StreamXDarkBg
)

@Composable
fun StreamXTheme(
    content: @Composable () -> Unit
) {
    // StreamX is designed as a deep dark cinema experience matching the reference UI
    MaterialTheme(
        colorScheme = StreamXColorScheme,
        typography = Typography,
        content = content
    )
}

// Backward compatibility alias
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    StreamXTheme(content = content)
}
