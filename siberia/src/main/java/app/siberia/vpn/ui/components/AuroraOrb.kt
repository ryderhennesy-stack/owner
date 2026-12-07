package app.siberia.vpn.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.siberia.vpn.ui.theme.AuroraColors
import kotlin.math.sin

@Composable
fun AuroraOrb(
    active: Boolean,
    connecting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 216.dp,
) {
    val transition = rememberInfiniteTransition(label = "orb")
    val breath by transition.animateFloat(
        label = "breath",
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Reverse),
    )
    val spin by transition.animateFloat(
        label = "spin",
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (connecting) 1400 else 5200, easing = LinearEasing)),
    )

    val alpha = if (active) 1f else if (connecting) 0.8f else 0.45f
    val glowAlpha = (0.35f + 0.25f * sin(breath * Math.PI).toFloat()) * alpha

    Box(
        modifier = modifier.size(size).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = this.size.minDimension / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AuroraColors.AuroraViolet.copy(alpha = 0.22f * alpha),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            rotate(degrees = spin, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to AuroraColors.AuroraTeal.copy(alpha = glowAlpha),
                        0.25f to AuroraColors.AuroraGreen.copy(alpha = glowAlpha * 0.6f),
                        0.5f to AuroraColors.AuroraViolet.copy(alpha = glowAlpha),
                        0.75f to AuroraColors.Ice.copy(alpha = glowAlpha * 0.5f),
                        1f to AuroraColors.AuroraTeal.copy(alpha = glowAlpha),
                    ),
                    radius = radius * 0.86f,
                    center = center,
                    style = Stroke(width = 10f),
                )
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (active) {
                        listOf(AuroraColors.AuroraGreen.copy(alpha = 0.9f), AuroraColors.AuroraTeal.copy(alpha = 0.65f))
                    } else if (connecting) {
                        listOf(AuroraColors.AuroraViolet.copy(alpha = 0.8f), AuroraColors.AuroraTeal.copy(alpha = 0.5f))
                    } else {
                        listOf(AuroraColors.SurfaceHigh, AuroraColors.Surface)
                    },
                    center = center,
                    radius = radius * 0.72f,
                ),
                radius = radius * 0.72f,
                center = center,
            )

            drawCircle(
                color = AuroraColors.Ice.copy(alpha = 0.25f * alpha),
                radius = radius * (0.58f + 0.02f * sin(breath * Math.PI * 2).toFloat()),
                center = center,
                style = Stroke(width = 2f),
            )
        }
    }
}
