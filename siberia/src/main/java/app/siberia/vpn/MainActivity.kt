package app.siberia.vpn

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.siberia.engine.model.ServerProfile
import app.siberia.vpn.bg.SiberiaVpnService
import app.siberia.vpn.bg.ServerPinger
import app.siberia.vpn.bg.SpeedTester
import app.siberia.vpn.bg.TrafficSpeed
import app.siberia.vpn.bg.VpnState
import app.siberia.vpn.bg.VpnStatus
import app.siberia.vpn.data.AppSettings
import app.siberia.vpn.data.ProfileRepository
import app.siberia.vpn.data.SettingsStore
import app.siberia.vpn.ui.HomeScreen
import app.siberia.vpn.ui.ServersScreen
import app.siberia.vpn.ui.SettingsScreen
import app.siberia.vpn.ui.theme.AuroraTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private var onVpnGranted: (() -> Unit)? = null

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                onVpnGranted?.invoke()
            }
        }

    fun requestVpnPermission(onGranted: () -> Unit) {
        onVpnGranted = onGranted
        val intent = android.net.VpnService.prepare(this)
        if (intent == null) {
            onGranted()
        } else {
            vpnPermissionLauncher.launch(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        setContent {
            AuroraTheme {
                SiberiaApp()
            }
        }
    }
}

private enum class Tab(val label: String) {
    HOME("Главная"),
    SERVERS("Серверы"),
    SETTINGS("Настройки"),
}

@Composable
private fun SiberiaApp() {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity

    var tab by remember { mutableStateOf(Tab.HOME) }
    var profiles by remember { mutableStateOf<List<ServerProfile>>(emptyList()) }
    var settings by remember { mutableStateOf(AppSettings()) }
    var subscriptions by remember { mutableStateOf<List<app.siberia.vpn.data.SubscriptionSource>>(emptyList()) }
    var refreshingSub by remember { mutableStateOf<String?>(null) }

    val status by VpnState.status.collectAsState()
    val message by VpnState.message.collectAsState()
    val speed by VpnState.speed.collectAsState()
    val checkState by ServerPinger.state.collectAsState()
    val speedTestState by SpeedTester.state.collectAsState()

    fun reload() {
        profiles = ProfileRepository.load(activity)
        settings = SettingsStore.load(activity)
        subscriptions = ProfileRepository.loadSubscriptions(activity)
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { current ->
                    NavigationBarItem(
                        selected = tab == current,
                        onClick = { tab = current },
                        label = { Text(current.label) },
                        icon = {
                            Icon(
                                when (current) {
                                    Tab.HOME -> Icons.Default.Home
                                    Tab.SERVERS -> Icons.Default.Star
                                    Tab.SETTINGS -> Icons.Default.Settings
                                },
                                contentDescription = current.label,
                            )
                        },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    status = status,
                    message = message,
                    speed = speed,
                    selected = profiles.firstOrNull { it.id == settings.selectedProfileId }
                        ?: profiles.firstOrNull(),
                    speedTesting = speedTestState.running,
                    speedTestMbps = speedTestState.mbps,
                    speedTestError = speedTestState.error,
                    onSpeedTest = { SpeedTester.run(settings.mixedPort) },
                    onToggle = {
                        when (status) {
                            VpnStatus.CONNECTED, VpnStatus.CONNECTING -> SiberiaVpnService.stop(activity)
                            else -> {
                                if (SiberiaVpnService.isPrepared(activity)) {
                                    SiberiaVpnService.start(activity)
                                } else {
                                    activity.requestVpnPermission { SiberiaVpnService.start(activity) }
                                }
                            }
                        }
                    },
                )
                Tab.SERVERS -> ServersScreen(
                    profiles = profiles,
                    selectedId = settings.selectedProfileId,
                    delays = checkState.delays,
                    checking = checkState.checking,
                    onCheckAll = { ServerPinger.checkAll(profiles) },
                    onPickBest = {
                        ServerPinger.bestId()?.let { best ->
                            SettingsStore.save(activity, settings.copy(selectedProfileId = best))
                            settings = settings.copy(selectedProfileId = best)
                        }
                    },
                    subscriptions = subscriptions,
                    onRefreshSub = { url ->
                        if (refreshingSub == null) {
                            refreshingSub = url
                            Thread {
                                runCatching { ProfileRepository.refreshSubscription(activity, url) }
                                activity.runOnUiThread {
                                    refreshingSub = null
                                    reload()
                                }
                            }.start()
                        }
                    },
                    onSelect = { profile ->
                        SettingsStore.save(activity, settings.copy(selectedProfileId = profile.id))
                        settings = settings.copy(selectedProfileId = profile.id)
                    },
                    onDelete = { profile ->
                        ProfileRepository.remove(activity, profile.id)
                        reload()
                    },
                    onImportText = { text ->
                        val imported = ProfileRepository.addFromText(activity, text)
                        reload()
                        imported.size
                    },
                    onImportSubscription = { url ->
                        val fetched = ProfileRepository.fetchSubscription(url)
                        val imported = ProfileRepository.addFromText(activity, fetched.body, sourceUrl = url)
                        ProfileRepository.addOrUpdateSubscription(activity, url, fetched.info)
                        reload()
                        imported.size
                    },
                )
                Tab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    onChange = { updated ->
                        SettingsStore.save(activity, updated)
                        settings = updated
                    },
                )
            }
        }
    }
    LaunchedEffect(Unit) { }
}
