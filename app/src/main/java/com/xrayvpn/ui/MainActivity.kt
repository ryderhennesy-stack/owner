package com.xrayvpn.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xrayvpn.R
import com.xrayvpn.core.CoreManager
import com.xrayvpn.data.AppSettings
import com.xrayvpn.data.Subscription
import com.xrayvpn.model.Profile
import com.xrayvpn.service.VpnState
import com.xrayvpn.service.VpnStateBus
import com.xrayvpn.service.XrayVpnService
import com.xrayvpn.ui.theme.BelleColors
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

    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddLink by remember { mutableStateOf(false) }
    var showAddSubscription by remember { mutableStateOf(false) }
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

    fun startVpnFlow() {
        val prepare = VpnService.prepare(context)
        if (prepare != null) {
            vpnPermissionLauncher.launch(prepare)
        } else {
            XrayVpnService.start(context)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { startVpnFlow() }

    val onConnect = {
        val notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        if (notificationGranted) {
            startVpnFlow()
        } else {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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
                    listOf(BelleColors.BackgroundTop, BelleColors.BackgroundBottom),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            BelleHeader(
                pingEnabled = !busy && store.profiles.isNotEmpty(),
                onPingAll = { viewModel.pingAll() },
            )

            BelleTabs(selectedTab) { selectedTab = it }

            when (selectedTab) {
                0 -> HomeTab(
                    vpnState = vpnState,
                    busy = busy,
                    store = store,
                    delays = delays,
                    speeds = speeds,
                    onConnect = onConnect,
                    onDisconnect = onDisconnect,
                    onGoServers = { selectedTab = 1 },
                )
                1 -> ServersTab(
                    store = store,
                    delays = delays,
                    speeds = speeds,
                    busy = busy,
                    viewModel = viewModel,
                    onAddServer = { showAddLink = true },
                )
                2 -> SubscriptionsTab(
                    store = store,
                    busy = busy,
                    viewModel = viewModel,
                    onAddSubscription = { showAddSubscription = true },
                )
                3 -> SettingsTab(viewModel = viewModel)
                4 -> LogTab(viewModel = viewModel)
            }
        }

        SnackbarHost(
            snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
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
}

@Composable
private fun BelleHeader(
    pingEnabled: Boolean,
    onPingAll: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BelleColors.Header)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 10.dp)
                    .size(12.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(BelleColors.AccentTop, BelleColors.AccentBottom),
                        ),
                        CircleShape,
                    ),
            )
            Text(
                stringResource(R.string.app_name),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
                color = BelleColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = onPingAll, enabled = pingEnabled) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.ping_all),
                    tint = if (pingEnabled) BelleColors.Accent else BelleColors.DisabledText,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(BelleColors.AccentTop, BelleColors.AccentBottom),
                    ),
                ),
        )
    }
}

