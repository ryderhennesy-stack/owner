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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.siberia.vpn.data.AppSettings
import app.siberia.vpn.ui.theme.AuroraColors

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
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
            title = "Ресурсы РФ напрямую",
            subtitle = "Домены и IP России не идут через туннель",
            checked = settings.routeRuDirect,
            onChecked = { onChange(settings.copy(routeRuDirect = it)) },
        )
        SettingSwitch(
            title = "Блокировать рекламу",
            checked = settings.blockAds,
            onChecked = { onChange(settings.copy(blockAds = it)) },
        )
        SettingSwitch(
            title = "Блокировать QUIC (UDP 443)",
            subtitle = "Помогает при проблемах с YouTube через DPI",
            checked = settings.blockQuic,
            onChecked = { onChange(settings.copy(blockQuic = it)) },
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
        Spacer(Modifier.height(24.dp))
        Text(
            "Ядро: sing-box · Siberia VPN 1.1.0",
            style = MaterialTheme.typography.labelSmall,
            color = AuroraColors.TextSecondary,
        )
    }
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
