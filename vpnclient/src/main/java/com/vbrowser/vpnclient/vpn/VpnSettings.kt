package com.vbrowser.vpnclient.vpn

import android.content.Context

object VpnSettings {
    private const val PREFS_NAME = "xvpn_settings"

    // Interface
    private const val KEY_SHOW_SPEED = "show_speed"
    private const val KEY_CONFIRM_DELETE = "confirm_delete"
    private const val KEY_TWO_COLUMN = "two_column_profiles"
    private const val KEY_SHOW_ALL_TAB = "show_all_tab"
    private const val KEY_GLASS_ACCENT = "glass_accent"
    private const val KEY_LANGUAGE = "language"

    // Network
    private const val KEY_RUN_MODE = "run_mode"
    private const val KEY_USE_IPV6 = "use_ipv6"
    private const val KEY_PREFER_IPV6 = "prefer_ipv6"
    private const val KEY_LOCAL_DNS = "local_dns"
    private const val KEY_FAKEDNS = "fakedns"
    private const val KEY_VPN_DNS = "vpn_dns"
    private const val KEY_BYPASS_LAN = "bypass_lan"
    private const val KEY_TUN_ADDRESS = "tun_address"
    private const val KEY_MTU = "tun_mtu"

    // Core
    private const val KEY_ENGINE = "engine"
    private const val KEY_SNIFFING = "sniffing"
    private const val KEY_ROUTE_ONLY = "route_only"
    private const val KEY_LOCAL_PROXY = "local_proxy"
    private const val KEY_ALLOW_LAN = "allow_lan"
    private const val KEY_DYNAMIC_PORT = "dynamic_port"
    private const val KEY_SOCKS_PORT = "socks_port"
    private const val KEY_HTTP_PORT = "http_port"
    private const val KEY_PROXY_USER = "proxy_user"
    private const val KEY_PROXY_PASSWORD = "proxy_password"
    private const val KEY_SOCKS_UDP = "socks_udp"
    private const val KEY_REMOTE_DNS = "remote_dns"
    private const val KEY_DIRECT_DNS = "direct_dns"
    private const val KEY_LOG_LEVEL = "log_level"
    private const val KEY_DOMAIN_STRATEGY = "domain_strategy"
    private const val KEY_MUX_ENABLED = "mux_enabled"
    private const val KEY_MUX_CONCURRENCY = "mux_concurrency"
    private const val KEY_FRAGMENT_ENABLED = "fragment_enabled"
    private const val KEY_FRAGMENT_PACKETS = "fragment_packets"
    private const val KEY_FRAGMENT_LENGTH = "fragment_length"
    private const val KEY_FRAGMENT_INTERVAL = "fragment_interval"

    // Advanced
    private const val KEY_BOOT_CONNECT = "boot_connect"
    private const val KEY_SPLIT_MODE = "split_mode"
    private const val KEY_RESOURCE_MODE = "resource_mode"
    private const val KEY_SPLIT_APPS = "split_apps"
    private const val KEY_AUTO_CONNECT = "auto_connect"
    private const val KEY_CONNECTED_AT = "connected_at"
    private const val KEY_AUTO_BEST = "auto_best"
    private const val KEY_AUTO_RECONNECT = "auto_reconnect"
    private const val KEY_KILL_SWITCH = "kill_switch"
    private const val KEY_TRANSPORT_SWITCH = "transport_auto_switch"
    private const val KEY_SORT_MODE = "sort_mode"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_LIMIT_NOTIFIED = "limit_notified"
    private const val KEY_AD_BLOCK = "ad_block_enabled"
    private const val KEY_DNS_ONLY_MODE = "dns_only_mode"
    private const val KEY_ROOT_MODE = "root_mode"

    const val DEFAULT_MTU = 1500
    const val DEFAULT_SOCKS_PORT = 10808
    const val DEFAULT_HTTP_PORT = 10809
    const val DEFAULT_TUN_ADDRESS = "10.111.0.2"
    const val DEFAULT_VPN_DNS = "1.1.1.1, 8.8.8.8"
    const val DEFAULT_REMOTE_DNS = "1.1.1.1"
    const val DEFAULT_DIRECT_DNS = "8.8.8.8"

    const val RUN_MODE_VPN = "vpn"
    const val RUN_MODE_PROXY = "proxy"

