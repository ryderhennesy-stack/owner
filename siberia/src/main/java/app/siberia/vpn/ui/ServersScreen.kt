package app.siberia.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.siberia.engine.model.ServerProfile
import app.siberia.vpn.data.SubscriptionSource
import app.siberia.vpn.ui.theme.AuroraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DelayGood = AuroraColors.AuroraGreen
private val DelayMid = Color(0xFFFACC15)
private val DelayBad = Color(0xFFF87171)

@Composable
fun ServersScreen(
    profiles: List<ServerProfile>,
    selectedId: String?,
    onSelect: (ServerProfile) -> Unit,
    onDelete: (ServerProfile) -> Unit,
    onImportText: (String) -> Int,
    onImportSubscription: (String) -> Int,
    delays: Map<String, Int?>,
    checking: Boolean,
    onCheckAll: () -> Unit,
    onPickBest: () -> Unit,
    subscriptions: List<SubscriptionSource>,
    onRefreshSub: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onCheckAll,
                        enabled = !checking && profiles.isNotEmpty(),
                    ) {
                        Text(if (checking) "Проверка…" else "Проверить все")
                    }
                    OutlinedButton(
                        onClick = onPickBest,
                        enabled = profiles.size > 1,
                    ) {
                        Text("Лучший")
                    }
                }
            }
            if (profiles.isEmpty()) {
                item {
                    Text(
                        "Нет серверов. Добавьте ссылку (vless://, hysteria2://, tuic://, ss://, trojan://, vmess://, wg://, ssh://) или подписку.",
                        color = AuroraColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(profiles, key = { it.id }) { profile ->
                ServerRow(
                    profile = profile,
                    selected = profile.id == selectedId,
                    delayMs = delays[profile.id],
                    onClick = { onSelect(profile) },
                    onDelete = { onDelete(profile) },
                )
            }
            if (subscriptions.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Подписки",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(subscriptions, key = { it.url }) { source ->
                    SubscriptionCard(source = source, onRefresh = { onRefreshSub(source.url) })
                }
            }
            item { Spacer(Modifier.height(88.dp)) }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OutlinedButton(
                onClick = { showSubDialog = true },
            ) {
                Text("Подписка")
            }
            Spacer(Modifier.height(8.dp))
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = AuroraColors.AuroraTeal,
                contentColor = AuroraColors.Night,
            ) {
                Text("Добавить")
            }
        }
    }

    if (showAddDialog) {
        ImportDialog(
            title = "Вставьте ссылку или список ссылок",
            onDismiss = { showAddDialog = false },
            onImport = {
                val imported = onImportText(it)
                showAddDialog = false
                imported
            },
        )
    }

    if (showSubDialog) {
        ImportDialog(
            title = "URL подписки",
            singleLine = true,
            onDismiss = { showSubDialog = false },
            onImport = {
                val imported = onImportSubscription(it)
                showSubDialog = false
                imported
            },
        )
    }
}

@Composable
private fun ServerRow(
    profile: ServerProfile,
    selected: Boolean,
    delayMs: Int?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (selected) {
                    Modifier.border(1.5.dp, Brush.horizontalGradient(listOf(AuroraColors.AuroraTeal, AuroraColors.AuroraViolet)), RoundedCornerShape(18.dp))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (selected) AuroraColors.AuroraGreen else AuroraColors.Outline),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(profile.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            Text(
                "${profile.protocol.name} · ${profile.server}:${profile.serverPort}",
                style = MaterialTheme.typography.labelSmall,
                color = AuroraColors.TextSecondary,
            )
        }
        TextButton(onClick = onDelete) {
            Text("Удалить", color = AuroraColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
        DelayBadge(delayMs)
    }
}

@Composable
private fun DelayBadge(delayMs: Int?) {
    val (label, color) = when {
        delayMs == null -> "—" to AuroraColors.Outline
        delayMs < 150 -> "${delayMs}мс" to DelayGood
        delayMs < 400 -> "${delayMs}мс" to DelayMid
        else -> "${delayMs}мс" to DelayBad
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun SubscriptionCard(source: SubscriptionSource, onRefresh: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(source.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        expireText(source),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (source.expired) DelayBad else AuroraColors.TextSecondary,
                    )
                }
                TextButton(onClick = onRefresh) {
                    Text("Обновить", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (source.totalKnown) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { source.usedRatio.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = if (source.usedRatio > 0.9) DelayBad else AuroraColors.AuroraTeal,
                    trackColor = AuroraColors.Outline,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${formatBytes(source.usedBytes)} из ${formatBytes(source.totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AuroraColors.TextSecondary,
                )
            }
        }
    }
}

private fun expireText(source: SubscriptionSource): String {
    val seconds = source.expireTimestampSeconds ?: return "Срок не ограничен"
    if (seconds <= 0) return "Срок не ограничен"
    val format = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    val days = (seconds * 1000 - System.currentTimeMillis()) / 86_400_000
    val datePart = "до ${format.format(Date(seconds * 1000))}"
    return when {
        days < 0 -> "$datePart · истекла"
        days == 0L -> "$datePart · истекает сегодня"
        else -> "$datePart · осталось $days дн."
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.1f ГБ".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.0f МБ".format(bytes / 1_048_576.0)
    else -> "$bytes Б"
}

@Composable
private fun ImportDialog(
    title: String,
    singleLine: Boolean = false,
    onDismiss: () -> Unit,
    onImport: (String) -> Int,
) {
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = if (singleLine) 1 else 4,
                    singleLine = singleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && text.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { onImport(text.trim()) }
                        }
                        busy = false
                        val imported = result.getOrNull()
                        if (imported == null) {
                            error = result.exceptionOrNull()?.message ?: "Ошибка импорта"
                        } else if (imported == 0) {
                            error = "Ничего не распознано"
                        } else {
                            onDismiss()
                        }
                    }
                },
            ) {
                Text(if (busy) "…" else "Импортировать")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
