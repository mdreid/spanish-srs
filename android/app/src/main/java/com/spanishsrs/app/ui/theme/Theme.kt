package com.spanishsrs.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7CC4FA),
    onPrimary = Color(0xFF0A1926),
    primaryContainer = Color(0xFF173A54),
    onPrimaryContainer = Color(0xFFD6EEFF),
    secondary = Color(0xFF81E6D9),
    onSecondary = Color(0xFF062420),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFECEFF4),
    surface = Color(0xFF171A21),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF222733),
    onSurfaceVariant = Color(0xFFA9B2C3),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0606)
)

@Composable
fun SpanishSrsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