@Composable
private fun BelleTabs(selected: Int, onSelect: (Int) -> Unit) {
    val titles = listOf(
        stringResource(R.string.tab_home),
        stringResource(R.string.tab_servers),
        stringResource(R.string.subscriptions),
        stringResource(R.string.settings),
        stringResource(R.string.tab_log),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(BelleColors.TabBar)
            .border(1.dp, BelleColors.PanelBorder, RoundedCornerShape(14.dp))
            .padding(4.dp),
    ) {
        titles.forEachIndexed { index, title ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (isSelected) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    listOf(BelleColors.AccentTop, BelleColors.AccentBottom),
                                ),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title,
                    color = if (isSelected) Color.White else BelleColors.TabInactive,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeTab(
    vpnState: VpnState,
    busy: Boolean,
    store: com.xrayvpn.data.StoreFile,
    delays: Map<String, Long>,
    speeds: Map<String, Long>,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onGoServers: () -> Unit,
) {
    val label: String
    var connected = false
    var transitioning = false
    when (vpnState) {
        is VpnState.Connected -> {
            label = stringResource(R.string.connected_to, vpnState.remark)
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
        is VpnState.Error -> label = stringResource(R.string.error, vpnState.message)
        VpnState.Idle -> label = stringResource(R.string.disconnected)
    }
    val dotColor = when {
        connected -> BelleColors.ChipOk
        transitioning -> Color(0xFFF9A825)
        else -> BelleColors.DisabledText
    }
    val selected = store.profiles.firstOrNull { it.id == (store.selectedId ?: store.profiles.firstOrNull()?.id) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BelleColors.Panel)
                .border(1.dp, BelleColors.PanelBorder, RoundedCornerShape(14.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(dotColor, CircleShape),
                )
                Text(
                    label,
                    modifier = Modifier.padding(start = 8.dp),
                    color = BelleColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                )
            }
            ConnectButton(connected, transitioning, onConnect, onDisconnect)
            if (busy) {
                Text(
                    stringResource(R.string.working),
                    color = BelleColors.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        if (selected == null) {
            Text(
                stringResource(R.string.no_servers),
                color = BelleColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            BelleAccentButton(
                text = stringResource(R.string.tab_servers),
                modifier = Modifier.fillMaxWidth(0.6f),
                onClick = onGoServers,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(BelleColors.Row)
                    .border(1.dp, BelleColors.RowBorder, RoundedCornerShape(8.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stringResource(R.string.selected_server),
                    color = BelleColors.TextSecondary,
                    fontSize = 11.sp,
                )
                Text(
                    selected.displayName,
                    color = BelleColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    selected.subtitle,
                    color = BelleColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    delays[selected.id]?.let { delay ->
                        MetricChip(
                            text = when {
                                delay == ProfilesViewModel.PENDING -> "…"
                                delay < 0 -> stringResource(R.string.timeout)
                                else -> stringResource(R.string.ms_format, delay)
                            },
                            color = if (delay == ProfilesViewModel.PENDING) {
                                BelleColors.TextSecondary
                            } else if (delay < 0) {
                                BelleColors.ChipFail
                            } else {
                                BelleColors.ChipOk
                            },
                        )
                    }
                    speeds[selected.id]?.let { speed ->
                        MetricChip(
                            text = when {
                                speed == ProfilesViewModel.PENDING -> "…"
                                speed < 0 -> stringResource(R.string.speed_na)
                                else -> stringResource(R.string.mbps_format, formatMbps(speed))
                            },
                            color = if (speed == ProfilesViewModel.PENDING) {
                                BelleColors.TextSecondary
                            } else {
                                BelleColors.ChipOk
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServersTab(
    store: com.xrayvpn.data.StoreFile,
    delays: Map<String, Long>,
    speeds: Map<String, Long>,
    busy: Boolean,
    viewModel: ProfilesViewModel,
    onAddServer: () -> Unit,
) {
    val context = LocalContext.current
    val selectedId = store.selectedId ?: store.profiles.firstOrNull()?.id

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .navigationBarsPadding()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (store.profiles.isEmpty()) {
            Text(
                stringResource(R.string.no_servers),
                color = BelleColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
            )
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(store.profiles, key = { it.id }) { profile ->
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BelleAccentButton(
                text = stringResource(R.string.add_server),
                modifier = Modifier.weight(1.2f),
                onClick = onAddServer,
            )
            BelleButton(
                text = stringResource(R.string.ping_all),
                enabled = !busy,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.pingAll() },
            )
            BelleButton(
                text = stringResource(R.string.speed),
                enabled = !busy,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.speedAll() },
            )
        }
    }
}

@Composable
private fun SubscriptionsTab(
    store: com.xrayvpn.data.StoreFile,
    busy: Boolean,
    viewModel: ProfilesViewModel,
    onAddSubscription: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .navigationBarsPadding()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (store.subscriptions.isEmpty()) {
            Text(
                stringResource(R.string.sub_empty),
                color = BelleColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
            )
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(store.subscriptions, key = { it.id }) { subscription ->
                SubscriptionRow(
                    subscription = subscription,
                    onRefresh = { viewModel.refreshSubscription(subscription.id) },
                    onDelete = { viewModel.removeSubscription(subscription.id) },
                )
            }
        }
        BelleAccentButton(
            text = stringResource(R.string.add_subscription),
            modifier = Modifier.fillMaxWidth(),
            onClick = onAddSubscription,
        )
    }
}

@Composable
private fun SettingsTab(viewModel: ProfilesViewModel) {
    val store by viewModel.store.collectAsState()
    val settings = store.settings

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .navigationBarsPadding()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingRow(
            title = stringResource(R.string.block_ads),
            subtitle = stringResource(R.string.block_ads_hint),
            checked = settings.blockAds,
            onChange = { value -> viewModel.updateSettings { it.copy(blockAds = value) } },
        )
        SettingRow(
            title = stringResource(R.string.bypass_lan),
            subtitle = stringResource(R.string.bypass_lan_hint),
            checked = settings.bypassLan,
            onChange = { value -> viewModel.updateSettings { it.copy(bypassLan = value) } },
        )
        SettingRow(
            title = stringResource(R.string.ipv6),
            subtitle = stringResource(R.string.ipv6_hint),
            checked = settings.ipv6,
            onChange = { value -> viewModel.updateSettings { it.copy(ipv6 = value) } },
        )
        Text(
            stringResource(R.string.core_version, CoreManager.coreVersion()),
            color = BelleColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun LogTab(viewModel: ProfilesViewModel) {
    val logs by viewModel.logs.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadLogs()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .navigationBarsPadding()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BelleButton(
                text = stringResource(R.string.refresh),
                modifier = Modifier.weight(1f),
                onClick = { viewModel.loadLogs() },
            )
            BelleButton(
                text = stringResource(R.string.clear),
                modifier = Modifier.weight(1f),
                onClick = { viewModel.clearLogs() },
            )
        }
        Text(
            logs,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(BelleColors.Row)
                .border(1.dp, BelleColors.RowBorder, RoundedCornerShape(8.dp))
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            color = BelleColors.TextSecondary,
            fontSize = 11.sp,
            lineHeight = 15.sp,
        )
    }
}

@Composable
private fun ConnectButton(
    connected: Boolean,
    transitioning: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val top = if (connected) BelleColors.RedTop else BelleColors.GreenTop
    val bottom = if (connected) BelleColors.RedBottom else BelleColors.GreenBottom
    val rim = if (connected) BelleColors.RedBottom else BelleColors.GreenBottom
    Box(
        modifier = Modifier
            .size(120.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(4.dp, rim, CircleShape)
            .clickable(onClick = if (connected) onDisconnect else onConnect),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.30f),
                        0.45f to Color.Transparent,
                    ),
                ),
        )
        if (transitioning) {
            CircularProgressIndicator(
                modifier = Modifier.size(44.dp),
                color = Color.White,
                strokeWidth = 4.dp,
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
                modifier = Modifier.size(56.dp),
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
            .clip(RoundedCornerShape(8.dp))
            .background(BelleColors.Row)
            .border(1.dp, BelleColors.RowBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.List,
            contentDescription = null,
            tint = BelleColors.Accent,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                subscription.name,
                color = BelleColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            Text(
                subscription.url,
                color = BelleColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.refresh),
                tint = BelleColors.Accent,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(R.string.delete),
                tint = BelleColors.RedTop,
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
    val textColor = if (selected) Color.White else BelleColors.TextPrimary
    val subTextColor = if (selected) Color.White.copy(alpha = 0.85f) else BelleColors.TextSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (selected) {
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(BelleColors.AccentTop, BelleColors.AccentBottom),
                        ),
                    )
                } else {
                    Modifier.background(BelleColors.Row)
                },
            )
            .border(
                1.dp,
                if (selected) BelleColors.AccentBottom else BelleColors.RowBorder,
                RoundedCornerShape(8.dp),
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
                    if (selected) Color.White else BelleColors.Accent,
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
                color = textColor,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                profile.subtitle,
                color = subTextColor,
                fontSize = 12.sp,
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
                    delay < 0 -> BelleColors.ChipFail
                    else -> BelleColors.ChipOk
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
                color = if (speed == ProfilesViewModel.PENDING) subTextColor else BelleColors.ChipOk,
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
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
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
                tint = if (selected) Color.White else BelleColors.TextSecondary,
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
private fun BelleButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (enabled) {
                    Brush.verticalGradient(listOf(Color(0xFF22304C), Color(0xFF182238)))
                } else {
                    Brush.verticalGradient(listOf(BelleColors.Row, BelleColors.Row))
                },
            )
            .border(
                1.dp,
                if (enabled) BelleColors.ButtonBorder else BelleColors.RowBorder,
                RoundedCornerShape(10.dp),
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (enabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.08f),
                            1f to Color.Transparent,
                        ),
                    ),
            )
        }
        Text(
            text,
            color = if (enabled) BelleColors.TextPrimary else BelleColors.DisabledText,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BelleAccentButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.verticalGradient(
                    listOf(BelleColors.AccentTop, BelleColors.AccentBottom),
                ),
            )
            .border(1.dp, BelleColors.AccentBottom, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.25f),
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
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(BelleColors.Row)
            .border(1.dp, BelleColors.RowBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = BelleColors.TextPrimary, fontSize = 14.sp)
            Text(
                subtitle,
                color = BelleColors.TextSecondary,
                fontSize = 12.sp,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
