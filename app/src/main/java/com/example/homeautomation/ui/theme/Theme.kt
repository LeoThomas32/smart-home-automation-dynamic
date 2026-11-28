package com.example.homeautomation.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable

/**
 * Dark color scheme configuration for the application.
 */
private val Colors = darkColorScheme(
    background = Background,
    surface = Surface,
    primary = Accent,
    secondary = Accent2,
    onBackground = Text,
    onSurface = Text
)

/**
 * Main theme wrapper for the Home Automation application.
 * Applies a customized dark color scheme and standard typography.
 * 
 * @param content The composable content to apply the theme to.
 */
@Composable
fun HomeAutomationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = Colors,
        typography = Typography, // Defined in Type.kt
        content = content
    )
}
