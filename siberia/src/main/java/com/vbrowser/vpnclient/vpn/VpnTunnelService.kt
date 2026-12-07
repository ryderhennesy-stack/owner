package com.vbrowser.vpnclient.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import app.siberia.vpn.MainActivity
import app.siberia.vpn.R
import com.vbrowser.vpnclient.R
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.vbrowser.vpnclient.vpn.CoreOptions
import com.vbrowser.vpnclient.vpn.core.BuiltinCore
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class VpnTunnelService : VpnService() {


    private var tunnelInterface: ParcelFileDescriptor? = null
    private var tcpStack: TcpStack? = null
    private var udpRelay: UdpRelay? = null
    private val running = AtomicBoolean(false)
    private var trafficThread: Thread? = null
    private var lastSampleRx = 0L
    private var lastSampleTx = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            return START_NOT_STICKY
        }
        startDnsOnly = intent?.getBooleanExtra(EXTRA_DNS_ONLY, false) == true
        startTunnel(VpnConfigStore.load(this))
        return START_STICKY
    }

    override fun onRevoke() {
        ConnectionLog.log(this, "Разрешение VPN отозвано системой")
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private var startDnsOnly = false
    private var wgBackend: GoBackend? = null
    private var wgTunnel: Tunnel? = null

    private fun startTunnel(config: VpnConfig) {
        if (running.get()) stopTunnel()
        if (!running.compareAndSet(false, true)) return
        val dnsOnly = startDnsOnly
        val rootMode = !dnsOnly &&
            VpnSettings.rootMode(this) &&
            config.mode == VpnConfig.MODE_XRAY
        val proxyMode = !dnsOnly && !rootMode &&
            VpnSettings.runMode(this) == VpnSettings.RUN_MODE_PROXY &&
            config.mode == VpnConfig.MODE_XRAY
        // В режиме «только DNS» профиль не нужен: ранее выбранный профиль WireGuard
        // не должен перехватывать запуск DNS-туннеля.
        val earlyProfile = if (dnsOnly) {
            null
        } else {
            runCatching { resolveProfile(config) }.getOrNull()
        }
        val wireguard = earlyProfile?.protocol == ShareLinkParser.PROTOCOL_WIREGUARD
        startAsForeground()
        updateState(STATE_CONNECTING)
        ConnectionLog.log(this, "Запуск туннеля (режим ${config.mode}${if (rootMode) ", root" else ""})")
        if (config.mode == VpnConfig.MODE_SOCKS5 && config.serverHost.isBlank()) {
            Log.e(TAG, "VPN server is not configured")
            ConnectionLog.log(this, "Ошибка: сервер не настроен")
            stopTunnel()
            return
        }
        val vpnInterface = if (proxyMode || rootMode || wireguard) {
            null
        } else {
            establishTunnel()
        }
        if (!proxyMode && !rootMode && !wireguard && vpnInterface == null) {
            ConnectionLog.log(this, "Ошибка: не удалось создать VPN-интерфейс")
            stopTunnel()
            return
        }
        tunnelInterface = vpnInterface
        if (vpnInterface != null) {
            ConnectionLog.log(this, "VPN-интерфейс создан (MTU ${VpnSettings.mtu(this)})")
        }
        // Статистика работает и без TUN: ядро считается по UID приложения.
        startTrafficSampler()
        Thread {
            when {
                wireguard -> runWireguardTunnel(earlyProfile!!)
                dnsOnly -> runDnsOnlyTunnel(vpnInterface!!)
                rootMode -> runRootTunnel(config)
                proxyMode -> runProxyTunnel(config)
                else -> runTunnel(vpnInterface!!, config)
            }
        }.apply {
            name = "vbrowser-tunnel"
            start()
        }
    }

    private fun establishTunnel(): ParcelFileDescriptor? {
        return try {
            val addressSetting = VpnSettings.tunAddress(this)
            val address = addressSetting.substringBefore('/')
            val prefix = addressSetting.substringAfter('/', "32").toIntOrNull()
                ?.coerceIn(1, 32) ?: 32
            val builder = Builder()
                .setSession(getString(R.string.vpn_session_name))
                .setMtu(VpnSettings.mtu(this))
                .addAddress(address, prefix)
            val dnsServers = VpnSettings.vpnDns(this)
                .split(',', ';', ' ')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableList()
            val directDns = VpnSettings.directDns(this)
            if (directDns.isNotEmpty() && !dnsServers.contains(directDns)) dnsServers.add(directDns)
            if (dnsServers.isEmpty()) {
                dnsServers.add("1.1.1.1")
                dnsServers.add("8.8.8.8")
            }
            dnsServers.forEach { builder.addDnsServer(it) }
            builder.addRoute("0.0.0.0", 0)
            if (VpnSettings.useIpv6(this)) {
                builder.addRoute("::", 0)
            }
            // Android разрешает использовать только ОДИН из двух списков на Builder.
            // Раздельное туннелирование: блок-лист или белый список приложений.
            var established: ParcelFileDescriptor? = null
            when (VpnSettings.splitMode(this)) {
                VpnSettings.SPLIT_MODE_ALLOW -> {
                    var allowed = 0
                    VpnSettings.splitApps(this).forEach { pkg ->
                        if (runCatching { builder.addAllowedApplication(pkg) }.isSuccess) allowed++
                    }
                    if (allowed == 0) {
                        // Приложение могли удалить после сохранения списка: не создаём
                        // туннель, чтобы Android не применил маршрутизацию ко всем.
                        ConnectionLog.log(
                            this,
                            "Ошибка: сплит «только выбранные» — ни одно из приложений не установлено, VPN не запущен"
                        )
                    } else {
                        ConnectionLog.log(this, "Сплит: пускаем через VPN $allowed приложений")
                        established = builder.setBlocking(true).establish()
                    }
                }
                VpnSettings.SPLIT_MODE_RU -> {
                    // Авто-режим: российские приложения идут в обход VPN.
                    builder.addDisallowedApplication(packageName)
                    val ru = RuBypassList.installed(this)
                    ru.forEach { pkg ->
                        runCatching { builder.addDisallowedApplication(pkg) }
                    }
                    if (ru.isNotEmpty()) {
                        ConnectionLog.log(
                            this,
                            "Сплит «Авто: российские»: в обход VPN ${ru.size} приложений"
                        )
                    }
                    established = builder.setBlocking(true).establish()
                }
                else -> {
                    // Собственный пакет всегда вне туннеля (иначе петля).
                    builder.addDisallowedApplication(packageName)
                    if (VpnSettings.splitMode(this) == VpnSettings.SPLIT_MODE_BLOCK) {
                        var blocked = 0
                        VpnSettings.splitApps(this).forEach { pkg ->
                            if (runCatching { builder.addDisallowedApplication(pkg) }.isSuccess) blocked++
                        }
                        if (blocked > 0) {
                            ConnectionLog.log(this, "Сплит: не пускаем в VPN $blocked приложений")
                        }
                    }
                    established = builder.setBlocking(true).establish()
                }
            }
            established
        } catch (e: Exception) {
            Log.e(TAG, "Failed to establish VPN interface", e)
            null
        }
    }

    /**
     * Режим «только DNS»: ядро получает TUN и правило port 53 -> dns-out
     * на выбранный резолвер, остальное уходит напрямую. Подписка не нужна.
     */
    private fun runDnsOnlyTunnel(vpnInterface: ParcelFileDescriptor) {
        val resolvers = VpnSettings.vpnDns(this)
            .split(',', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("1.1.1.1") }
        val configJson = ShareLinkParser.buildDnsOnlyConfig(resolvers, VpnSettings.mtu(this))
        ConnectionLog.log(this, "Режим «только DNS»: резолвер ${resolvers.first()} (без подписки)")
        val dnsProfile = XrayProfile(
            name = "DNS ${resolvers.first()}",
            protocol = "freedom",
            address = resolvers.first(),
            port = 53,
            id = ""
        )
        runCore(dnsProfile, vpnInterface.fd, VpnSettings.mtu(this), configJson)
    }

    /**
     * Root-режим: ядро слушает dokodemo-door (followRedirect) и DNS-порт,
     * iptables REDIRECT заворачивает системный трафик на них. VpnService
     * не используется, системный диалог VPN не нужен.
     */
    private fun runRootTunnel(config: VpnConfig) {
        val profile = resolveProfile(config)
        if (profile == null) {
            stopTunnel()
            return
        }
        if (!RootManager.hasSu()) {
            ConnectionLog.log(this, "Ошибка: root (su) недоступен. " + RootManager.lastError.take(250))
            updateState(STATE_DISCONNECTED, getString(R.string.toast_root_unavailable))
            stopTunnel()
            return
        }
        val resolver = VpnSettings.vpnDns(this)
            .split(',', ';', ' ')
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() } ?: "1.1.1.1"
        val options = adjustedCoreOptions().copy(
            redirectTcpPort = ROOT_TCP_PORT,
            redirectDnsPort = ROOT_DNS_PORT,
            redirectDnsAddress = resolver
        )
        val configJson = ShareLinkParser.buildConfig(
            profile,
            VpnSettings.effectiveSocksPort(this),
            if (VpnSettings.localProxy(this)) VpnSettings.httpPort(this) else 0,
            0,
            options
        )
        val appUid = android.os.Process.myUid()
        // Раздельное туннелирование в root-режиме: маршрутизация по UID через iptables.
        val splitApps = VpnSettings.splitApps(this)
        val blockUids: List<Int>
        val allowUids: List<Int>
        when (VpnSettings.splitMode(this)) {
            VpnSettings.SPLIT_MODE_BLOCK -> {
                blockUids = splitApps.mapNotNull { uidOf(it) }
                allowUids = emptyList()
                ConnectionLog.log(this, "Split: не пускаем в VPN " + blockUids.size + " приложений")
            }
            VpnSettings.SPLIT_MODE_ALLOW -> {
                blockUids = emptyList()
                allowUids = splitApps.mapNotNull { uidOf(it) }
                ConnectionLog.log(this, "Split: пускаем через VPN " + allowUids.size + " приложений")
            }
            VpnSettings.SPLIT_MODE_RU -> {
                // Авто-режим: российские приложения идут напрямую (RETURN до редиректа).
                blockUids = RuBypassList.installedUids(this)
                allowUids = emptyList()
                if (blockUids.isNotEmpty()) {
                    ConnectionLog.log(
                        this,
                        "Сплит «Авто: российские»: в обход VPN " + blockUids.size + " приложений"
                    )
                }
            }
            else -> {
                blockUids = emptyList()
                allowUids = emptyList()
            }
        }
        val applied = RootManager.applyRedirects(
            ROOT_TCP_PORT, ROOT_DNS_PORT, appUid, VpnSettings.bypassLan(this),
            blockUids, allowUids
        )
        if (!applied) {
            ConnectionLog.log(this, "Ошибка: не удалось применить iptables-правила. " + RootManager.lastError.take(250))
            updateState(STATE_DISCONNECTED, getString(R.string.toast_root_unavailable))
            stopTunnel()
            return
        }
        ConnectionLog.log(this, "Root-режим: iptables REDIRECT tcp->$ROOT_TCP_PORT, dns->$ROOT_DNS_PORT")
        try {
            runCore(profile, -1, 0, configJson) { p ->
                ShareLinkParser.buildConfig(
                    p,
                    VpnSettings.effectiveSocksPort(this),
                    if (VpnSettings.localProxy(this)) VpnSettings.httpPort(this) else 0,
                    0,
                    options
                )
            }
        } finally {
            RootManager.removeRedirects()
            ConnectionLog.log(this, "Root-режим: правила iptables сняты")
        }
    }

    /** UID приложения по пакету; null, если приложение не найдено/деинсталлировано. */
    private fun uidOf(packageName: String): Int? = try {
        val uid = packageManager.getPackageUid(packageName, 0)
        if (uid > 0) uid else null
    } catch (_: Exception) {
        null
    }

    private fun runProxyTunnel(config: VpnConfig) {
        val profile = resolveProfile(config)
        if (profile == null) {
            stopTunnel()
            return
        }
        runCore(
            profile,
            tunFd = -1,
            tunMtu = 0
        )
    }

    private fun runTunnel(vpnInterface: ParcelFileDescriptor, config: VpnConfig) {
        if (config.mode == VpnConfig.MODE_XRAY) {
            runCoreTunnel(vpnInterface, config)
            return
        }
        val profile = resolveProfile(config)
        if (profile == null) {
            stopTunnel()
            return
        }
        val output = FileOutputStream(vpnInterface.fileDescriptor)
        val input = FileInputStream(vpnInterface.fileDescriptor)
        val tunWriter = TunWriter { packet ->
            synchronized(output) {
                output.write(packet, 0, packet.size)
                output.flush()
            }
        }
        val factory = BuiltinCore.factory(this, profile)
        val tcp = TcpStack(factory, tunWriter)
        val udp = UdpRelay(factory, tunWriter)
        tcpStack = tcp
        udpRelay = udp
        updateState(STATE_CONNECTED)
        try {
            val buffer = ByteArray(MAX_PACKET_SIZE)
            while (running.get()) {
                val length = input.read(buffer)
                if (length < 0) break
                if (length < 20) continue
                dispatchPacket(buffer, length, tcp, udp)
            }
        } catch (e: IOException) {
            if (running.get()) Log.e(TAG, "Tunnel read failed", e)
        } finally {
            tcp.shutdown()
            udp.shutdown()
            factory.shutdown()
            stopTunnel()
        }
    }

    private fun runCoreTunnel(vpnInterface: ParcelFileDescriptor, config: VpnConfig) {
        val profile = resolveProfile(config)
        if (profile == null) {
            stopTunnel()
            return
        }
        runCore(
            profile,
            tunFd = vpnInterface.fd,
            tunMtu = VpnSettings.mtu(this)
        )
    }

    /** Применяет выбранный режим потребления ресурсов к параметрам ядра. */
    private fun adjustedCoreOptions(): CoreOptions {
        val base = VpnSettings.coreOptions(this)
        val opts = when (VpnSettings.resourceMode(this)) {
            VpnSettings.RESOURCE_MODE_BATTERY -> base.copy(
                muxEnabled = true,
                muxConcurrency = 1,
                logLevel = "error",
                sniffingEnabled = false
            )
            VpnSettings.RESOURCE_MODE_TRAFFIC -> base.copy(
                muxEnabled = true,
                muxConcurrency = 8,
                logLevel = "warning",
                sniffingEnabled = true,
                routeOnly = true
            )
            else -> base
        }
        // Access-лог ядра пишем в файл, чтобы приложение считало заблокированную рекламу.
        return opts.copy(accessLogPath = java.io.File(filesDir, "xray_access.log").absolutePath)
    }

    private fun runCore(
        profile: XrayProfile,
        tunFd: Int,
        tunMtu: Int,
        configJson: String? = null,
        jsonBuilder: ((XrayProfile) -> String)? = null
    ) {
        var activeProfile = profile
        var coreJson = configJson
            ?: jsonBuilder?.invoke(activeProfile)
            ?: ShareLinkParser.buildConfig(
                activeProfile,
                VpnSettings.effectiveSocksPort(this),
                if (VpnSettings.localProxy(this)) VpnSettings.httpPort(this) else 0,
                tunMtu,
                adjustedCoreOptions()
            )
        var attempts = 0
        try {
            while (running.get()) {
                var coreMessage: String? = null
                val started = XrayCoreManager.start(
                    applicationContext,
                    coreJson,
                    tunFd
                ) { _, message ->
                    coreMessage = message
                    updateState(STATE_CONNECTING, message)
                }
                if (!started) {
                    val reason = coreMessage ?: XrayCoreManager.lastStatusMessage
                    val text = getString(R.string.vpn_error_core_start)
                    ConnectionLog.log(this, "Ошибка запуска ядра: ${reason ?: "неизвестно"}")
                    updateState(STATE_DISCONNECTED, if (reason.isNullOrBlank()) text else text + "\n" + reason)
                    stopTunnel()
                    return
                }
                ConnectionLog.log(
                    this,
                    if (attempts == 0) "Ядро запущено (${activeProfile.address}:${activeProfile.port})"
                    else "Ядро перезапущено (попытка $attempts)"
                )
                updateState(STATE_CONNECTED)
                // Ждём: либо пользователь нажал стоп (running=false), либо ядро упало.
                while (running.get() && XrayCoreManager.isRunning()) {
                    Thread.sleep(1000)
                }
                if (!running.get()) return // обычная остановка, finally всё закроет
                ConnectionLog.log(this, "Ядро остановилось неожиданно")
                XrayCoreManager.stop()
                // 4.8: адаптивный транспорт — прежде чем ретраить или умирать,
                // пробуем другой живой профиль (Reality → TLS → Shadowsocks).
                if (VpnSettings.transportAutoSwitch(this)) {
                    val profiles = ProfileStorage.fromJson(VpnConfigStore.load(this).profilesJson)
                    val alt = TransportEngine.bestAlternative(profiles, activeProfile)
                    if (alt != null) {
                        val idx = profiles.indexOf(alt)
                        if (idx >= 0) {
                            val cfg = VpnConfigStore.load(this)
                            VpnConfigStore.save(this, cfg.copy(selectedProfile = idx))
                        }
                        activeProfile = alt
                        coreJson = jsonBuilder?.invoke(alt)
                            ?: ShareLinkParser.buildConfig(
                                alt,
                                VpnSettings.effectiveSocksPort(this),
                                if (VpnSettings.localProxy(this)) VpnSettings.httpPort(this) else 0,
                                tunMtu,
                                adjustedCoreOptions()
                            )
                        attempts = 0
                        ConnectionLog.log(
                            this,
                            "Адаптивный транспорт: переезд на ${alt.protocol} ${alt.address}:${alt.port}"
                        )
                        updateState(STATE_CONNECTING, getString(R.string.status_reconnecting))
                        Thread.sleep(1500)
                        continue
                    }
                    ConnectionLog.log(this, "Адаптивный транспорт: живых альтернатив нет")
                }
                if (VpnSettings.autoReconnect(this) && attempts < 2) {
                    attempts++
                    updateState(STATE_CONNECTING, getString(R.string.status_reconnecting))
                    ConnectionLog.log(this, "Автопереподключение (попытка $attempts)")
                    Thread.sleep(2000)
                    continue
                }
                if (VpnSettings.killSwitch(this)) {
                    // Не закрываем TUN: трафик уходит в никуда и не течёт напрямую.
                    ConnectionLog.log(this, "Kill Switch: трафик заблокирован")
                    updateState(STATE_DISCONNECTED, getString(R.string.kill_switch_active))
                    parkBlocked()
                    return
                }
                stopTunnel()
                return
            }
        } finally {
            stopTunnel()
        }
    }

    /** Держит TUN-интерфейс открытым без пересылки: утечки трафика нет, пока не нажали стоп. */
    private fun parkBlocked() {
        try {
            while (running.get()) {
                Thread.sleep(1000)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /** Периодически считает байты TUN-интерфейса и копит статистику по дням. */
    private fun startTrafficSampler() {
        stopTrafficSampler()
        lastSampleRx = 0
        lastSampleTx = 0
        TrafficStatsStore.prune(this)
        trafficThread = Thread {
            // TrafficStats по UID надёжнее чтения /sys/class/net,
            // которое на ряде устройств запрещено SELinux.
            val viaUid = uidBytes() != null
            while (running.get()) {
                try {
                    val totals = if (viaUid) uidBytes() else tunBytes()
                    if (totals != null) {
                        val (rx, tx) = totals
                        if (lastSampleRx > 0 && rx >= lastSampleRx && tx >= lastSampleTx) {
                            TrafficStatsStore.add(this, rx - lastSampleRx, tx - lastSampleTx)
                        }
                        lastSampleRx = rx
                        lastSampleTx = tx
                    }
                } catch (_: Exception) {
                }
                try {
                    Thread.sleep(5000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply { name = "vbrowser-traffic"; start() }
    }

    private fun stopTrafficSampler() {
        trafficThread?.interrupt()
        trafficThread = null
    }

    /** Счётчики трафика приложения: ядро VPN работает в нашем процессе,
     *  поэтому per-UID статистика точно отражает проксируемый трафик. */
    private fun uidBytes(): Pair<Long, Long>? {
        val rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
        val tx = android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid())
        if (rx < 0 || tx < 0) return null
        return rx to tx
    }

    private fun tunBytes(): Pair<Long, Long>? {
        val dir = java.io.File("/sys/class/net")
        val interfaces = dir.listFiles() ?: return null
        for (iface in interfaces) {
            if (!iface.name.startsWith("tun")) continue
            val rx = java.io.File(iface, "statistics/rx_bytes").readText().trim().toLongOrNull()
                ?: continue
            val tx = java.io.File(iface, "statistics/tx_bytes").readText().trim().toLongOrNull()
                ?: continue
            return rx to tx
        }
        return null
    }

    private fun runWireguardTunnel(profile: XrayProfile) {
        try {
            val backend = GoBackend(this)
            val tunnel = object : Tunnel {
                override fun getName(): String = "astra-wg"
                override fun onStateChange(newState: Tunnel.State) {}
            }
            val wgConfig = Config.parse(profile.wireguardIni.byteInputStream())
            backend.setState(tunnel, Tunnel.State.UP, wgConfig)
            wgBackend = backend
            wgTunnel = tunnel
            ConnectionLog.log(this, "WireGuard подключён: ${profile.address}:${profile.port}")
            updateState(STATE_CONNECTED)
            while (running.get()) {
                Thread.sleep(1000)
            }
        } catch (e: Exception) {
            ConnectionLog.log(this, "Ошибка WireGuard: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            stopTunnel()
        }
    }

    private fun resolveProfile(config: VpnConfig): XrayProfile? {
        val stored = ProfileStorage.fromJson(config.profilesJson)
        if (stored.isNotEmpty()) {
            return stored.getOrNull(config.selectedProfile) ?: stored.first()
        }
        val link = config.xrayLink.trim()
        if (link.isEmpty()) {
            updateState(STATE_DISCONNECTED, getString(R.string.vpn_error_empty_link))
            return null
        }
        val profiles = if (link.startsWith("http://", true) || link.startsWith("https://", true)) {
            SubscriptionFetcher.fetch(link)
        } else {
            ShareLinkParser.parseAuto(link)
        }
        if (profiles.isEmpty()) {
            updateState(STATE_DISCONNECTED, getString(R.string.vpn_error_invalid_link))
        }
        return profiles.firstOrNull()
    }

    private fun dispatchPacket(buffer: ByteArray, length: Int, tcp: TcpStack, udp: UdpRelay) {
        if ((buffer[0].toInt() ushr 4) and 0x0F != 4) return
        val packet = Ip4Packet(buffer, length)
        when (packet.protocol) {
            PROTOCOL_TCP -> tcp.handleClientPacket(packet, TcpSegment(buffer, packet.transportOffset, packet.transportLength))
            PROTOCOL_UDP -> udp.handleClientPacket(packet, UdpSegment(buffer, packet.transportOffset, packet.transportLength))
        }
    }

    private fun stopTunnel() {
        val wasRunning = running.getAndSet(false)
        val wgBackendToStop = wgBackend
        val wgTunnelToStop = wgTunnel
        wgBackend = null
        wgTunnel = null
        if (wgBackendToStop != null && wgTunnelToStop != null) {
            Thread {
                runCatching { wgBackendToStop.setState(wgTunnelToStop, Tunnel.State.DOWN, null) }
            }.start()
        }
        stopTrafficSampler()
        tcpStack?.shutdown()
        udpRelay?.shutdown()
        XrayCoreManager.stop()
        val vpnInterface = tunnelInterface
        tunnelInterface = null
        try {
            vpnInterface?.close()
        } catch (_: IOException) {
        }
        if (wasRunning) {
            ConnectionLog.log(this, "Туннель остановлен")
            updateState(STATE_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateState(state: String, message: String? = null) {
        val intent = Intent(ACTION_STATE_CHANGED)
            .setPackage(packageName)
            .putExtra(EXTRA_STATE, state)
            .putExtra(EXTRA_MESSAGE, message)
        sendBroadcast(intent)
    }

    companion object {
        private const val TAG = "VpnTunnelService"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "vbrowser_vpn"
        private const val MAX_PACKET_SIZE = 65535

        const val ACTION_START = "com.vbrowser.vpnclient.vpn.action.START"
        const val EXTRA_DNS_ONLY = "com.vbrowser.vpnclient.vpn.extra.DNS_ONLY"
        const val ROOT_TCP_PORT = 10811
        const val ROOT_DNS_PORT = 10812
        const val ACTION_STOP = "com.vbrowser.vpnclient.vpn.action.STOP"
        const val ACTION_STATE_CHANGED = "com.vbrowser.vpnclient.vpn.action.STATE_CHANGED"
        const val EXTRA_STATE = "state"
        const val EXTRA_MESSAGE = "message"

        const val STATE_CONNECTING = "connecting"
        const val STATE_CONNECTED = "connected"
        const val STATE_DISCONNECTED = "disconnected"
    }
}
