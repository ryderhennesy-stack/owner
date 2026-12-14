package com.xrayvpn.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xrayvpn.R
import com.xrayvpn.core.CoreManager
import com.xrayvpn.data.AppSettings
import com.xrayvpn.data.StoreFile
import com.xrayvpn.data.Subscription
import com.xrayvpn.model.Profile
import com.xrayvpn.service.VpnState
import com.xrayvpn.service.VpnStateBus
import com.xrayvpn.service.XrayVpnService
import com.xrayvpn.ui.theme.BelleColors
import com.xrayvpn.ui.theme.XrayVpnTheme
import android.provider.Settings as AndroidSettings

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
    var showSplit by remember { mutableStateOf(false) }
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
            .background(BelleColors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            if (showSplit) {
                SplitTunnelingScreen(
                    viewModel = viewModel,
                    onClose = { showSplit = false },
                )
            } else when (selectedTab) {
                0 -> HomeTab(
                    vpnState = vpnState,
                    busy = busy,
                    store = store,
                    delays = delays,
                    speeds = speeds,
                    onConnect = onConnect,
                    onDisconnect = onDisconnect,
                    onGoServers = { selectedTab = 1 },
                    onGoSubs = { selectedTab = 2 },
                    onGoLog = { selectedTab = 3 },
                    onGoSettings = { selectedTab = 4 },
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
                3 -> LogTab(viewModel = viewModel)
                4 -> SettingsTab(
                    viewModel = viewModel,
                    onOpenLog = { selectedTab = 3 },
                    onOpenSplit = { showSplit = true },
                )
            }
        }

        SnackbarHost(
            snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp),
        )

        if (!showSplit) {
            BottomNavBar(
                selected = selectedTab,
                modifier = Modifier.align(Alignment.BottomCenter),
                onSelect = { selectedTab = it },
            )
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
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text,
        color = BelleColors.TextPrimary,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 10.dp),
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = BelleColors.TextMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 8.dp),
    )
}

@Composable
private fun Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val base = modifier
        .clip(shape)
        .background(BelleColors.Card)
        .border(1.dp, BelleColors.CardBorder, shape)
    if (onClick != null) {
        Box(base.clickable(onClick = onClick)) { content() }
    } else {
        Box(base) { content() }
    }
}

