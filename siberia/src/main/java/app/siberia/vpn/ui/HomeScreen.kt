package app.siberia.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.siberia.engine.model.Protocol
import app.siberia.engine.model.ServerProfile
import app.siberia.vpn.bg.TrafficSpeed
import app.siberia.vpn.bg.VpnStatus
import app.siberia.vpn.ui.components.AuroraOrb
import app.siberia.vpn.ui.theme.AuroraColors

@Composable
fun HomeScreen(
    status: VpnStatus,
    message: String?,
    speed: TrafficSpeed,
    selected: ServerProfile?,
    speedTesting: Boolean,
    speedTestMbps: Double?,
    speedTestError: String?,
    onToggle: () -> Unit,
    onSpeedTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        Text(
            text = when (status) {
                VpnStatus.CONNECTED -> "Защищено"
                VpnStatus.CONNECTING -> "Подключение…"
                VpnStatus.DISCONNECTING -> "Отключение…"
                VpnStatus.DISCONNECTED -> "Не защищено"
            },
            style = MaterialTheme.typography.headlineLarge,
            color = if (status == VpnStatus.CONNECTED) AuroraColors.AuroraGreen else MaterialTheme.colorScheme.onBackground,
        )
        message?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = AuroraColors.TextSecondary,
                maxLines = 2,
            )
        }
        Spacer(Modifier.height(34.dp))
        AuroraOrb(
            active = status == VpnStatus.CONNECTED,
            connecting = status == VpnStatus.CONNECTING || status == VpnStatus.DISCONNECTING,
            onClick = onToggle,
        )
        Spacer(Modifier.height(34.dp))
        SpeedRow(speed)
        Spacer(Modifier.height(20.dp))
        OutlinedButton(
            onClick = onSpeedTest,
            enabled = status == VpnStatus.CONNECTED && !speedTesting,
        ) {
            if (speedTesting) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Замер…")
            } else {
                Text("Тест скорости")
            }
        }
        speedTestMbps?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                "%.1f Мбит/с".format(it),
                style = MaterialTheme.typography.titleMedium,
                color = AuroraColors.AuroraTeal,
            )
        }
        speedTestError?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = AuroraColors.TextSecondary,
                maxLines = 2,
            )
        }
        Spacer(Modifier.height(20.dp))
        ServerCard(selected)
    }
}

private fun formatSpeed(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1_048_576 -> "%.1f МБ/с".format(bytesPerSecond / 1_048_576.0)
    bytesPerSecond >= 1024 -> "%.0f КБ/с".format(bytesPerSecond / 1024.0)
    else -> "$bytesPerSecond Б/с"
}

@Composable
private fun SpeedRow(speed: TrafficSpeed) {
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        SpeedCell("↓", speed.downBytesPerSecond, AuroraColors.AuroraTeal)
        SpeedCell("↑", speed.upBytesPerSecond, AuroraColors.AuroraViolet)
    }
}

@Composable
private fun SpeedCell(label: String, value: Long, tint: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = tint, style = MaterialTheme.typography.titleMedium)
        Text(
            formatSpeed(value),
            style = MaterialTheme.typography.bodyMedium,
            color = AuroraColors.TextSecondary,
        )
    }
}

@Composable
private fun ServerCard(profile: ServerProfile?) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(AuroraColors.AuroraTeal.copy(alpha = 0.25f), AuroraColors.AuroraViolet.copy(alpha = 0.25f)),
                            ),
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = profile?.protocol?.name ?: "—",
                        style = MaterialTheme.typography.labelSmall,
                        color = AuroraColors.Ice,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = profile?.name ?: "Сервер не выбран",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = profile?.let { "${it.server}:${it.serverPort}" } ?: "Добавьте сервер во вкладке «Серверы»",
                style = MaterialTheme.typography.bodyMedium,
                color = AuroraColors.TextSecondary,
            )
        }
    }
}
