package com.xrayvpn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BelleColors {
    val Background = Color(0xFF0C0D10)
    val Card = Color(0xFF17181C)
    val CardBorder = Color(0xFF24262B)
    val Row = Color(0xFF1D1F24)
    val Accent = Color(0xFF3D82F6)
    val AccentDark = Color(0xFF2F6BD8)
    val AccentSoft = Color(0x293D82F6)
    val Green = Color(0xFF4ADE80)
    val Red = Color(0xFFFF5C5C)
    val Warn = Color(0xFFFBBF24)
    val TextPrimary = Color(0xFFF5F6F7)
    val TextSecondary = Color(0xFF9BA1A9)
    val TextMuted = Color(0xFF6B7178)
    val ButtonBg = Color(0xFF232529)
    val ButtonBorder = Color(0xFF32353B)
    val TabInactive = Color(0xFF6B7178)
    val ChipOk = Color(0xFF4ADE80)
    val ChipFail = Color(0xFFFF5C5C)
    val DisabledText = Color(0xFF55595F)
}

private val FlatScheme = darkColorScheme(
    primary = BelleColors.Accent,
    onPrimary = Color.White,
    primaryContainer = BelleColors.AccentDark,
    onPrimaryContainer = Color.White,
    secondary = BelleColors.ButtonBg,
    onSecondary = BelleColors.TextPrimary,
    background = BelleColors.Background,
    onBackground = BelleColors.TextPrimary,
    surface = BelleColors.Card,
    onSurface = BelleColors.TextPrimary,
    surfaceVariant = BelleColors.ButtonBg,
    onSurfaceVariant = BelleColors.TextSecondary,
    error = BelleColors.Red,
    onError = Color.White,
    outline = BelleColors.CardBorder,
)

@Composable
fun XrayVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FlatScheme,
        content = content,
    )
}