    const val ENGINE_XRAY = "xray"
    const val ENGINE_BUILTIN = "builtin"
    const val SPLIT_MODE_OFF = "off"
    const val SPLIT_MODE_BLOCK = "block"
    const val SPLIT_MODE_ALLOW = "allow"
    /** Авто: российские приложения (RuBypassList) всегда в обход VPN. */
    const val SPLIT_MODE_RU = "ru"
    const val RESOURCE_MODE_PERFORMANCE = "performance"
    const val RESOURCE_MODE_BATTERY = "battery"
    const val RESOURCE_MODE_TRAFFIC = "traffic"

    // ---------- Interface ----------
    fun showSpeed(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_SPEED, false)
    fun setShowSpeed(context: Context, v: Boolean) = put(context, KEY_SHOW_SPEED, v)

    fun confirmDelete(context: Context): Boolean = prefs(context).getBoolean(KEY_CONFIRM_DELETE, true)
    fun setConfirmDelete(context: Context, v: Boolean) = put(context, KEY_CONFIRM_DELETE, v)

    fun twoColumn(context: Context): Boolean = prefs(context).getBoolean(KEY_TWO_COLUMN, false)
    fun setTwoColumn(context: Context, v: Boolean) = put(context, KEY_TWO_COLUMN, v)

    fun showAllTab(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_ALL_TAB, true)
    fun setShowAllTab(context: Context, v: Boolean) = put(context, KEY_SHOW_ALL_TAB, v)

    fun glassAccent(context: Context): Boolean = prefs(context).getBoolean(KEY_GLASS_ACCENT, false)
    fun setGlassAccent(context: Context, v: Boolean) = put(context, KEY_GLASS_ACCENT, v)

    fun language(context: Context): String = prefs(context).getString(KEY_LANGUAGE, "system") ?: "system"
    fun setLanguage(context: Context, v: String) = put(context, KEY_LANGUAGE, v)

    // ---------- Network ----------
    fun runMode(context: Context): String = prefs(context).getString(KEY_RUN_MODE, RUN_MODE_VPN) ?: RUN_MODE_VPN
    fun setRunMode(context: Context, v: String) = put(context, KEY_RUN_MODE, v)

    fun useIpv6(context: Context): Boolean = prefs(context).getBoolean(KEY_USE_IPV6, false)
    fun setUseIpv6(context: Context, v: Boolean) = put(context, KEY_USE_IPV6, v)

    fun preferIpv6(context: Context): Boolean = prefs(context).getBoolean(KEY_PREFER_IPV6, false)
    fun setPreferIpv6(context: Context, v: Boolean) = put(context, KEY_PREFER_IPV6, v)

    fun localDns(context: Context): Boolean = prefs(context).getBoolean(KEY_LOCAL_DNS, false)
    fun setLocalDns(context: Context, v: Boolean) = put(context, KEY_LOCAL_DNS, v)

    fun fakeDns(context: Context): Boolean = prefs(context).getBoolean(KEY_FAKEDNS, false)
    fun setFakeDns(context: Context, v: Boolean) = put(context, KEY_FAKEDNS, v)

    fun vpnDns(context: Context): String =
        prefs(context).getString(KEY_VPN_DNS, DEFAULT_VPN_DNS).orEmpty().ifBlank { DEFAULT_VPN_DNS }

    fun setVpnDns(context: Context, v: String) = put(context, KEY_VPN_DNS, v.trim())

    fun bypassLan(context: Context): Boolean = prefs(context).getBoolean(KEY_BYPASS_LAN, true)
    fun setBypassLan(context: Context, v: Boolean) = put(context, KEY_BYPASS_LAN, v)

    fun tunAddress(context: Context): String =
        prefs(context).getString(KEY_TUN_ADDRESS, DEFAULT_TUN_ADDRESS).orEmpty().ifBlank { DEFAULT_TUN_ADDRESS }

    fun setTunAddress(context: Context, v: String) = put(context, KEY_TUN_ADDRESS, v.trim())

    fun mtu(context: Context): Int = prefs(context).getInt(KEY_MTU, DEFAULT_MTU).coerceIn(1200, 9000)
    fun setMtu(context: Context, value: Int) = put(context, KEY_MTU, value.coerceIn(1200, 9000))

    // ---------- Core ----------
    fun engine(context: Context): String = prefs(context).getString(KEY_ENGINE, ENGINE_XRAY) ?: ENGINE_XRAY
    fun setEngine(context: Context, v: String) = put(context, KEY_ENGINE, v)

    fun sniffing(context: Context): Boolean = prefs(context).getBoolean(KEY_SNIFFING, true)
    fun setSniffing(context: Context, v: Boolean) = put(context, KEY_SNIFFING, v)

