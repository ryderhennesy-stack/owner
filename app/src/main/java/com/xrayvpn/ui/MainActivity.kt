package com.xrayvpn.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xrayvpn.R
import com.xrayvpn.core.CoreManager
import com.xrayvpn.data.AppSettings
import com.xrayvpn.data.Subscription
import com.xrayvpn.model.Profile
import com.xrayvpn.service.VpnState
import com.xrayvpn.service.VpnStateBus
import com.xrayvpn.service.XrayVpnService
import com.xrayvpn.ui.theme.XrayVpnTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            XrayVpnTheme {
                VpnScreen()
            }
        }
        VpnLinkHolder.consume(intent?.data?.toString())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        VpnLinkHolder.consume(intent.data?.toString())
    }
}

private object VpnLinkHolder {
    @Volatile
    var pending: String? = null

    fun consume(link: String?) {
        if (link != null) pending = link
    }

    fun take(): String? {
        val link = pending
        pending = null
        return link
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(viewModel: ProfilesViewModel = viewModel()) {
    val context = LocalContext.current
    val store by viewModel.store.collectAsState()
    val delays by viewModel.delays.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    val vpnState by VpnStateBus.state.collectAsState()

    var showAddLink by remember { mutableStateOf(false) }
    var showAddSubscription by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        VpnLinkHolder.take()?.let { viewModel.addFromLink(it) }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            XrayVpnService.start(context)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val onConnect = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val prepare = VpnService.prepare(context)
        if (prepare != null) {
            vpnPermissionLauncher.launch(prepare)
        } else {
            XrayVpnService.start(context)
        }
        Unit
    }
    val onDisconnect = {
        XrayVpnService.stop(context)
        Unit
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { viewModel.pingAll() }, enabled = !busy) {
                        Icon(Icons.Filled.Speed, contentDescription = stringResource(R.string.ping_all))
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddSubscription = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add))
            }
        },
    ) { padding ->
        val selectedId = store.selectedId ?: store.profiles.firstOrNull()?.id
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusCard(vpnState, busy, onConnect, onDisconnect)

            if (store.profiles.isEmpty() && store.subscriptions.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_servers),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    if (store.subscriptions.isNotEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.subscriptions),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(store.subscriptions, key = { "sub_${it.id}" }) { subscription ->
                            SubscriptionRow(
                                subscription = subscription,
                                onRefresh = { viewModel.refreshSubscription(subscription.id) },
                                onDelete = { viewModel.removeSubscription(subscription.id) },
                            )
                        }
                    }
                    items(store.profiles, key = { it.id }) { profile ->
                        ProfileCard(
                            profile = profile,
                            selected = profile.id == selectedId,
                            delay = delays[profile.id],
                            onSelect = { viewModel.select(profile.id) },
                            onPing = { viewModel.ping(profile) },
                            onShare = {
                                val link = viewModel.shareLink(profile)
                                if (link != null) {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, link)
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }
                            },
                            onDelete = { viewModel.remove(profile.id) },
                        )
                    }
                }
            }
        }
    }

    if (showAddLink) {
        AddServerDialog(
            onDismiss = { showAddLink = false },
            onAdd = { link ->
                val added = viewModel.addFromLink(link)
                if (added) showAddLink = false
                added
            },
        )
    }

    if (showAddSubscription) {
        AddSubscriptionDialog(
            busy = busy,
            onDismiss = { showAddSubscription = false },
            onAdd = { url, name ->
                viewModel.addSubscription(url, name)
                showAddSubscription = false
            },
        )
    }

    if (showSettings) {
        SettingsDialog(
            settings = store.settings,
            onDismiss = { showSettings = false },
            onUpdate = { viewModel.updateSettings(it) },
        )
    }
}