@Composable
private fun BottomNavBar(
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val items = listOf(
        stringResource(R.string.tab_home) to Icons.Filled.Home,
        stringResource(R.string.tab_servers) to Icons.Filled.Place,
        stringResource(R.string.subscriptions) to Icons.Filled.Refresh,
        stringResource(R.string.tab_log) to Icons.Filled.List,
        stringResource(R.string.settings) to Icons.Filled.Settings,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF5121317))
            .border(1.dp, BelleColors.CardBorder)
            .navigationBarsPadding()
            .padding(horizontal = 4.dp),
    ) {
        items.forEachIndexed { index, (label, icon) ->
            val isSelected = index == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = if (isSelected) BelleColors.Accent else BelleColors.TabInactive,
                    modifier = Modifier.size(23.dp),
                )
                Text(
                    label,
                    fontSize = 10.sp,
                    color = if (isSelected) BelleColors.TextPrimary else BelleColors.TabInactive,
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
    store: StoreFile,
    delays: Map<String, Long>,
    speeds: Map<String, Long>,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onGoServers: () -> Unit,
    onGoSubs: () -> Unit,
    onGoLog: () -> Unit,
    onGoSettings: () -> Unit,
) {
    var connected = false
    val stateColor = when (vpnState) {
        is VpnState.Connected -> {
            connected = true
            BelleColors.Green
        }
        VpnState.Connecting -> BelleColors.Warn
        VpnState.Disconnecting -> BelleColors.Warn
        is VpnState.Error -> BelleColors.Red
        VpnState.Idle -> BelleColors.Accent
    }
    val bigText: String
    val subText: String
    var bigColor = BelleColors.TextPrimary
    when (vpnState) {
        is VpnState.Connected -> {
            bigText = stringResource(R.string.protected_status)
            subText = stringResource(R.string.connected_to, vpnState.remark)
            bigColor = BelleColors.Green
        }
        is VpnState.Error -> {
            bigText = stringResource(R.string.unprotected_status)
            subText = vpnState.message
            bigColor = BelleColors.Red
        }
        VpnState.Connecting -> {
            bigText = stringResource(R.string.connecting)
            subText = stringResource(R.string.connection_hint)
            bigColor = BelleColors.Warn
        }
        VpnState.Disconnecting -> {
            bigText = stringResource(R.string.disconnecting)
            subText = stringResource(R.string.connection_hint)
            bigColor = BelleColors.Warn
        }
        VpnState.Idle -> {
            bigText = stringResource(R.string.unprotected_status)
            subText = stringResource(R.string.tap_to_connect)
            bigColor = BelleColors.TextSecondary
        }
    }
    val selected = store.profiles.firstOrNull { it.id == (store.selectedId ?: store.profiles.firstOrNull()?.id) }
    val selectedDelay = selected?.let { delays[it.id] }
    val selectedSpeed = selected?.let { speeds[it.id] }

    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val connectedAt = (vpnState as? VpnState.Connected)?.connectedAt
    if (connectedAt != null) {
        LaunchedEffect(connectedAt) {
            while (true) {
                nowTick = System.currentTimeMillis()
                delay(1000)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 90.dp),
    ) {
        PageTitle(stringResource(R.string.page_connect))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(192.dp)
                    .clip(CircleShape)
                    .background(stateColor.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(158.dp)
                        .clip(CircleShape)
                        .background(BelleColors.Card)
                        .border(2.dp, stateColor.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(130.dp)
                            .clip(CircleShape)
                            .background(stateColor.copy(alpha = 0.16f))
                            .border(2.dp, stateColor, CircleShape)
                            .clickable {
                                if (connected) onDisconnect() else onConnect()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(44.dp),
                                strokeWidth = 3.dp,
                                color = stateColor,
                            )
                        } else {
                            Icon(
                                if (connected) Icons.Filled.Close else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = stateColor,
                                modifier = Modifier.size(52.dp),
                            )
                        }
                    }
                }
            }

            Text(
                bigText,
                color = bigColor,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 18.dp),
            )
            Text(
                subText,
                color = BelleColors.TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 14.dp),
            ) {
                if (vpnState is VpnState.Connected && connectedAt != null) {
                    MetricChip(
                        text = stringResource(R.string.uptime, formatElapsed(nowTick - connectedAt)),
                        color = BelleColors.Accent,
                    )
                }
                selected?.let {
                    MetricChip(
                        text = stringResource(R.string.protocol_label, it.type.uppercase()),
                        color = BelleColors.TextSecondary,
                    )
                }
                if (selectedDelay != null && selectedDelay > 0) {
                    MetricChip(
                        text = stringResource(R.string.ms_format, selectedDelay),
                        color = BelleColors.ChipOk,
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.connection_plan))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            NavRow(
                icon = Icons.Filled.Place,
                title = stringResource(R.string.tab_servers),
                subtitle = selected?.displayName ?: stringResource(R.string.no_servers),
                onClick = onGoServers,
            )
            DividerLine()
            NavRow(
                icon = Icons.Filled.Settings,
                title = stringResource(R.string.routing),
                subtitle = stringResource(R.string.routing_hint),
                onClick = onGoSettings,
            )
            DividerLine()
            NavRow(
                icon = Icons.Filled.Refresh,
                title = stringResource(R.string.subscriptions),
                subtitle = store.subscriptions.size.toString(),
                onClick = onGoSubs,
            )
            DividerLine()
            NavRow(
                icon = Icons.Filled.List,
                title = stringResource(R.string.tab_log),
                subtitle = "",
                onClick = onGoLog,
            )
        }

        SectionHeader(stringResource(R.string.current_session))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(BelleColors.AccentSoft, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = BelleColors.Accent,
                        )
                    } else {
                        Icon(
                            Icons.Filled.Close.takeIf { connected } ?: Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = BelleColors.Accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        selected?.displayName ?: stringResource(R.string.no_servers),
                        color = BelleColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        selected?.subtitle ?: stringResource(R.string.connection_hint),
                        color = BelleColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selectedDelay != null) {
                    MetricChip(
                        text = when {
                            selectedDelay == ProfilesViewModel.PENDING -> "…"
                            selectedDelay < 0 -> stringResource(R.string.timeout)
                            else -> stringResource(R.string.ms_format, selectedDelay)
                        },
                        color = when {
                            selectedDelay == ProfilesViewModel.PENDING -> BelleColors.TextSecondary
                            selectedDelay < 0 -> BelleColors.ChipFail
                            else -> BelleColors.ChipOk
                        },
                    )
                }
                if (selectedSpeed != null) {
                    Spacer(Modifier.width(6.dp))
                    MetricChip(
                        text = when {
                            selectedSpeed == ProfilesViewModel.PENDING -> "…"
                            selectedSpeed < 0 -> stringResource(R.string.speed_na)
                            else -> stringResource(R.string.mbps_format, formatMbps(selectedSpeed))
                        },
                        color = if (selectedSpeed > 0) BelleColors.ChipOk else BelleColors.ChipFail,
                    )
                }
            }
        }
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(BelleColors.AccentSoft, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = BelleColors.Accent,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                title,
                color = BelleColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = BelleColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = BelleColors.TextMuted,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ActionPill(
    text: String,
    icon: ImageVector,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (primary) BelleColors.Accent else BelleColors.ButtonBg,
            )
            .border(
                1.dp,
                if (primary) BelleColors.Accent else BelleColors.ButtonBorder,
                RoundedCornerShape(50),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (primary) Color.White else BelleColors.TextPrimary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            color = if (primary) Color.White else BelleColors.TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DividerLine() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
            .background(BelleColors.CardBorder),
    )
}