    fun routeOnly(context: Context): Boolean = prefs(context).getBoolean(KEY_ROUTE_ONLY, false)
    fun setRouteOnly(context: Context, v: Boolean) = put(context, KEY_ROUTE_ONLY, v)

    fun localProxy(context: Context): Boolean = prefs(context).getBoolean(KEY_LOCAL_PROXY, true)
    fun setLocalProxy(context: Context, v: Boolean) = put(context, KEY_LOCAL_PROXY, v)

    fun allowLan(context: Context): Boolean = prefs(context).getBoolean(KEY_ALLOW_LAN, false)
    fun setAllowLan(context: Context, v: Boolean) = put(context, KEY_ALLOW_LAN, v)

    fun dynamicPort(context: Context): Boolean = prefs(context).getBoolean(KEY_DYNAMIC_PORT, false)
    fun setDynamicPort(context: Context, v: Boolean) = put(context, KEY_DYNAMIC_PORT, v)

    fun socksPort(context: Context): Int =
        prefs(context).getInt(KEY_SOCKS_PORT, DEFAULT_SOCKS_PORT).coerceIn(1024, 65535)

    fun setSocksPort(context: Context, value: Int) = put(context, KEY_SOCKS_PORT, value.coerceIn(1024, 65535))

    fun httpPort(context: Context): Int =
        prefs(context).getInt(KEY_HTTP_PORT, DEFAULT_HTTP_PORT).coerceIn(1024, 65535)

    fun setHttpPort(context: Context, value: Int) = put(context, KEY_HTTP_PORT, value.coerceIn(1024, 65535))

    fun effectiveSocksPort(context: Context): Int = if (dynamicPort(context)) {
        (20000..45000).random()
    } else {
        socksPort(context)
    }

    fun proxyUser(context: Context): String = prefs(context).getString(KEY_PROXY_USER, "").orEmpty()
    fun setProxyUser(context: Context, v: String) = put(context, KEY_PROXY_USER, v.trim())

    fun proxyPassword(context: Context): String = prefs(context).getString(KEY_PROXY_PASSWORD, "").orEmpty()
    fun setProxyPassword(context: Context, v: String) = put(context, KEY_PROXY_PASSWORD, v.trim())

    fun socksUdp(context: Context): Boolean = prefs(context).getBoolean(KEY_SOCKS_UDP, true)
    fun setSocksUdp(context: Context, v: Boolean) = put(context, KEY_SOCKS_UDP, v)

    fun remoteDns(context: Context): String =
        prefs(context).getString(KEY_REMOTE_DNS, DEFAULT_REMOTE_DNS).orEmpty().ifBlank { DEFAULT_REMOTE_DNS }

    fun setRemoteDns(context: Context, v: String) = put(context, KEY_REMOTE_DNS, v.trim())

    fun directDns(context: Context): String =
        prefs(context).getString(KEY_DIRECT_DNS, DEFAULT_DIRECT_DNS).orEmpty().ifBlank { DEFAULT_DIRECT_DNS }

    fun setDirectDns(context: Context, v: String) = put(context, KEY_DIRECT_DNS, v.trim())

    fun logLevel(context: Context): String = prefs(context).getString(KEY_LOG_LEVEL, "warning") ?: "warning"
    fun setLogLevel(context: Context, v: String) = put(context, KEY_LOG_LEVEL, v)

    fun domainStrategy(context: Context): String =
        prefs(context).getString(KEY_DOMAIN_STRATEGY, "AsIs") ?: "AsIs"

    fun setDomainStrategy(context: Context, v: String) = put(context, KEY_DOMAIN_STRATEGY, v)

