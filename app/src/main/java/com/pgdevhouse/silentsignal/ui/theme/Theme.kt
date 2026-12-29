package com.pgdevhouse.silentsignal.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SignalColors = darkColorScheme(
    primary = Color(0xFF4DE0C3),
    onPrimary = Color(0xFF092C29),
    primaryContainer = Color(0xFF174942),
    onPrimaryContainer = Color(0xFFB8F9EC),
    background = Color(0xFF0E202E),
    onBackground = Color(0xFFE7F1F6),
    surface = Color(0xFF142B3D),
    onSurface = Color(0xFFE7F1F6),
    surfaceVariant = Color(0xFF1E394C),
    onSurfaceVariant = Color(0xFFABC1CF),
    outline = Color(0xFF496275),
    secondary = Color(0xFF9CC8D1),
    secondaryContainer = Color(0xFF25485B),
    onSecondaryContainer = Color(0xFFE7F1F6)
)

@Composable
fun SilentSignalTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SignalColors, typography = Typography, content = content)
}
