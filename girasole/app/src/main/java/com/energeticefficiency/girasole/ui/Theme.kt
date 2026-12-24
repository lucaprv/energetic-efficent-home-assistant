package com.energeticefficiency.girasole.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SunColor = Color(0xFFE89B00)
val HouseColor = Color(0xFF2F78C4)
val AccuColor = Color(0xFF2B9A66)
val PylonColor = Color(0xFFC2503F)

private val Light = lightColorScheme(
    primary = Color(0xFF0F5F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBE7),
    onPrimaryContainer = Color(0xFF00302E),
    secondaryContainer = Color(0xFFFFE7AE),
    onSecondaryContainer = Color(0xFF3D2A00),
    background = Color(0xFFF4F8F7),
    surface = Color(0xFFF4F8F7),
    surfaceContainer = Color(0xFFE8F0EE),
    surfaceContainerLow = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FD3CB),
    onPrimary = Color(0xFF003735),
    primaryContainer = Color(0xFF0B4A47),
    onPrimaryContainer = Color(0xFFCDEBE7),
    secondaryContainer = Color(0xFF5A4200),
    onSecondaryContainer = Color(0xFFFFE7AE),
    background = Color(0xFF0D1716),
    surface = Color(0xFF0D1716),
    surfaceContainer = Color(0xFF172422),
    surfaceContainerLow = Color(0xFF13201E),
)

@Composable
fun GirasoleTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