    fun muxEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_MUX_ENABLED, false)
    fun setMuxEnabled(context: Context, v: Boolean) = put(context, KEY_MUX_ENABLED, v)

    fun muxConcurrency(context: Context): Int = prefs(context).getInt(KEY_MUX_CONCURRENCY, 8).coerceIn(1, 128)
    fun setMuxConcurrency(context: Context, v: Int) = put(context, KEY_MUX_CONCURRENCY, v.coerceIn(1, 128))

    fun fragmentEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_FRAGMENT_ENABLED, false)
    fun setFragmentEnabled(context: Context, v: Boolean) = put(context, KEY_FRAGMENT_ENABLED, v)

    fun fragmentPackets(context: Context): String =
        prefs(context).getString(KEY_FRAGMENT_PACKETS, "10-20").orEmpty().ifBlank { "10-20" }

    fun setFragmentPackets(context: Context, v: String) = put(context, KEY_FRAGMENT_PACKETS, v.trim())

    fun fragmentLength(context: Context): String =
        prefs(context).getString(KEY_FRAGMENT_LENGTH, "100-200").orEmpty().ifBlank { "100-200" }

    fun setFragmentLength(context: Context, v: String) = put(context, KEY_FRAGMENT_LENGTH, v.trim())

    fun fragmentInterval(context: Context): String =
        prefs(context).getString(KEY_FRAGMENT_INTERVAL, "10-20").orEmpty().ifBlank { "10-20" }

    fun setFragmentInterval(context: Context, v: String) = put(context, KEY_FRAGMENT_INTERVAL, v.trim())

    // ---------- Advanced ----------
    fun bootConnect(context: Context): Boolean = prefs(context).getBoolean(KEY_BOOT_CONNECT, false)
    fun setBootConnect(context: Context, v: Boolean) = put(context, KEY_BOOT_CONNECT, v)

    fun resourceMode(context: Context): String =
        prefs(context).getString(KEY_RESOURCE_MODE, RESOURCE_MODE_PERFORMANCE)
            ?: RESOURCE_MODE_PERFORMANCE

    fun setResourceMode(context: Context, v: String) = put(context, KEY_RESOURCE_MODE, v)

    fun splitMode(context: Context): String =
        prefs(context).getString(KEY_SPLIT_MODE, SPLIT_MODE_OFF) ?: SPLIT_MODE_OFF

    fun setSplitMode(context: Context, v: String) = put(context, KEY_SPLIT_MODE, v)

    fun splitApps(context: Context): Set<String> =
        (prefs(context).getString(KEY_SPLIT_APPS, "") ?: "")
            .split(',', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    fun setSplitApps(context: Context, apps: Set<String>) =
        put(context, KEY_SPLIT_APPS, apps.joinToString(","))

    fun autoConnect(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_CONNECT, false)
    fun setAutoConnect(context: Context, v: Boolean) = put(context, KEY_AUTO_CONNECT, v)

    fun connectedAt(context: Context): Long = prefs(context).getLong(KEY_CONNECTED_AT, 0L)
    fun setConnectedAt(context: Context, v: Long) = put(context, KEY_CONNECTED_AT, v)

    fun autoBest(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_BEST, false)
    fun setAutoBest(context: Context, v: Boolean) = put(context, KEY_AUTO_BEST, v)

    fun autoReconnect(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_RECONNECT, true)
    fun setAutoReconnect(context: Context, v: Boolean) = put(context, KEY_AUTO_RECONNECT, v)

    fun killSwitch(context: Context): Boolean = prefs(context).getBoolean(KEY_KILL_SWITCH, false)
    fun setKillSwitch(context: Context, v: Boolean) = put(context, KEY_KILL_SWITCH, v)

    /** 4.8: адаптивный транспорт — авто-переезд на живой профиль при блокировке. */
    fun transportAutoSwitch(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TRANSPORT_SWITCH, true)

    fun setTransportAutoSwitch(context: Context, v: Boolean) =
        put(context, KEY_TRANSPORT_SWITCH, v)

    const val SORT_DEFAULT = "default"
    const val SORT_NAME = "name"
    const val SORT_PING = "ping"

    fun sortMode(context: Context): String =
        prefs(context).getString(KEY_SORT_MODE, SORT_DEFAULT) ?: SORT_DEFAULT

    fun setSortMode(context: Context, v: String) = put(context, KEY_SORT_MODE, v)

    fun favorites(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()

    /** Переключает избранное; возвращает true, если сервер теперь в избранном. */
    fun toggleFavorite(context: Context, key: String): Boolean {
        val current = favorites(context).toMutableSet()
        val added = if (current.contains(key)) {
            current.remove(key)
            false
        } else {
            current.add(key)
            true
        }
        prefs(context).edit().putStringSet(KEY_FAVORITES, current).apply()
        return added
    }

    fun favoriteKey(address: String, port: Int): String = "$address:$port"

    fun limitNotified(context: Context): Int = prefs(context).getInt(KEY_LIMIT_NOTIFIED, 0)
    fun setLimitNotified(context: Context, v: Int) = put(context, KEY_LIMIT_NOTIFIED, v)

    /** Блокировка рекламы и трекеров на уровне маршрутизации (по умолчанию включена). */
    fun adBlock(context: Context): Boolean = prefs(context).getBoolean(KEY_AD_BLOCK, true)
    fun setAdBlock(context: Context, v: Boolean) = put(context, KEY_AD_BLOCK, v)

    /** Режим «только DNS»: выбранный резолвер работает без VPN-подписки. */
    fun dnsOnlyMode(context: Context): Boolean = prefs(context).getBoolean(KEY_DNS_ONLY_MODE, false)
    fun setDnsOnlyMode(context: Context, v: Boolean) = put(context, KEY_DNS_ONLY_MODE, v)

    /** Root-режим: прозрачное проксирование через su/iptables без VpnService. */
    fun rootMode(context: Context): Boolean = prefs(context).getBoolean(KEY_ROOT_MODE, false)
    fun setRootMode(context: Context, v: Boolean) = put(context, KEY_ROOT_MODE, v)

    data class DnsPreset(
        val label: String,
        val primary: String,
        val secondary: String,
        val note: String,
        val tag: String = ""
    )

    /** Публичные DNS-резолверы для быстрого выбора. tag — метка в скобках перед пунктом. */
    fun dnsPresets(): List<DnsPreset> = listOf(
        DnsPreset("Cloudflare", "1.1.1.1", "1.0.0.1", "быстрый, без цензуры", tag = "быстрый"),
        DnsPreset("Quad9", "9.9.9.9", "149.112.112.112", "для ChatGPT/Gemini, без блокировок", tag = "нейросети"),
        DnsPreset("Comss.one", "83.220.169.155", "212.109.195.93", "доступ к сервисам, ушедшим из РФ (ChatGPT, Copilot и др.), работает без VPN", tag = "нерезиденты"),
        DnsPreset("Xbox DNS", "104.194.8.36", "104.194.8.37", "альтернатива для нерезидентов", tag = "нерезиденты"),
        DnsPreset("dns0.eu", "193.110.81.0", "185.253.5.0", "Европа, без логов"),
        DnsPreset("DNS4EU", "86.54.11.1", "86.54.11.201", "Европа, защитный"),
        DnsPreset("DNS.Watch", "84.200.69.80", "84.200.69.81", "без цензуры"),
        DnsPreset("NextDNS", "45.90.28.0", "45.90.30.0", "anycast, без фильтров по умолчанию"),
        DnsPreset("Google", "8.8.8.8", "8.8.4.4", "классика"),
        DnsPreset("AdGuard", "94.140.14.14", "94.140.15.15", "блокирует рекламу", tag = "реклама"),
        DnsPreset("OpenDNS", "208.67.222.222", "208.67.220.220", "Cisco"),
        DnsPreset("dns.sb", "185.222.222.222", "45.11.45.11", "без цензуры"),
        DnsPreset("Mullvad", "194.242.2.2", "194.242.2.3", "без логов"),
        DnsPreset("ControlD", "76.76.2.0", "76.76.10.0", "без фильтров"),
        DnsPreset("Яндекс", "77.88.8.8", "77.88.8.1", "российский резолвер", tag = "RU")
    )

    /** Собирает опции ядра из настроек для генерации конфига Xray. */
    fun coreOptions(context: Context): CoreOptions = CoreOptions(
        logLevel = logLevel(context),
        sniffingEnabled = sniffing(context),
        routeOnly = routeOnly(context),
        fakeDns = fakeDns(context),
        queryStrategy = when {
            preferIpv6(context) -> "UseIPv6"
            else -> "UseIPv4"
        },
        remoteDns = remoteDns(context),
        directDns = directDns(context),
        useLocalDns = localDns(context),
        bypassLan = bypassLan(context),
        domainStrategy = domainStrategy(context),
        socksUdp = socksUdp(context),
        allowLan = allowLan(context),
        proxyUser = proxyUser(context),
        proxyPassword = proxyPassword(context),
        muxEnabled = muxEnabled(context),
        muxConcurrency = muxConcurrency(context),
        fragmentEnabled = fragmentEnabled(context),
        fragmentPackets = fragmentPackets(context),
        fragmentLength = fragmentLength(context),
        fragmentInterval = fragmentInterval(context),
        adBlock = adBlock(context)
    )

    private fun put(context: Context, key: String, value: Boolean) =
        prefs(context).edit().putBoolean(key, value).apply()

    private fun put(context: Context, key: String, value: Int) =
        prefs(context).edit().putInt(key, value).apply()

    private fun put(context: Context, key: String, value: Long) =
        prefs(context).edit().putLong(key, value).apply()

    private fun put(context: Context, key: String, value: String) =
        prefs(context).edit().putString(key, value).apply()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
