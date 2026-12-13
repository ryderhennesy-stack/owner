package com.xrayvpn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BelleColors {
    val BackgroundTop = Color(0xFF0D1420)
    val BackgroundBottom = Color(0xFF080C13)
    val Header = Color(0xFF101A2A)
    val TabBar = Color(0xFF101824)
    val Panel = Color(0xFF151F2E)
    val PanelBorder = Color(0xFF26344A)
    val Row = Color(0xFF131C29)
    val RowBorder = Color(0xFF243248)
    val AccentTop = Color(0xFF35A7E8)
    val AccentBottom = Color(0xFF1668B8)
    val Accent = Color(0xFF2E9BE0)
    val GreenTop = Color(0xFF43C978)
    val GreenBottom = Color(0xFF1E9E52)
    val RedTop = Color(0xFFEF6A63)
    val RedBottom = Color(0xFFC03630)
    val TextPrimary = Color(0xFFF2F6FA)
    val TextSecondary = Color(0xFF8FA0B5)
    val TabInactive = Color(0xFF6C7D93)
    val ChipOk = Color(0xFF6FE0A0)
    val ChipFail = Color(0xFFFF9E97)
    val DisabledText = Color(0xFF55647A)
    val ButtonBg = Color(0xFF1B2740)
    val ButtonBorder = Color(0xFF31456B)
}

private val BelleScheme = darkColorScheme(
    primary = BelleColors.Accent,
    onPrimary = Color.White,
    primaryContainer = BelleColors.AccentBottom,
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF4A7BA6),
    onSecondary = Color.White,
    background = BelleColors.BackgroundBottom,
    onBackground = BelleColors.TextPrimary,
    surface = BelleColors.Panel,
    onSurface = BelleColors.TextPrimary,
    surfaceVariant = BelleColors.ButtonBg,
    onSurfaceVariant = BelleColors.TextSecondary,
    error = BelleColors.RedTop,
    onError = Color.White,
    outline = BelleColors.PanelBorder,
)

@Composable
fun XrayVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BelleScheme,
        content = content,
    )
}
