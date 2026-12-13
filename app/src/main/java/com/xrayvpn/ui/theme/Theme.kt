package com.xrayvpn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SymbianColors {
    val HeaderTop = Color(0xFF3D5F94)
    val HeaderBottom = Color(0xFF16233B)
    val BgTop = Color(0xFFEAEDF1)
    val BgBottom = Color(0xFFC3CBD4)
    val AccentTop = Color(0xFF4A8AD4)
    val AccentBottom = Color(0xFF1B4E8A)
    val Accent = Color(0xFF2D71B8)
    val GreenTop = Color(0xFF6FBF5A)
    val GreenBottom = Color(0xFF2F7D28)
    val RedTop = Color(0xFFE0665F)
    val RedBottom = Color(0xFFA32C28)
    val CardBorder = Color(0xFF97A1AC)
    val TextPrimary = Color(0xFF1A1A1A)
    val TextSecondary = Color(0xFF5A6470)
}

private val SymbianScheme = lightColorScheme(
    primary = SymbianColors.Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E6F5),
    onPrimaryContainer = Color(0xFF0D2B4E),
    secondary = Color(0xFF4A6B8A),
    onSecondary = Color.White,
    background = SymbianColors.BgBottom,
    onBackground = SymbianColors.TextPrimary,
    surface = Color.White,
    onSurface = SymbianColors.TextPrimary,
    surfaceVariant = Color(0xFFE2E7EC),
    onSurfaceVariant = SymbianColors.TextSecondary,
    error = Color(0xFFB3261E),
    onError = Color.White,
    outline = SymbianColors.CardBorder,
)

@Composable
fun XrayVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SymbianScheme,
        content = content,
    )
}