@Composable
private fun StatusCard(
    state: VpnState,
    busy: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val label: String
            var connected = false
            var transitioning = false
            when (state) {
                is VpnState.Connected -> {
                    label = stringResource(R.string.connected_to, state.remark)
                    connected = true
                }
                VpnState.Connecting -> {
                    label = stringResource(R.string.connecting)
                    transitioning = true
                }
                VpnState.Disconnecting -> {
                    label = stringResource(R.string.disconnecting)
                    transitioning = true
                }
                is VpnState.Error -> label = stringResource(R.string.error, state.message)
                VpnState.Idle -> label = stringResource(R.string.disconnected)
            }
            val dotColor = when {
                connected -> Color(0xFF2E7D32)
                transitioning -> Color(0xFFF9A825)
                else -> MaterialTheme.colorScheme.outline
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                if (busy) {
                    Text(
                        stringResource(R.string.working),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            BoxDot(dotColor)
            FilledIconButton(
                onClick = if (connected) onDisconnect else onConnect,
                modifier = Modifier.size(72.dp),
            ) {
                if (transitioning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (connected) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if (connected) {
                            stringResource(R.string.disconnect)
                        } else {
                            stringResource(R.string.connect)
                        },
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxDot(color: Color) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(12.dp)
            .background(color, CircleShape),
    )
}

@Composable
private fun SubscriptionRow(
    subscription: Subscription,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(subscription.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    subscription.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ProfileCard(
    profile: Profile,
    selected: Boolean,
    delay: Long?,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onSelect,
        colors = if (selected) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = profile.type.take(1).uppercase(),
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                color = MaterialTheme.colorScheme.onPrimary,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    profile.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    profile.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (delay != null) {
                val (text, color) = when {
                    delay == ProfilesViewModel.PENDING -> "…" to MaterialTheme.colorScheme.onSurfaceVariant
                    delay < 0 -> stringResource(R.string.timeout) to MaterialTheme.colorScheme.error
                    else -> stringResource(R.string.ms_format, delay) to MaterialTheme.colorScheme.primary
                }
                Text(
                    text,
                    color = color,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            ProfileMenu(onPing, onShare, onDelete)
        }
    }
}

@Composable
private fun ProfileMenu(
    onPing: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ping)) },
                onClick = { expanded = false; onPing() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share)) },
                onClick = { expanded = false; onShare() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete)) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

@Composable
private fun AddServerDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Boolean,
) {
    var link by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_server)) },
        text = {
            Column {
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; error = false },
                    label = { Text(stringResource(R.string.paste_link_hint)) },
                    isError = error,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error) {
                    Text(
                        stringResource(R.string.invalid_link),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { error = !onAdd(link) }) {
                Text(stringResource(R.string.add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun AddSubscriptionDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.add_subscription)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = false },
                    label = { Text(stringResource(R.string.subscription_url_hint)) },
                    isError = error,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.subscription_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error) {
                    Text(
                        stringResource(R.string.invalid_link),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.trim().startsWith("http")) {
                        onAdd(url.trim(), name)
                    } else {
                        error = true
                    }
                },
                enabled = !busy && url.isNotBlank(),
            ) {
                Text(stringResource(R.string.import_sub))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun SettingsDialog(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
) {
    var blockAds by remember { mutableStateOf(settings.blockAds) }
    var bypassLan by remember { mutableStateOf(settings.bypassLan) }
    var ipv6 by remember { mutableStateOf(settings.ipv6) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingRow(
                    title = stringResource(R.string.block_ads),
                    subtitle = stringResource(R.string.block_ads_hint),
                    checked = blockAds,
                    onChange = { blockAds = it },
                )
                SettingRow(
                    title = stringResource(R.string.bypass_lan),
                    subtitle = stringResource(R.string.bypass_lan_hint),
                    checked = bypassLan,
                    onChange = { bypassLan = it },
                )
                SettingRow(
                    title = stringResource(R.string.ipv6),
                    subtitle = stringResource(R.string.ipv6_hint),
                    checked = ipv6,
                    onChange = { ipv6 = it },
                )
                Text(
                    stringResource(R.string.core_version, CoreManager.coreVersion()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onUpdate { it.copy(blockAds = blockAds, bypassLan = bypassLan, ipv6 = ipv6) }
                onDismiss()
            }) {
                Text(stringResource(R.string.done))
            }
        },
    )
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