@Composable
private fun ServersTab(
    store: StoreFile,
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
            .navigationBarsPadding()
            .padding(bottom = 90.dp),
    ) {
        PageTitle(stringResource(R.string.tab_servers))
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            ActionPill(
                text = stringResource(R.string.add_server),
                icon = Icons.Filled.Refresh,
                primary = true,
                enabled = true,
                onClick = onAddServer,
            )
            ActionPill(
                text = stringResource(R.string.ping_all),
                icon = Icons.Filled.Refresh,
                primary = false,
                enabled = !busy,
                onClick = { viewModel.pingAll() },
            )
            ActionPill(
                text = stringResource(R.string.speed),
                icon = Icons.Filled.Refresh,
                primary = false,
                enabled = !busy,
                onClick = { viewModel.speedAll() },
            )
        }
    }
}

@Composable
private fun SubscriptionsTab(
    store: StoreFile,
    busy: Boolean,
    viewModel: ProfilesViewModel,
    onAddSubscription: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 90.dp),
    ) {
        PageTitle(stringResource(R.string.subscriptions))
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
        ) {
            items(store.subscriptions, key = { it.id }) { subscription ->
                SubscriptionRow(
                    subscription = subscription,
                    onRefresh = { viewModel.refreshSubscription(subscription.id) },
                    onDelete = { viewModel.removeSubscription(subscription.id) },
                )
            }
        }
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            ActionPill(
                text = stringResource(R.string.add_subscription),
                icon = Icons.Filled.Refresh,
                primary = true,
                enabled = true,
                onClick = onAddSubscription,
            )
        }
    }
}

