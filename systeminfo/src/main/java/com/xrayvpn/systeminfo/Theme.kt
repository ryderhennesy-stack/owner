package com.xrayvpn.systeminfo

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SystemInfoColorScheme = darkColorScheme(
    primary = Color(0xFF3D82F6),
    onPrimary = Color.White,
    background = Color(0xFF0C0D10),
    onBackground = Color(0xFFF5F6F7),
    surface = Color(0xFF17181C),
    onSurface = Color(0xFFF5F6F7),
    surfaceVariant = Color(0xFF232529),
    onSurfaceVariant = Color(0xFF9BA1A9),
    outline = Color(0xFF24262B),
    error = Color(0xFFFF5C5C),
)

@Composable
fun SystemInfoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SystemInfoColorScheme,
        content = content,
    )
}
