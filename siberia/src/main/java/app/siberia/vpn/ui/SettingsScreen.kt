package app.siberia.vpn.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.siberia.vpn.data.AppSettings
import app.siberia.vpn.ui.theme.AuroraColors
import com.vbrowser.vpnclient.vpn.ConnectionLog
import com.vbrowser.vpnclient.vpn.TrafficStatsStore
import com.vbrowser.vpnclient.vpn.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activity = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    var logLines by remember { mutableStateOf(emptyList<String>()) }
    var logLoaded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(18.dp))

        SettingSwitch(
            title = "Автоподключение при загрузке",
            checked = settings.autoConnect,
            onChecked = { onChange(settings.copy(autoConnect = it)) },
        )
        SettingSwitch(
            title = "Автовыбор лучшего сервера",
            subtitle = "При подключении проверяется пинг и выбирается самый быстрый сервер",
            checked = settings.autoSelectBest,
            onChecked = { onChange(settings.copy(autoSelectBest = it)) },
        )
        SettingSwitch(
            title = "Строгая маршрутизация (strict route)",
            checked = settings.strictRoute,
            onChecked = { onChange(settings.copy(strictRoute = it)) },
        )
        SettingSwitch(
            title = "IPv6 в туннеле",
            checked = settings.ipv6,
            onChecked = { onChange(settings.copy(ipv6 = it)) },
        )

        Spacer(Modifier.height(16.dp))
        var mtuText by remember(settings.mtu) { mutableStateOf(settings.mtu.toString()) }
        OutlinedTextField(
            value = mtuText,
            onValueChange = { value ->
                mtuText = value
                value.toIntOrNull()?.let { mtu ->
                    if (mtu in 1280..65535) onChange(settings.copy(mtu = mtu))
                }
            },
            label = { Text("MTU туннеля") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(20.dp))
        Text("Проверка обновлений", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            enabled = !updateBusy,
            onClick = {
                updateBusy = true
                updateMessage = null
                scope.launch {
                    val info = withContext(Dispatchers.IO) {
                        runCatching { UpdateChecker.check("2.0.0") }.getOrNull()
                    }
                    updateBusy = false
                    updateMessage = when {
                        info != null -> "Доступна новая версия: ${info.versionName}"
                        else -> "У вас последняя версия"
                    }
                }
            },
        ) {
            Text(if (updateBusy) "Проверяем…" else "Проверить обновления")
        }
        updateMessage?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = AuroraColors.TextSecondary)
        }

        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Журнал подключений", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                ConnectionLog.clear(activity)
                logLines = emptyList()
            }) {
                Text("Очистить", style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (!logLoaded) {
            TextButton(onClick = {
                logLines = ConnectionLog.recent(activity).split("\n").filter { it.isNotBlank() }
                logLoaded = true
            }) {
                Text("Показать журнал")
            }
        } else {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium),
            ) {
                Column(Modifier.padding(12.dp)) {
                    if (logLines.isEmpty()) {
                        Text("Журнал пуст", style = MaterialTheme.typography.labelSmall, color = AuroraColors.TextSecondary)
                    }
                    logLines.takeLast(30).forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.labelSmall,
                            color = AuroraColors.TextSecondary,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        val today = TrafficStatsStore.today(activity)
        Text(
            "Трафик за сегодня: ↓ ${formatBytes(today.first)} · ↑ ${formatBytes(today.second)}",
            style = MaterialTheme.typography.bodyMedium,
            color = AuroraColors.TextSecondary,
        )

        Spacer(Modifier.height(24.dp))
        Text(
            "LPVPN 2.0.0 · ядро Xray + WireGuard",
            style = MaterialTheme.typography.labelSmall,
            color = AuroraColors.TextSecondary,
        )
        Spacer(Modifier.height(12.dp))
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.2f ГБ".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.1f МБ".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "%.0f КБ".format(bytes / 1024.0)
    else -> "$bytes Б"
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = AuroraColors.TextSecondary)
            }
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
