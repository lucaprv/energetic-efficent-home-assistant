package com.energeticefficiency.fortis.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BrandOrange = Color(0xFFF37F2C)
val SolarColor = Color(0xFFF5A623)
val GridColor = Color(0xFF5B6B7F)
val BatteryColor = Color(0xFF2E9E5B)
val HomeColor = Color(0xFF3A7BD5)
val BackupColor = Color(0xFF8E5BD5)

private val Light = lightColorScheme(
    primary = BrandOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0CC),
    onPrimaryContainer = Color(0xFF3A1800),
    secondary = Color(0xFF1F1F1F),
    secondaryContainer = Color(0xFFFFE0CC),
    onSecondaryContainer = Color(0xFF3A1800),
    background = Color(0xFFFAF8F6),
    surface = Color(0xFFFAF8F6),
    surfaceContainer = Color(0xFFF2EEEA),
    surfaceContainerHigh = Color(0xFFECE7E2),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF9D5C),
    onPrimary = Color(0xFF4A2000),
    primaryContainer = Color(0xFF6B3200),
    onPrimaryContainer = Color(0xFFFFE0CC),
    secondary = Color(0xFFE6E1DC),
    secondaryContainer = Color(0xFF6B3200),
    onSecondaryContainer = Color(0xFFFFE0CC),
)

@Composable
fun FortisTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}

@Suppress("unused")
private val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
