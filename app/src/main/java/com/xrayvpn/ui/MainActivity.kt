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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xrayvpn.R
import com.xrayvpn.core.CoreManager
import com.xrayvpn.data.AppSettings
import com.xrayvpn.data.Subscription
import com.xrayvpn.model.Profile
import com.xrayvpn.service.VpnState
import com.xrayvpn.service.VpnStateBus
import com.xrayvpn.service.XrayVpnService
import com.xrayvpn.ui.theme.SymbianColors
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

@Composable
fun VpnScreen(viewModel: ProfilesViewModel = viewModel()) {
    val context = LocalContext.current
    val store by viewModel.store.collectAsState()
    val delays by viewModel.delays.collectAsState()
    val speeds by viewModel.speeds.collectAsState()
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(SymbianColors.BgTop, SymbianColors.BgBottom),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Header(
                pingEnabled = !busy && store.profiles.isNotEmpty(),
                onPingAll = { viewModel.pingAll() },
                onSettings = { showSettings = true },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatusPanel(vpnState, busy, onConnect, onDisconnect)

                if (store.profiles.isEmpty() && store.subscriptions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_servers),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SymbianColors.TextSecondary,
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (store.subscriptions.isNotEmpty()) {
                            item {
                                SectionTitle(stringResource(R.string.subscriptions))
                            }
                            items(store.subscriptions, key = { "sub_${it.id}" }) { subscription ->
                                SubscriptionRow(
                                    subscription = subscription,
                                    onRefresh = { viewModel.refreshSubscription(subscription.id) },
                                    onDelete = { viewModel.removeSubscription(subscription.id) },
                                )
                            }
                        }
                        if (store.profiles.isNotEmpty()) {
                            item {
                                SectionTitle(stringResource(R.string.servers))
                            }
                            items(store.profiles, key = { it.id }) { profile ->
                                val selectedId = store.selectedId ?: store.profiles.first().id
                                ProfileRow(
                                    profile = profile,
                                    selected = profile.id == selectedId,
                                    delay = delays[profile.id],
                                    speed = speeds[profile.id],
                                    onSelect = { viewModel.select(profile.id) },
                                    onPing = { viewModel.ping(profile) },
                                    onSpeed = { viewModel.speedTest(profile) },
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

            BottomBar(
                busy = busy,
                onAddLink = { showAddLink = true },
                onAddSubscription = { showAddSubscription = true },
                onSpeedAll = { viewModel.speedAll() },
            )
        }

        SnackbarHost(
            snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp),
        )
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
private fun Header(
    pingEnabled: Boolean,
    onPingAll: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(SymbianColors.HeaderTop, SymbianColors.HeaderBottom),
                ),
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.app_name),
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = onPingAll, enabled = pingEnabled) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.ping_all),
                tint = if (pingEnabled) Color.White else Color.White.copy(alpha = 0.4f),
            )
        }
        IconButton(onClick = onSettings) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = stringResource(R.string.settings),
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        color = SymbianColors.AccentBottom,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun StatusPanel(
    state: VpnState,
    busy: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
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
        else -> SymbianColors.CardBorder
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .border(1.dp, SymbianColors.CardBorder, RoundedCornerShape(8.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = SymbianColors.TextPrimary,
            )
            if (busy) {
                Text(
                    stringResource(R.string.working),
                    style = MaterialTheme.typography.bodySmall,
                    color = SymbianColors.TextSecondary,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(dotColor, CircleShape),
        )
        ConnectButton(connected, transitioning, onConnect, onDisconnect)
    }
}

@Composable
private fun ConnectButton(
    connected: Boolean,
    transitioning: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val top = if (connected) SymbianColors.RedTop else SymbianColors.GreenTop
    val bottom = if (connected) SymbianColors.RedBottom else SymbianColors.GreenBottom
    val rim = if (connected) SymbianColors.RedBottom.copy(alpha = 0.6f) else SymbianColors.GreenBottom.copy(alpha = 0.6f)
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(2.dp, rim, CircleShape)
            .clickable(onClick = if (connected) onDisconnect else onConnect),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.45f),
                        0.45f to Color.Transparent,
                    ),
                ),
        )
        if (transitioning) {
            CircularProgressIndicator(
                modifier = Modifier.size(36.dp),
                color = Color.White,
                strokeWidth = 3.dp,
            )
        } else {
            Icon(
                imageVector = if (connected) Icons.Filled.Close else Icons.Filled.PlayArrow,
                contentDescription = if (connected) {
                    stringResource(R.string.disconnect)
                } else {
                    stringResource(R.string.connect)
                },
                tint = Color.White,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

@Composable
private fun SubscriptionRow(
    subscription: Subscription,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .border(1.dp, SymbianColors.CardBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.List,
            contentDescription = null,
            tint = SymbianColors.Accent,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                subscription.name,
                style = MaterialTheme.typography.titleSmall,
                color = SymbianColors.TextPrimary,
            )
            Text(
                subscription.url,
                style = MaterialTheme.typography.bodySmall,
                color = SymbianColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.refresh),
                tint = SymbianColors.Accent,
            )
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

@Composable
private fun ProfileRow(
    profile: Profile,
    selected: Boolean,
    delay: Long?,
    speed: Long?,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onSpeed: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val textColor = if (selected) Color.White else SymbianColors.TextPrimary
    val subTextColor = if (selected) Color.White.copy(alpha = 0.85f) else SymbianColors.TextSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (selected) {
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(SymbianColors.AccentTop, SymbianColors.AccentBottom),
                        ),
                    )
                } else {
                    Modifier.background(Color.White)
                },
            )
            .border(
                1.dp,
                if (selected) SymbianColors.AccentBottom else SymbianColors.CardBorder,
                RoundedCornerShape(6.dp),
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .border(
                    2.dp,
                    if (selected) Color.White else SymbianColors.Accent,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                profile.type.take(1).uppercase(),
                color = textColor,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                profile.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                profile.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (delay != null) {
            MetricChip(
                text = when {
                    delay == ProfilesViewModel.PENDING -> "…"
                    delay < 0 -> stringResource(R.string.timeout)
                    else -> stringResource(R.string.ms_format, delay)
                },
                color = when {
                    delay == ProfilesViewModel.PENDING -> subTextColor
                    delay < 0 -> Color(0xFFFFB3AB)
                    else -> Color(0xFFB7F0AD)
                },
            )
        }
        if (speed != null) {
            MetricChip(
                text = when {
                    speed == ProfilesViewModel.PENDING -> "…"
                    speed < 0 -> stringResource(R.string.speed_na)
                    else -> stringResource(R.string.mbps_format, formatMbps(speed))
                },
                color = if (speed == ProfilesViewModel.PENDING) subTextColor else Color(0xFFB7F0AD),
            )
        }
        ProfileMenu(selected, onPing, onSpeed, onShare, onDelete)
    }
}

