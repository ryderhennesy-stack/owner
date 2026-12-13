package com.xrayvpn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BelleColors {
    val Background = Color(0xFF0F0F0F)
    val Header = Color(0xFF0A0A0A)
    val TabBar = Color(0xFF161616)
    val Panel = Color(0xFF1E1E1E)
    val PanelBorder = Color(0xFF3A3A3A)
    val Row = Color(0xFF191919)
    val RowBorder = Color(0xFF2E2E2E)
    val AccentTop = Color(0xFF2B8BD6)
    val AccentBottom = Color(0xFF1465A8)
    val Accent = Color(0xFF2489D8)
    val GreenTop = Color(0xFF5FBE5F)
    val GreenBottom = Color(0xFF2E7D32)
    val RedTop = Color(0xFFE0665F)
    val RedBottom = Color(0xFFA32C28)
    val TextPrimary = Color(0xFFFAFAFA)
    val TextSecondary = Color(0xFF9E9E9E)
    val TabInactive = Color(0xFF8A8A8A)
    val ChipOk = Color(0xFF8FE07F)
    val ChipFail = Color(0xFFFFB3AB)
    val DisabledText = Color(0xFF666666)
    val ButtonBg = Color(0xFF262626)
    val ButtonBorder = Color(0xFF454545)
}

private val BelleScheme = darkColorScheme(
    primary = BelleColors.Accent,
    onPrimary = Color.White,
    primaryContainer = BelleColors.AccentBottom,
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF4A7BA6),
    onSecondary = Color.White,
    background = BelleColors.Background,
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
