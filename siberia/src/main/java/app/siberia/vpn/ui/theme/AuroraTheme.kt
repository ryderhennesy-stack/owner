package app.siberia.vpn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AuroraColors {
    val Night = Color(0xFF060A13)
    val Surface = Color(0xFF0C1424)
    val SurfaceHigh = Color(0xFF121D33)
    val Outline = Color(0xFF22314F)
    val Ice = Color(0xFF9CC5FF)
    val AuroraGreen = Color(0xFF4ADE80)
    val AuroraTeal = Color(0xFF2DD4BF)
    val AuroraViolet = Color(0xFF8B5CF6)
    val TextPrimary = Color(0xFFEAF1FF)
    val TextSecondary = Color(0xFF8CA3C7)
}

private val SiberiaColorScheme = darkColorScheme(
    primary = AuroraColors.AuroraTeal,
    secondary = AuroraColors.AuroraViolet,
    tertiary = AuroraColors.AuroraGreen,
    background = AuroraColors.Night,
    surface = AuroraColors.Surface,
    surfaceVariant = AuroraColors.SurfaceHigh,
    outline = AuroraColors.Outline,
    onPrimary = AuroraColors.Night,
    onBackground = AuroraColors.TextPrimary,
    onSurface = AuroraColors.TextPrimary,
    onSurfaceVariant = AuroraColors.TextSecondary,
)

private val SiberiaTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Light,
        fontSize = 34.sp,
        letterSpacing = 1.5.sp,
    ),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    bodyMedium = TextStyle(fontSize = 15.sp),
    labelSmall = TextStyle(fontSize = 11.sp, letterSpacing = 0.8.sp),
)

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SiberiaColorScheme,
        typography = SiberiaTypography,
        content = content,
    )
}