private fun formatMbps(bytesPerSecond: Long): String {
    val mbps = bytesPerSecond * 8.0 / 1_000_000.0
    return if (mbps >= 100) "%.0f".format(mbps) else "%.1f".format(mbps)
}

@Composable
private fun MetricChip(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun ProfileMenu(
    selected: Boolean,
    onPing: () -> Unit,
    onSpeed: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = null,
                tint = if (selected) Color.White else SymbianColors.TextSecondary,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ping)) },
                onClick = { expanded = false; onPing() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.speed)) },
                onClick = { expanded = false; onSpeed() },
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
private fun BottomBar(
    busy: Boolean,
    onAddLink: () -> Unit,
    onAddSubscription: () -> Unit,
    onSpeedAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(SymbianColors.HeaderTop, SymbianColors.HeaderBottom),
                ),
            )
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlossButton(
            text = stringResource(R.string.add_server),
            modifier = Modifier.weight(1.2f),
            onClick = onAddLink,
        )
        GlossButton(
            text = stringResource(R.string.add_subscription),
            modifier = Modifier.weight(1.2f),
            onClick = onAddSubscription,
        )
        GlossButton(
            text = stringResource(R.string.speed),
            enabled = !busy,
            modifier = Modifier.weight(1f),
            onClick = onSpeedAll,
        )
    }
}

@Composable
private fun GlossButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val top = if (enabled) SymbianColors.AccentTop else SymbianColors.CardBorder
    val bottom = if (enabled) SymbianColors.AccentBottom else SymbianColors.TextSecondary
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(1.dp, Color.Black.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Text(
            text,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
