package com.musacmyk.konverta.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Violet700 = Color(0xFF3C3489)
val Violet600 = Color(0xFF534AB7)
val Violet500 = Color(0xFF6A62C9)
val Violet400 = Color(0xFF7F77DD)
val Teal500 = Color(0xFF1D9E75)

private val Light = lightColorScheme(
    primary = Violet600,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E3FA),
    onPrimaryContainer = Violet700,
    secondary = Teal500,
    onSecondary = Color.White,
    tertiary = Violet400,
    background = Color(0xFFF8F7FD),
    surface = Color(0xFFF8F7FD),
    surfaceVariant = Color(0xFFECEAF6),
    error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB9B3F5),
    onPrimary = Color(0xFF241D6B),
    primaryContainer = Violet700,
    onPrimaryContainer = Color(0xFFE6E3FA),
    secondary = Color(0xFF5FD3A8),
    onSecondary = Color(0xFF00382A),
    tertiary = Violet400,
    background = Color(0xFF14131C),
    surface = Color(0xFF14131C),
    surfaceVariant = Color(0xFF26243A),
    error = Color(0xFFF2B8B5),
)

@Composable
fun KonvertaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
