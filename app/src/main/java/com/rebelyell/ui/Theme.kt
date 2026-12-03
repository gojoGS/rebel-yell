package com.rebelyell.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val RebelColors = darkColorScheme(
    primary = Color(0xFFFFB020),
    onPrimary = Color(0xFF2A1A00),
    primaryContainer = Color(0xFF4A3200),
    onPrimaryContainer = Color(0xFFFFE0A3),
    secondary = Color(0xFFFF5A4E),
    onSecondary = Color(0xFF2A0503),
    background = Color(0xFF0E0E12),
    onBackground = Color(0xFFF4F1EA),
    surface = Color(0xFF17171D),
    onSurface = Color(0xFFF4F1EA),
    surfaceVariant = Color(0xFF22222B),
    onSurfaceVariant = Color(0xFFB8B4AC),
    outline = Color(0xFF3A3A46),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0503),
)

@Composable
fun RebelYellTheme(content: @Composable () -> Unit) {
    // The brand is intentionally dark-first; the bubble and setup screen are
    // designed against this palette.
    MaterialTheme(
        colorScheme = RebelColors,
        typography = Typography(),
        content = content,
    )
}