@Composable
private fun SettingsTab(
    viewModel: ProfilesViewModel,
    onOpenLog: () -> Unit,
    onOpenSplit: () -> Unit,
) {
    val store by viewModel.store.collectAsState()
    val settings = store.settings
    val context = LocalContext.current
    var showDnsDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 90.dp),
    ) {
        PageTitle(stringResource(R.string.settings))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column {
                SettingRow(
                    title = stringResource(R.string.block_ads),
                    subtitle = stringResource(R.string.block_ads_hint),
                    checked = settings.blockAds,
                    onChange = { value -> viewModel.updateSettings { it.copy(blockAds = value) } },
                )
                DividerLine()
                SettingRow(
                    title = stringResource(R.string.bypass_lan),
                    subtitle = stringResource(R.string.bypass_lan_hint),
                    checked = settings.bypassLan,
                    onChange = { value -> viewModel.updateSettings { it.copy(bypassLan = value) } },
                )
                DividerLine()
                SettingRow(
                    title = stringResource(R.string.ipv6),
                    subtitle = stringResource(R.string.ipv6_hint),
                    checked = settings.ipv6,
                    onChange = { value -> viewModel.updateSettings { it.copy(ipv6 = value) } },
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        SectionHeader(stringResource(R.string.security))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column {
                SettingRow(
                    title = stringResource(R.string.kill_switch),
                    subtitle = stringResource(R.string.kill_switch_hint),
                    checked = settings.killSwitch,
                    onChange = { value -> viewModel.updateSettings { it.copy(killSwitch = value) } },
                )
                DividerLine()
                SettingRow(
                    title = stringResource(R.string.auto_wifi),
                    subtitle = stringResource(R.string.auto_wifi_hint),
                    checked = settings.autoConnectWifi,
                    onChange = { value -> viewModel.updateSettings { it.copy(autoConnectWifi = value) } },
                )
                DividerLine()
                NavRow(
                    icon = Icons.Filled.List,
                    title = stringResource(R.string.split_tunneling),
                    subtitle = when (settings.splitMode) {
                        AppSettings.SPLIT_ONLY -> stringResource(R.string.split_only)
                        AppSettings.SPLIT_EXCEPT -> stringResource(R.string.split_except)
                        else -> stringResource(R.string.split_off)
                    },
                    onClick = onOpenSplit,
                )
                DividerLine()
                NavRow(
                    icon = Icons.Filled.Settings,
                    title = stringResource(R.string.always_on),
                    subtitle = stringResource(R.string.always_on_hint),
                    onClick = {
                        try {
                            context.startActivity(Intent(AndroidSettings.ACTION_VPN_SETTINGS))
                        } catch (_: Exception) {
                        }
                    },
                )
                DividerLine()
                NavRow(
                    icon = Icons.Filled.Refresh,
                    title = stringResource(R.string.dns_servers),
                    subtitle = settings.customDns.ifBlank { stringResource(R.string.dns_hint) },
                    onClick = { showDnsDialog = true },
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            onClick = onOpenLog,
        ) {
            NavRow(
                icon = Icons.Filled.List,
                title = stringResource(R.string.tab_log),
                subtitle = "",
                onClick = onOpenLog,
            )
        }

        Text(
            stringResource(R.string.core_version, CoreManager.coreVersion()),
            color = BelleColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp),
        )
    }

    if (showDnsDialog) {
        DnsDialog(
            current = settings.customDns,
            onDismiss = { showDnsDialog = false },
            onSave = { value ->
                viewModel.updateSettings { it.copy(customDns = value.trim()) }
                showDnsDialog = false
            },
        )
    }
}

@Composable
private fun DnsDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf(current) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dns_servers)) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(R.string.dns_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(value) }) {
                Text(stringResource(R.string.save))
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
private fun SplitTunnelingScreen(
    viewModel: ProfilesViewModel,
    onClose: () -> Unit,
) {
    val store by viewModel.store.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()
    val settings = store.settings
    var search by remember { mutableStateOf("") }

    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        viewModel.loadInstalledApps()
    }

    fun toggleApp(pkg: String) {
        val apps = settings.splitApps
        val updated = if (pkg in apps) apps - pkg else apps + pkg
        viewModel.updateSettings { it.copy(splitApps = updated) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    tint = BelleColors.TextPrimary,
                )
            }
            Text(
                stringResource(R.string.split_tunneling),
                color = BelleColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column {
                SplitModeRow(
                    title = stringResource(R.string.split_off),
                    selected = settings.splitMode == AppSettings.SPLIT_OFF,
                    onClick = { viewModel.updateSettings { it.copy(splitMode = AppSettings.SPLIT_OFF) } },
                )
                DividerLine()
                SplitModeRow(
                    title = stringResource(R.string.split_only),
                    selected = settings.splitMode == AppSettings.SPLIT_ONLY,
                    onClick = { viewModel.updateSettings { it.copy(splitMode = AppSettings.SPLIT_ONLY) } },
                )
                DividerLine()
                SplitModeRow(
                    title = stringResource(R.string.split_except),
                    selected = settings.splitMode == AppSettings.SPLIT_EXCEPT,
                    onClick = { viewModel.updateSettings { it.copy(splitMode = AppSettings.SPLIT_EXCEPT) } },
                )
            }
        }

        Text(
            stringResource(R.string.apps_count, settings.splitApps.size),
            color = BelleColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 4.dp),
        )

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text(stringResource(R.string.search_apps)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        val filtered = installedApps.filter {
            search.isBlank() || it.name.contains(search, ignoreCase = true) ||
                it.pkg.contains(search, ignoreCase = true)
        }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            items(filtered, key = { it.pkg }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { toggleApp(app.pkg) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        app.name,
                        color = BelleColors.TextPrimary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        app.pkg,
                        color = BelleColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Checkbox(
                        checked = app.pkg in settings.splitApps,
                        onCheckedChange = { toggleApp(app.pkg) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitModeRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(50))
                .background(if (selected) BelleColors.Accent else BelleColors.Background)
                .border(
                    2.dp,
                    if (selected) BelleColors.Accent else BelleColors.CardBorder,
                    RoundedCornerShape(50),
                ),
        )
        Text(
            title,
            color = BelleColors.TextPrimary,
            fontSize = 14.sp,
            modifier = Modifier.padding(start = 12.dp),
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
            .navigationBarsPadding()
            .padding(bottom = 90.dp),
    ) {
        PageTitle(stringResource(R.string.tab_log))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            ActionPill(
                text = stringResource(R.string.refresh),
                icon = Icons.Filled.Refresh,
                primary = true,
                enabled = true,
                onClick = { viewModel.loadLogs() },
            )
            ActionPill(
                text = stringResource(R.string.clear),
                icon = Icons.Filled.Close,
                primary = false,
                enabled = true,
                onClick = { viewModel.clearLogs() },
            )
        }
        Text(
            logs,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(BelleColors.Card)
                .border(1.dp, BelleColors.CardBorder, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            color = BelleColors.TextSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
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
            .clip(RoundedCornerShape(16.dp))
            .background(BelleColors.Card)
            .border(1.dp, BelleColors.CardBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(BelleColors.AccentSoft, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = null,
                tint = BelleColors.Accent,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                subscription.name,
                color = BelleColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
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
                tint = BelleColors.Red,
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
    val subTextColor = if (selected) Color.White.copy(alpha = 0.8f) else BelleColors.TextSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) BelleColors.AccentDark else BelleColors.Card)
            .border(
                1.dp,
                if (selected) BelleColors.Accent else BelleColors.CardBorder,
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .border(
                    2.dp,
                    if (selected) Color.White else BelleColors.Accent.copy(alpha = 0.6f),
                    RoundedCornerShape(10.dp),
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
                .padding(horizontal = 12.dp),
        ) {
            Text(
                profile.displayName,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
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

private fun formatElapsed(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = BelleColors.TextPrimary, fontSize = 15.sp)
            Text(
                subtitle,
                color = BelleColors.TextSecondary,
                fontSize = 12.sp,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
