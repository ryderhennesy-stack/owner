package com.vbrowser.vpnclient

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.app.DownloadManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.Switch
import com.vbrowser.vpnclient.vpn.ConnectionLog
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.ShareLinkParser
import com.vbrowser.vpnclient.vpn.AdBlockCounter
import com.vbrowser.vpnclient.vpn.SpeedGraphView
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.vbrowser.vpnclient.vpn.VpnSettings
import com.vbrowser.vpnclient.vpn.SubscriptionFetcher
import com.vbrowser.vpnclient.vpn.VpnConfig
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnTunnelService
import com.vbrowser.vpnclient.vpn.AccessChecker
import com.vbrowser.vpnclient.vpn.SpeedTester
import com.vbrowser.vpnclient.vpn.DnsTester
import com.vbrowser.vpnclient.vpn.UpdateChecker
import com.vbrowser.vpnclient.vpn.TrafficStatsStore
import com.vbrowser.vpnclient.vpn.XrayCoreManager
import com.vbrowser.vpnclient.vpn.XrayProfile
import com.vbrowser.vpnclient.vpn.TransportEngine
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var statusMessage: TextView
    private lateinit var uptimeText: TextView
    private lateinit var currentServerText: TextView
    private lateinit var powerButton: PowerOrbView
    private lateinit var reconnectButton: TextView
    private lateinit var serversContainer: LinearLayout
    private lateinit var serversEmpty: TextView
    private lateinit var serversCount: TextView
    private lateinit var speedText: TextView
    private lateinit var autoConnectSwitch: Switch
    private var resRamValue: TextView? = null
    private var resCpuValue: TextView? = null
    private var resTrafficValue: TextView? = null
    private var lastCpuSample: Pair<Long, Long>? = null
    private var currentServerSpeed: TextView? = null
    private var subInfoCard: View? = null
    private var subUrlValue: TextView? = null
    private var subUpdatedValue: TextView? = null
    private var subTrafficRow: View? = null
    private var subTrafficValue: TextView? = null
    private var subExpireRow: View? = null
    private var subExpireValue: TextView? = null
    private var statsTodayValue: TextView? = null
    private var statsWeekValue: TextView? = null
    private var statsMonthValue: TextView? = null
    private val speedResults = HashMap<Int, Double>()
    private var updateDownloadId: Long = -1L
    private var updateReceiver: BroadcastReceiver? = null

    private var currentState: String = VpnTunnelService.STATE_DISCONNECTED
    private var protocolFilter: String? = null
    private var lastRxBytes = -1L
    private var lastTxBytes = -1L
    private var lastSpeedTime = 0L
    private var adsLogOffset = 0L
    private var accessCheckRunId = 0
    private val testExecutor: ExecutorService = Executors.newFixedThreadPool(8)
    private val latencyMap = HashMap<Int, Int>()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var connectedAt = 0L
    private var autoConnectAttempted = false
    private var selectedNavId = R.id.nav_home
    private var lastRenderedState: String? = null

    private lateinit var speedGraph: SpeedGraphView
    private lateinit var adsBlockedText: TextView

    private val uptimeRunnable = object : Runnable {
        override fun run() {
            renderUptime()
            renderSpeed()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    private val resourcesRunnable = object : Runnable {
        override fun run() {
            updateResources()
            renderTrafficStats()
            uiHandler.postDelayed(this, 2000L)
        }
    }

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) startVpnService()
            else toast(getString(R.string.toast_vpn_permission_denied))
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            requestVpnPermission()
        }

    private val fileImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importFromFile(uri)
        }

    private val backupExportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) writeBackup(uri)
        }

    private val backupImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) readBackup(uri)
        }

    private val qrScanLauncher =
        registerForActivityResult(ScanContract()) { result ->
            val text = result.contents?.trim()
            if (!text.isNullOrBlank()) importServers(text)
        }

    private val graphExportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            if (uri != null) writeGraphPng(uri)
        }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val state = intent?.getStringExtra(VpnTunnelService.EXTRA_STATE) ?: return
            val message = intent.getStringExtra(VpnTunnelService.EXTRA_MESSAGE)
            val wasConnected = currentState == VpnTunnelService.STATE_CONNECTED
            currentState = state
            if (state == VpnTunnelService.STATE_CONNECTED && !wasConnected) {
                connectedAt = System.currentTimeMillis()
                prefs().edit().putLong(KEY_CONNECTED_AT, connectedAt).apply()
                // Подключились при открытом приложении: запускаем живой график скорости.
                lastRxBytes = 0
                lastTxBytes = 0
                lastSpeedTime = 0
                uiHandler.removeCallbacks(uptimeRunnable)
                uiHandler.post(uptimeRunnable)
            } else if (state == VpnTunnelService.STATE_DISCONNECTED) {
                connectedAt = 0L
                prefs().edit().remove(KEY_CONNECTED_AT).apply()
                uiHandler.removeCallbacks(uptimeRunnable)
            }
            renderState(message)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyLanguage()
        ThemeKit.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = findViewById<FrameLayout>(R.id.root)
        val bottomNav = findViewById<LinearLayout>(R.id.bottom_nav)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, 0)
            bottomNav.setPadding(
                bottomNav.paddingLeft,
                bottomNav.paddingTop,
                bottomNav.paddingRight,
                bars.bottom + dp(10)
            )
            insets
        }

        // Liquid Glass: размытие фона-авроры (frosted glass) на Android 12+
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                findViewById<View>(R.id.sky)?.setRenderEffect(
                    android.graphics.RenderEffect.createBlurEffect(
                        40f, 40f, android.graphics.Shader.TileMode.CLAMP
                    )
                )
            }
        }

        statusText = findViewById(R.id.status_text)
        statusDot = findViewById(R.id.status_dot)
        statusMessage = findViewById(R.id.status_message)
        uptimeText = findViewById(R.id.uptime_text)
        currentServerText = findViewById(R.id.current_server_text)
        powerButton = findViewById<PowerOrbView>(R.id.power_button).also { btn ->
            val size = ThemeKit.dimension(this, R.attr.themePowerSize)
            if (size > 0) btn.layoutParams = btn.layoutParams.apply {
                width = size
                height = size
            }
        }
        applyThemeLayout()
        reconnectButton = findViewById(R.id.reconnect_button)
        serversContainer = findViewById(R.id.servers_container)
        serversEmpty = findViewById(R.id.servers_empty)
        serversCount = findViewById(R.id.servers_count)
        speedText = findViewById(R.id.speed_text)
        speedGraph = findViewById(R.id.speed_graph)
        speedGraph.downColor = ThemeKit.accent(this)
        speedGraph.upColor = ThemeKit.onSurfaceAlpha(this, 110)
        adsBlockedText = findViewById(R.id.ads_blocked_text)
        autoConnectSwitch = findViewById(R.id.auto_connect_switch)
        resRamValue = findViewById(R.id.res_ram_value)
        resCpuValue = findViewById(R.id.res_cpu_value)
        resTrafficValue = findViewById(R.id.res_traffic_value)
        statsTodayValue = findViewById(R.id.stats_today_value)
        statsWeekValue = findViewById(R.id.stats_week_value)
        statsMonthValue = findViewById(R.id.stats_month_value)
        currentServerSpeed = findViewById(R.id.current_server_speed)
        subInfoCard = findViewById(R.id.sub_info_card)
        subUrlValue = findViewById(R.id.sub_url_value)
        subUpdatedValue = findViewById(R.id.sub_updated_value)
        subTrafficRow = findViewById(R.id.sub_traffic_row)
        subTrafficValue = findViewById(R.id.sub_traffic_value)
        subExpireRow = findViewById(R.id.sub_expire_row)
        subExpireValue = findViewById(R.id.sub_expire_value)
        loadSpeedResults()

        runCatching {
            if (XrayCoreManager.isRunning()) {
                currentState = VpnTunnelService.STATE_CONNECTED
                connectedAt = prefs().getLong(KEY_CONNECTED_AT, 0L)
            }
        }

        powerButton.setOnClickListener {
            if (currentState == VpnTunnelService.STATE_CONNECTED ||
                currentState == VpnTunnelService.STATE_CONNECTING
            ) {
                stopVpn()
            } else if (VpnSettings.autoBest(this)) {
                connectToBestServer()
            } else {
                connect()
            }
        }
        handleToggleIntent(intent)
        if (intent?.action == ACTION_SCAN_QR) launchQrScanner()
        reconnectButton.setOnClickListener {
            stopVpn()
            uiHandler.postDelayed({ connect() }, RECONNECT_DELAY_MS)
        }

        findViewById<View>(R.id.button_add).setOnClickListener { showAddDialog() }
        findViewById<View>(R.id.button_clipboard).setOnClickListener { importFromClipboard() }
        findViewById<View>(R.id.button_import_file).setOnClickListener {
            fileImportLauncher.launch(arrayOf("*/*"))
        }
        findViewById<View>(R.id.button_refresh).setOnClickListener { refreshSubscription() }
        findViewById<View>(R.id.button_test).setOnClickListener { testServers() }
        findViewById<View>(R.id.button_speedtest).setOnClickListener { showSpeedTestDialog() }
        findViewById<View>(R.id.button_dns_check).setOnClickListener { showDnsAccessCheck() }
        findViewById<View>(R.id.button_access_check).setOnClickListener { showAccessCheck() }
        findViewById<View>(R.id.button_dns_auto).setOnClickListener { runDnsAutoSelect() }
        findViewById<View>(R.id.button_scenario_privacy).setOnClickListener {
            applyScenario(SCENARIO_PRIVACY, getString(R.string.scenario_privacy))
        }
        findViewById<View>(R.id.button_scenario_ai).setOnClickListener {
            applyScenario(SCENARIO_AI, getString(R.string.scenario_ai))
        }
        findViewById<View>(R.id.button_scenario_standard).setOnClickListener {
            applyScenario(SCENARIO_STANDARD, getString(R.string.scenario_standard))
        }
        findViewById<View>(R.id.button_backup_export).setOnClickListener {
            backupExportLauncher.launch("astra-vpn-backup.json")
        }
        findViewById<View>(R.id.button_backup_import).setOnClickListener {
            backupImportLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
        }
        findViewById<View>(R.id.button_qr).setOnClickListener { launchQrScanner() }
        findViewById<View>(R.id.button_graph_export).setOnClickListener {
            graphExportLauncher.launch("astra-vpn-graph.png")
        }
        findViewById<View>(R.id.button_best).setOnClickListener { connectToBestServer() }
        findViewById<View>(R.id.mode_perf).setOnClickListener {
            setResourceMode(VpnSettings.RESOURCE_MODE_PERFORMANCE)
        }
        findViewById<View>(R.id.mode_battery).setOnClickListener {
            setResourceMode(VpnSettings.RESOURCE_MODE_BATTERY)
        }
        findViewById<View>(R.id.mode_traffic).setOnClickListener {
            setResourceMode(VpnSettings.RESOURCE_MODE_TRAFFIC)
        }
        renderResourceModes()
        findViewById<View>(R.id.button_diag).setOnClickListener { runDiagnostics() }
        findViewById<View>(R.id.button_channel_check).setOnClickListener { runChannelCheck() }
        findViewById<View>(R.id.button_log).setOnClickListener { showConnectionLog() }
        findViewById<View>(R.id.button_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        // 4.3: быстрый переключатель оформления прямо в шапке
        findViewById<View>(R.id.button_theme)?.setOnClickListener {
            val next = if (ThemeKit.resolved(this) == ThemeKit.MODE_DARK) ThemeKit.MODE_LIGHT else ThemeKit.MODE_DARK
            ThemeKit.setTheme(this, next)
            recreate()
        }

        autoConnectAttempted = savedInstanceState?.getBoolean("autoConnectAttempted") ?: false
        setupBottomNav(savedInstanceState?.getInt("selectedNav", R.id.nav_home) ?: R.id.nav_home)
        setupBellePanel()

        autoConnectSwitch.isChecked = prefs().getBoolean(KEY_AUTO_CONNECT, false)
        val autoTrack = ThemeKit.styleSwitch(this, autoConnectSwitch)
        autoConnectSwitch.setOnCheckedChangeListener { _, checked ->
            ThemeMotion.animateTrack(this, autoConnectSwitch, autoTrack, checked)
            prefs().edit().putBoolean(KEY_AUTO_CONNECT, checked).apply()
        }

        renderState(null)
        renderServers()
        renderSubscriptionInfo()
        maybeAutoUpdateSubscription()
        applyGlassAccent()
        ThemeMotion.pressControls(root)
        ThemeMotion.enter(root.getChildAt(0))
        checkForUpdates(manual = false)
        if (currentState == VpnTunnelService.STATE_CONNECTED) {
            uiHandler.post(uptimeRunnable)
        }
    }

    /** Применяет выбранный язык ко всему приложению (per-app locales). */
    /** Нижняя навигация: Главная / Серверы / Инструменты / Настройки. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("selectedNav", selectedNavId)
        outState.putBoolean("autoConnectAttempted", autoConnectAttempted)
    }

    private fun setupBottomNav(restoredNav: Int) {
        val views = mapOf(
            R.id.nav_home to R.id.scroll,
            R.id.nav_servers to R.id.view_servers,
            R.id.nav_tools to R.id.view_tools,
            R.id.nav_diag to R.id.view_diag
        )
        findViewById<View>(R.id.nav_home).setOnClickListener { selectNavTab(R.id.nav_home, views) }
        findViewById<View>(R.id.nav_servers).setOnClickListener { selectNavTab(R.id.nav_servers, views) }
        findViewById<View>(R.id.nav_tools).setOnClickListener { selectNavTab(R.id.nav_tools, views) }
        findViewById<View>(R.id.nav_diag).setOnClickListener { selectNavTab(R.id.nav_diag, views) }
        findViewById<View>(R.id.nav_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.current_server_card).setOnClickListener {
            selectNavTab(R.id.nav_servers, views)
        }
        findViewById<View>(R.id.button_system_vpn).setOnClickListener {
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) }
                .onFailure { toast(getString(R.string.toast_no_vpn_settings)) }
        }
        selectNavTab(restoredNav.takeIf(views::containsKey) ?: R.id.nav_home, views, animate = false)
    }

    private fun selectNavTab(selectedNav: Int, views: Map<Int, Int>, animate: Boolean = true) {
        val previousNav = selectedNavId
        if (animate && previousNav == selectedNav) return
        selectedNavId = selectedNav
        val moving = animate && previousNav != selectedNav
        val direction = if (views.keys.indexOf(selectedNav) > views.keys.indexOf(previousNav)) 1 else -1
        val layoutDirection = if (window.decorView.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1
        views.forEach { (navId, viewId) ->
            val content = findViewById<View>(viewId)
            if (navId == selectedNav) {
                content.visibility = View.VISIBLE
                if (moving) ThemeMotion.enter(content, horizontal = true, direction = direction * layoutDirection)
            } else {
                ThemeMotion.resetEntry(content)
                content.visibility = View.GONE
            }
        }
        if (selectedNav == R.id.nav_tools) {
            uiHandler.removeCallbacks(resourcesRunnable)
            updateResources()
            renderTrafficStats()
            uiHandler.postDelayed(resourcesRunnable, 2000L)
        } else {
            uiHandler.removeCallbacks(resourcesRunnable)
        }
        if (selectedNav == R.id.nav_servers) maybeAutoPingRefresh()
        val showLabels = ThemeKit.boolean(this, R.attr.themeNavLabels)
        val inactiveColor = ThemeKit.onSurfaceAlpha(this, 0xB3)
        listOf(
            R.id.nav_home,
            R.id.nav_servers,
            R.id.nav_tools,
            R.id.nav_diag,
            R.id.nav_settings
        ).forEach { navId ->
            val isActive = navId == selectedNav
            val container = findViewById<LinearLayout>(navId) ?: return@forEach
            ThemeMotion.selectTab(container, isActive, moving)
            // 4.1: пилюля-подложка за активной вкладкой
            container.background = if (isActive) {
                androidx.core.content.ContextCompat.getDrawable(
                    this,
                    if (ThemeKit.isDark(this)) R.drawable.bg_nav_active_dark else R.drawable.bg_nav_active_light
                )
            } else {
                null
            }
            val icon = container.getChildAt(0) as? ImageView
            val label = container.getChildAt(1) as? TextView
            if (isActive) {
                icon?.setColorFilter(ThemeKit.onAccent(this))
                label?.setTextColor(ThemeKit.onAccent(this))
            } else {
                icon?.setColorFilter(inactiveColor)
                label?.setTextColor(inactiveColor)
            }
            label?.visibility = if (showLabels) View.VISIBLE else View.GONE
        }
    }

    private fun applyLanguage() {
        val lang = VpnSettings.language(this)
        val target = if (lang == "system") {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(lang)
        }
        if (AppCompatDelegate.getApplicationLocales() != target) {
            AppCompatDelegate.setApplicationLocales(target)
        }
    }

    /** Динамические цвета: акцентирует основные кнопки цветом темы. */
    private fun applyGlassAccent() {
        val enabled = VpnSettings.glassAccent(this)
        val accent = if (enabled) android.content.res.ColorStateList.valueOf(ThemeKit.accent(this)) else null
        val textColor = if (enabled) ThemeKit.onAccent(this) else ThemeKit.onSurface(this)
        listOf(
            R.id.button_test,
            R.id.button_speedtest,
            R.id.button_best,
            R.id.button_dns_check,
            R.id.button_dns_auto,
            R.id.button_access_check,
            R.id.button_channel_check,
            R.id.reconnect_button
        ).forEach { id ->
            val view = findViewById<TextView>(id) ?: return@forEach
            // backgroundTintList не портит сам drawable: при выключении динамических
            // цветов кнопки возвращаются к обычному оформлению темы.
            view.backgroundTintList = accent
            view.setTextColor(textColor)
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            stateReceiver,
            IntentFilter(VpnTunnelService.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onResume() {
        if (ThemeKit.needsRecreate(this)) {
            super.onResume()
            recreate()
            return
        }
        super.onResume()
        applyGlassAccent()
        renderSpeed()
        autoConnectSwitch.isChecked = prefs().getBoolean(KEY_AUTO_CONNECT, false)
        maybeAutoConnect()
        maybeAutoCheckUpdates()
        maybeAutoPingRefresh()
    }

    /** Автопроверка обновлений не реже раза в 6 часов — в том числе если процесс висит в памяти. */
    private fun maybeAutoCheckUpdates() {
        val prefs = getSharedPreferences("xvpn_updater", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("last_check", 0) < UPDATE_CHECK_INTERVAL_MS) return
        prefs.edit().putLong("last_check", now).apply()
        checkForUpdates(manual = false)
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(stateReceiver)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(uptimeRunnable)
        uiHandler.removeCallbacks(resourcesRunnable)
        unregisterUpdateReceiver()
    }

    private fun maybeAutoConnect() {
        if (autoConnectAttempted) return
        if (!autoConnectSwitch.isChecked) return
        if (currentState != VpnTunnelService.STATE_DISCONNECTED) return
        if (loadProfiles().isEmpty()) return
        autoConnectAttempted = true
        if (VpnSettings.autoBest(this)) connectToBestServer() else connect()
    }

    /** Раскладочные отличия темы: отступ навигации и размер заголовка. */
    private fun applyThemeLayout() {
        val nav = findViewById<LinearLayout>(R.id.bottom_nav)
        val margin = ThemeKit.dimension(this, R.attr.themeNavMargin)
        if (nav != null && margin >= 0) {
            val lp = nav.layoutParams
            if (lp is FrameLayout.LayoutParams) {
                lp.setMargins(margin, dp(8), margin, margin)
                nav.layoutParams = lp
            } else if (lp is LinearLayout.LayoutParams) {
                if (margin == 0) lp.setMargins(0, 0, 0, 0) else lp.setMargins(margin, dp(8), margin, margin)
                nav.layoutParams = lp
            }
        }
        val title = findViewById<TextView>(R.id.title_text)
        val titleSize = ThemeKit.dimension(this, R.attr.themeTitleSize)
        if (title != null && titleSize > 0) {
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, titleSize.toFloat())
        }
    }

    /** 4.7: выпадающая панель быстрых переключателей в стиле Belle (VPN / Wi-Fi / Тема). */
    private fun setupBellePanel() {
        val panel = findViewById<View>(R.id.belle_panel) ?: return
        val header = findViewById<View>(R.id.title_text)?.parent as? View ?: return
        // Жест: потянуть шапку вниз — панель выдвигается, вверх — убирается
        var downY = 0f
        header.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = e.rawY
                MotionEvent.ACTION_UP -> {
                    val dy = e.rawY - downY
                    if (dy > dp(28)) {
                        showBellePanel(panel, true)
                        v.performClick()
                    } else if (-dy > dp(28)) {
                        showBellePanel(panel, false)
                    }
                }
            }
            false
        }
        header.setOnClickListener { showBellePanel(panel, panel.visibility != View.VISIBLE) }
        findViewById<View>(R.id.tile_vpn)?.setOnClickListener {
            showBellePanel(panel, false)
            powerButton.performClick()
        }
        findViewById<View>(R.id.tile_wifi)?.setOnClickListener {
            showBellePanel(panel, false)
            runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    startActivity(Intent(android.provider.Settings.Panel.ACTION_WIFI))
                } else {
                    startActivity(Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
                }
            }.onFailure { runCatching { startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) } }
        }
        findViewById<View>(R.id.tile_theme)?.setOnClickListener {
            showBellePanel(panel, false)
            findViewById<View>(R.id.button_theme)?.performClick()
        }
    }

    private fun showBellePanel(panel: View, show: Boolean) {
        val animate = ThemeKit.animMs(this) > 0L
        if (show) {
            if (panel.visibility == View.VISIBLE) return
            panel.alpha = 0f
            panel.visibility = View.VISIBLE
            panel.post {
                if (!isFinishing && panel.visibility == View.VISIBLE) {
                    panel.translationY = -panel.height.toFloat() - dp(8)
                    panel.alpha = 1f
                    if (animate) {
                        panel.animate().translationY(0f).setDuration(220L).start()
                    } else {
                        panel.translationY = 0f
                    }
                }
            }
        } else {
            if (panel.visibility != View.VISIBLE) return
            if (animate) {
                panel.animate().translationY(-panel.height.toFloat() - dp(8)).setDuration(180L)
                    .withEndAction {
                        panel.visibility = View.GONE
                        panel.translationY = 0f
                    }.start()
            } else {
                panel.visibility = View.GONE
            }
        }
    }

    /** Виджет: включить/выключить VPN одним нажатием. */
    private fun handleToggleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_TOGGLE_VPN, false) != true) return
        if (currentState == VpnTunnelService.STATE_CONNECTED ||
            currentState == VpnTunnelService.STATE_CONNECTING
        ) {
            stopVpn()
        } else if (VpnSettings.autoBest(this)) {
            connectToBestServer()
        } else {
            connect()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleToggleIntent(intent)
        if (intent?.action == ACTION_SCAN_QR) launchQrScanner()
    }

    private fun connect() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) {
            toast(getString(R.string.toast_no_servers))
            showAddDialog()
            return
        }
        val config = VpnConfigStore.load(this)
        val selectedIndex = config.selectedProfile.coerceIn(0, profiles.size - 1)
        val selectedProfile = profiles[selectedIndex]
        val useBuiltin = VpnSettings.engine(this) == VpnSettings.ENGINE_BUILTIN ||
            selectedProfile.protocol == ShareLinkParser.PROTOCOL_SOCKS5
        VpnConfigStore.save(
            this,
            config.copy(
                mode = if (useBuiltin) VpnConfig.MODE_SOCKS5 else VpnConfig.MODE_XRAY,
                serverHost = if (useBuiltin) selectedProfile.address else config.serverHost,
                serverPort = if (useBuiltin) selectedProfile.port else config.serverPort,
                username = if (useBuiltin) selectedProfile.id else config.username,
                password = if (useBuiltin) selectedProfile.method else config.password,
                xrayLink = config.xrayLink,
                profilesJson = ProfileStorage.toJson(profiles),
                selectedProfile = selectedIndex
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        requestVpnPermission()
    }

    private fun requestVpnPermission() {
        if (VpnSettings.rootMode(this)) {
            startVpnService()
            return
        }
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent == null) {
            startVpnService()
        } else {
            vpnPermissionLauncher.launch(prepareIntent)
        }
    }

    private fun startVpnService() {
        runCatching {
            val intent = Intent(this, VpnTunnelService::class.java)
                .setAction(VpnTunnelService.ACTION_START)
                .putExtra(VpnTunnelService.EXTRA_DNS_ONLY, VpnSettings.dnsOnlyMode(this))
            ContextCompat.startForegroundService(this, intent)
        }.onFailure {
            toast(getString(R.string.toast_start_failed))
        }
        renderState(null)
    }

    private fun stopVpn() {
        val intent = Intent(this, VpnTunnelService::class.java)
            .setAction(VpnTunnelService.ACTION_STOP)
        startService(intent)
    }

    private fun loadProfiles(): List<XrayProfile> {
        val config = VpnConfigStore.load(this)
        val stored = ProfileStorage.fromJson(config.profilesJson)
        if (stored.isNotEmpty()) return stored
        val link = config.xrayLink.trim()
        if (link.isEmpty()) return emptyList()
        return if (link.startsWith("http://", true) || link.startsWith("https://", true)) {
            SubscriptionFetcher.fetch(link)
        } else {
            ShareLinkParser.parseAuto(link)
        }
    }

    private fun showAddDialog() {
        val input = EditText(this)
        input.hint = getString(R.string.add_dialog_hint)
        input.minLines = 3
        input.setSingleLine(false)
        val config = VpnConfigStore.load(this)
        if (config.xrayLink.isNotBlank()) input.setText(config.xrayLink)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.add_dialog_title))
            .setMessage(getString(R.string.add_dialog_message))
            .setView(input)
            .setPositiveButton(getString(R.string.action_add)) { _, _ ->
                val value = input.text.toString().trim()
                if (value.isEmpty()) {
                    toast(getString(R.string.toast_empty_input))
                } else {
                    importServers(value)
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun importFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
        if (text.isNullOrBlank()) {
            toast(getString(R.string.toast_clipboard_empty))
        } else {
            importServers(text)
        }
    }

    private fun importFromFile(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (_: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            toast(getString(R.string.toast_file_empty))
        } else {
            importServers(text)
        }
    }

    private fun importServers(input: String) {
        val isSubscription = input.startsWith("http://", true) || input.startsWith("https://", true)
        if (isSubscription) {
            toast(getString(R.string.toast_fetching))
            Thread {
                val result = SubscriptionFetcher.fetchWithInfo(input)
                runOnUiThread {
                    if (result.profiles.isEmpty()) {
                        toast(getString(R.string.toast_subscription_failed))
                    } else {
                        if (result.userInfo != null) {
                            prefs().edit()
                                .putString(
                                    KEY_SUB_USERINFO,
                                    "${result.userInfo.upload},${result.userInfo.download},${result.userInfo.total},${result.userInfo.expire}"
                                )
                                .apply()
                        }
                        prefs().edit().putLong(KEY_LAST_SUB_UPDATE, System.currentTimeMillis()).apply()
                        saveProfiles(result.profiles, input)
                        renderSubscriptionInfo()
                        toast(getString(R.string.toast_loaded_servers, result.profiles.size))
                    }
                }
            }.start()
        } else {
            val parsed = ShareLinkParser.parseAuto(input)
                .ifEmpty { listOfNotNull(ShareLinkParser.parseWireguardIni(input)) }
            if (parsed.isEmpty()) {
                toast(getString(R.string.toast_parse_failed))
                return
            }
            val existing = loadProfiles()
            val merged = existing + parsed
            saveProfiles(merged, VpnConfigStore.load(this).xrayLink)
            toast(getString(R.string.toast_loaded_servers, parsed.size))
        }
    }

    private fun refreshSubscription() {
        val config = VpnConfigStore.load(this)
        val link = config.xrayLink.trim()
        if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) {
            toast(getString(R.string.toast_no_subscription))
            return
        }
        toast(getString(R.string.toast_fetching))
        Thread {
            val result = SubscriptionFetcher.fetchWithInfo(link)
            runOnUiThread {
                if (result.profiles.isEmpty()) {
                    toast(getString(R.string.toast_subscription_failed))
                } else {
                    if (result.userInfo != null) {
                        prefs().edit()
                            .putString(
                                KEY_SUB_USERINFO,
                                "${result.userInfo.upload},${result.userInfo.download},${result.userInfo.total},${result.userInfo.expire}"
                            )
                            .apply()
                    }
                    prefs().edit().putLong(KEY_LAST_SUB_UPDATE, System.currentTimeMillis()).apply()
                    saveProfiles(result.profiles, link)
                    renderSubscriptionInfo()
                    toast(getString(R.string.toast_loaded_servers, result.profiles.size))
                }
            }
        }.start()
    }

    /** Карточка подписки на вкладке «Серверы»: источник, время обновления, трафик, срок. */
    private fun renderSubscriptionInfo() {
        val card = subInfoCard ?: return
        val link = VpnConfigStore.load(this).xrayLink.trim()
        if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) {
            card.visibility = View.GONE
            return
        }
        card.visibility = View.VISIBLE
        subUrlValue?.text = runCatching { java.net.URL(link).host }.getOrNull() ?: link
        val updated = prefs().getLong(KEY_LAST_SUB_UPDATE, 0L)
        subUpdatedValue?.text = if (updated > 0) {
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                .format(java.util.Date(updated))
        } else {
            getString(R.string.sub_never)
        }
        val parts = prefs().getString(KEY_SUB_USERINFO, "")?.split(",") ?: emptyList()
        val upload = parts.getOrNull(0)?.toLongOrNull() ?: 0L
        val download = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        val total = parts.getOrNull(2)?.toLongOrNull() ?: 0L
        val expire = parts.getOrNull(3)?.toLongOrNull() ?: 0L
        if (total > 0) {
            subTrafficRow?.visibility = View.VISIBLE
            val used = (upload + download).coerceAtLeast(0L)
            val percent = if (total > 0) (used * 100 / total).coerceIn(0, 100) else 0
            subTrafficValue?.text =
                formatBytes(used) + " / " + formatBytes(total) + " (" + percent + "%)"
            val bucket = when {
                percent >= 100 -> 100
                percent >= 80 -> 80
                else -> 0
            }
            if (bucket > prefs().getInt(KEY_LIMIT_NOTIFIED, 0)) {
                prefs().edit().putInt(KEY_LIMIT_NOTIFIED, bucket).apply()
                if (bucket > 0) toast(getString(R.string.sub_limit_warn, percent))
            }
        } else {
            subTrafficRow?.visibility = View.GONE
        }
        if (expire > 0) {
            subExpireRow?.visibility = View.VISIBLE
            subExpireValue?.text = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT)
                .format(java.util.Date(expire * 1000L))
        } else {
            subExpireRow?.visibility = View.GONE
        }
    }

    private fun saveProfiles(profiles: List<XrayProfile>, link: String) {
        val config = VpnConfigStore.load(this)
        val selected = config.selectedProfile.coerceAtMost(profiles.size - 1).coerceAtLeast(0)
        VpnConfigStore.save(
            this,
            config.copy(
                mode = VpnConfig.MODE_XRAY,
                xrayLink = link,
                profilesJson = ProfileStorage.toJson(profiles),
                selectedProfile = selected
            )
        )
        renderServers()
    }

    private fun showSpeedTestDialog() {
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(24), dp(14), dp(24), dp(8))
        }
        val pingValue = TextView(this).apply {
            textSize = 15f
            setTextColor(ThemeKit.onSurface(this@MainActivity))
            text = getString(R.string.speed_ping) + ": " + getString(R.string.speed_measuring)
        }
        val downloadValue = TextView(this).apply {
            textSize = 15f
            setTextColor(ThemeKit.onSurface(this@MainActivity))
            text = getString(R.string.speed_download) + ": " + getString(R.string.speed_measuring)
        }
        val uploadValue = TextView(this).apply {
            textSize = 15f
            setTextColor(ThemeKit.onSurface(this@MainActivity))
            text = getString(R.string.speed_upload) + ": " + getString(R.string.speed_measuring)
        }
        container.addView(pingValue)
        container.addView(downloadValue)
        container.addView(uploadValue)
        val dialog = VpnDialog.Builder(this)
            .setTitle(getString(R.string.button_speedtest))
            .setView(container)
            .setNegativeButton(getString(R.string.action_cancel), null)
            .create()
        dialog.show()
        testExecutor.execute {
            try {
                val useProxy = VpnSettings.localProxy(this)
                val httpPort = VpnSettings.httpPort(this)
                val result = SpeedTester.measureFull(
                    useProxy,
                    httpPort,
                    onPing = { ping ->
                        runOnUiThread {
                            pingValue.text = getString(R.string.speed_ping) + ": " +
                                ping + " " + getString(R.string.speed_ms)
                        }
                    },
                    onDownload = { live ->
                        runOnUiThread {
                            downloadValue.text = getString(R.string.speed_download) + ": " +
                                String.format(Locale.US, "%.1f", live) + " " + getString(R.string.speed_unit)
                        }
                    },
                    onUpload = { live ->
                        runOnUiThread {
                            uploadValue.text = getString(R.string.speed_upload) + ": " +
                                String.format(Locale.US, "%.1f", live) + " " + getString(R.string.speed_unit)
                        }
                    }
                )
                runOnUiThread {
                    if (result.pingMs >= 0) {
                        pingValue.text = getString(R.string.speed_ping) + ": " +
                            result.pingMs + " " + getString(R.string.speed_ms)
                    } else {
                        pingValue.text = getString(R.string.speed_ping) + ": " + getString(R.string.speed_unavailable)
                    }
                    downloadValue.text = getString(R.string.speed_download) + ": " +
                        String.format(Locale.US, "%.1f", result.downloadMbps) + " " + getString(R.string.speed_unit)
                    if (result.uploadMbps > 0) {
                        uploadValue.text = getString(R.string.speed_upload) + ": " +
                            String.format(Locale.US, "%.1f", result.uploadMbps) + " " + getString(R.string.speed_unit)
                    } else {
                        uploadValue.text = getString(R.string.speed_upload) + ": " + getString(R.string.speed_unavailable)
                    }
                    val selected = VpnConfigStore.load(this@MainActivity).selectedProfile
                    if (result.downloadMbps > 0) saveSpeedResult(selected, result.downloadMbps)
                    renderServers()
                    renderCurrentServerSpeed()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    downloadValue.text = getString(R.string.speed_test_failed)
                    toast(getString(R.string.speed_test_failed))
                }
            }
        }
    }

    private fun connectToBestServer() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) {
            toast(getString(R.string.toast_no_servers))
            return
        }
        toast(getString(R.string.toast_testing))
        latencyMap.clear()
        val pending = AtomicInteger(profiles.size)
        var bestIndex = -1
        var bestLatency = Int.MAX_VALUE
        profiles.forEachIndexed { index, profile ->
            testExecutor.execute {
                val latency = serverPing(profile)
                synchronized(this@MainActivity) {
                    if (latency in 1 until bestLatency) {
                        bestLatency = latency
                        bestIndex = index
                    }
                }
                runOnUiThread {
                    latencyMap[index] = latency
                    updateServerRowLatency(index, latency)
                    if (pending.decrementAndGet() == 0) {
                        renderServersCount()
                        if (bestIndex >= 0) {
                            val config = VpnConfigStore.load(this)
                            VpnConfigStore.save(
                                this,
                                config.copy(selectedProfile = bestIndex)
                            )
                            renderServers()
                            toast(getString(R.string.toast_best_found, bestLatency))
                            connect()
                        } else {
                            toast(getString(R.string.toast_best_unavailable))
                        }
                    }
                }
            }
        }
    }

    private fun testServers() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) {
            toast(getString(R.string.toast_no_servers))
            return
        }
        latencyMap.clear()
        toast(getString(R.string.toast_testing))
        val pending = AtomicInteger(profiles.size)
        profiles.forEachIndexed { index, profile ->
            testExecutor.execute {
                val latency = serverPing(profile)
                runOnUiThread {
                    latencyMap[index] = latency
                    updateServerRowLatency(index, latency)
                    if (pending.decrementAndGet() == 0) {
                        renderServersCount()
                    }
                }
            }
        }
    }

    private fun tcpPing(host: String, port: Int): Int = try {
        val start = System.currentTimeMillis()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), PING_TIMEOUT_MS)
        }
        (System.currentTimeMillis() - start).toInt()
    } catch (_: Exception) {
        -1
    }

    /**
     * Реальная задержка: пока VPN подключён и включён локальный прокси, замеряем
     * время соединения через SOCKS-инбаунд ядра (пакет реально идёт через сервер).
     * Иначе — обычный TCP-пинг до сервера.
     */
    private fun serverPing(profile: XrayProfile): Int {
        val useReal = currentState == VpnTunnelService.STATE_CONNECTED &&
            VpnSettings.engine(this) == VpnSettings.ENGINE_XRAY &&
            VpnSettings.localProxy(this) &&
            VpnSettings.runMode(this) != VpnSettings.RUN_MODE_PROXY &&
            profile.protocol != ShareLinkParser.PROTOCOL_SOCKS5
        if (!useReal) return tcpPing(profile.address, profile.port)
        return try {
            val start = System.currentTimeMillis()
            val proxy = java.net.Proxy(
                java.net.Proxy.Type.SOCKS,
                InetSocketAddress("127.0.0.1", VpnSettings.socksPort(this))
            )
            Socket(proxy).use { socket ->
                socket.connect(InetSocketAddress("www.gstatic.com", 80), PING_TIMEOUT_MS)
            }
            (System.currentTimeMillis() - start).toInt()
        } catch (_: Exception) {
            tcpPing(profile.address, profile.port)
        }
    }

    private fun updateServerRowLatency(index: Int, latency: Int) {
        val row = serversContainer.findViewWithTag<LinearLayout>("server_row_$index") ?: return
        val ping = row.findViewWithTag<TextView>("server_ping_$index") ?: return
        renderPingBadge(ping, latency)
    }

    private fun renderPingBadge(ping: TextView, latency: Int) {
        ping.text = when {
            latency < 0 -> getString(R.string.ping_unreachable)
            else -> getString(R.string.ping_ms, latency)
        }
        ping.setTextColor(
            when {
                latency < 0 -> ThemeKit.error(this)
                latency <= PING_GOOD_MS -> ThemeKit.connected(this)
                else -> ThemeKit.accent(this)
            }
        )
    }

    private fun renderServersCount() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) {
            serversCount.text = ""
            updateStatisticsVisibility()
            return
        }
        val tested = latencyMap.size
        serversCount.text = if (tested > 0) {
            val reachable = latencyMap.values.count { it >= 0 }
            getString(R.string.servers_available_fmt, reachable, profiles.size)
        } else {
            getString(R.string.servers_count_fmt, profiles.size)
        }
        updateStatisticsVisibility()
    }

    /** Пустые столбцы статистики скрываются: видно только то, что имеет данные. */
    private fun updateStatisticsVisibility() {
        val uptimeVisible = uptimeText.visibility == View.VISIBLE
        val serversVisible = serversCount.text.isNotEmpty()
        val speedBlock = findViewById<View>(R.id.stat_speed_block)
        val speedVisible = speedText.visibility == View.VISIBLE &&
            speedBlock?.visibility == View.VISIBLE
        (uptimeText.parent as? View)?.visibility = if (uptimeVisible) View.VISIBLE else View.GONE
        (serversCount.parent as? View)?.visibility = if (serversVisible) View.VISIBLE else View.GONE
    }

    private fun renderServers() {
        val profiles = loadProfiles()
        val selected = VpnConfigStore.load(this).selectedProfile
        serversContainer.removeAllViews()
        if (profiles.isEmpty()) {
            serversEmpty.visibility = View.VISIBLE
        } else {
            serversEmpty.visibility = View.GONE
            renderFilterChips(profiles)
            renderSortChips()
            val visible = sortProfiles(filteredProfiles(profiles))
            if (VpnSettings.twoColumn(this)) {
                renderServersGrid(visible, selected)
            } else {
                visible.forEach { (index, profile) ->
                    serversContainer.addView(buildServerRow(index, profile, index == selected))
                }
            }
        }
        renderServersCount()
        val selectedName = profiles.getOrNull(selected.coerceIn(0, (profiles.size - 1).coerceAtLeast(0)))
        currentServerText.text = if (VpnSettings.dnsOnlyMode(this)) {
            val resolver = VpnSettings.vpnDns(this)
                .split(',', ';', ' ')
                .firstOrNull { it.isNotEmpty() } ?: "1.1.1.1"
            getString(R.string.current_dns_fmt, resolver)
        } else if (selectedName != null) {
            getString(
                R.string.current_server_fmt,
                selectedName.name.ifBlank { "${selectedName.protocol.uppercase()} ${selectedName.address}" }
            )
        } else {
            getString(R.string.current_server_none)
        }
        renderCurrentServerSpeed()
    }

    /** Скорость последнего теста для выбранного сервера на главном экране. */
    private fun renderCurrentServerSpeed() {
        val view = currentServerSpeed ?: return
        val selected = VpnConfigStore.load(this).selectedProfile
        val mbps = speedResults[selected]
        if (mbps != null && mbps > 0) {
            view.text = String.format(Locale.US, getString(R.string.speed_mbps_fmt), mbps)
            view.visibility = View.VISIBLE
        } else {
            view.visibility = View.GONE
        }
    }

    private fun loadSpeedResults() {
        speedResults.clear()
        val raw = prefs().getString(KEY_SPEED_RESULTS, "") ?: return
        raw.split(",").forEach { part ->
            val kv = part.split(":", limit = 2)
            if (kv.size == 2) {
                val index = kv[0].toIntOrNull()
                val mbps = kv[1].toDoubleOrNull()
                if (index != null && mbps != null && mbps > 0) {
                    speedResults[index] = mbps
                }
            }
        }
    }

    private fun saveSpeedResult(index: Int, mbps: Double) {
        if (index < 0 || mbps <= 0) return
        speedResults[index] = mbps
        prefs().edit()
            .putString(
                KEY_SPEED_RESULTS,
                speedResults.entries.joinToString(",") { "${it.key}:${it.value}" }
            )
            .apply()
    }

    private fun filteredProfiles(profiles: List<XrayProfile>): List<Pair<Int, XrayProfile>> {
        val filter = protocolFilter
        val result = ArrayList<Pair<Int, XrayProfile>>()
        profiles.forEachIndexed { index, profile ->
            if (filter == null || protocolLabel(profile.protocol) == filter) {
                result.add(index to profile)
            }
        }
        return result
    }

    /** Избранные серверы всегда сверху, дальше — по выбранной сортировке. */
    private fun sortProfiles(list: List<Pair<Int, XrayProfile>>): List<Pair<Int, XrayProfile>> {
        val favorites = VpnSettings.favorites(this)
        fun fav(pair: Pair<Int, XrayProfile>): Boolean = favorites.contains(
            VpnSettings.favoriteKey(pair.second.address, pair.second.port)
        )
        return when (VpnSettings.sortMode(this)) {
            VpnSettings.SORT_NAME -> list.sortedWith(
                compareBy({ !fav(it) }, { it.second.name.lowercase(Locale.ROOT) })
            )
            VpnSettings.SORT_PING -> list.sortedWith(
                compareBy({ !fav(it) }, { latencyMap[it.first] ?: Int.MAX_VALUE })
            )
            else -> list.sortedBy { !fav(it) } // стабильная сортировка: порядок сохраняется
        }
    }

    private fun renderSortChips() {
        if (loadProfiles().size < 2) return
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) }
        addSortChip(row, getString(R.string.sort_default), VpnSettings.SORT_DEFAULT)
        addSortChip(row, getString(R.string.sort_name), VpnSettings.SORT_NAME)
        addSortChip(row, getString(R.string.sort_ping), VpnSettings.SORT_PING)
        serversContainer.addView(row)
    }

    private fun addSortChip(row: LinearLayout, label: String, value: String) {
        val selected = VpnSettings.sortMode(this) == value
        val chip = TextView(this)
        chip.text = label
        chip.textSize = 12f
        chip.setTypeface(chip.typeface, Typeface.BOLD)
        chip.setTextColor(if (selected) Color.WHITE else ThemeKit.onSurface(this))
        chip.background = filterChipDrawable(selected)
        chip.setPadding(dp(12), dp(6), dp(12), dp(6))
        chip.isClickable = true
        chip.isFocusable = true
        chip.foreground = rippleDrawable()
        chip.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
        chip.setOnClickListener {
            VpnSettings.setSortMode(this, value)
            renderServers()
        }
        row.addView(chip)
    }

    private fun renderFilterChips(profiles: List<XrayProfile>) {
        if (!VpnSettings.showAllTab(this) || profiles.size < 2) return
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = dp(4)
        row.layoutParams = params
        val protocols = LinkedHashSet<String>()
        profiles.forEach { protocols.add(protocolLabel(it.protocol)) }
        addFilterChip(row, getString(R.string.filter_all), null)
        protocols.forEach { protocol -> addFilterChip(row, protocol, protocol) }
        serversContainer.addView(row)
    }

    private fun addFilterChip(row: LinearLayout, label: String, value: String?) {
        val chip = TextView(this)
        chip.text = label
        chip.textSize = 12f
        chip.setTypeface(chip.typeface, Typeface.BOLD)
        chip.setTextColor(
            if (value != null && value == protocolFilter) Color.WHITE
            else ThemeKit.onSurface(this)
        )
        chip.background = filterChipDrawable(value != null && value == protocolFilter)
        chip.setPadding(dp(12), dp(6), dp(12), dp(6))
        chip.isClickable = true
        chip.isFocusable = true
        chip.foreground = rippleDrawable()
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.marginEnd = dp(6)
        chip.layoutParams = params
        chip.setOnClickListener {
            protocolFilter = value
            renderServers()
        }
        row.addView(chip)
    }

    private fun filterChipDrawable(selected: Boolean): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.shape = GradientDrawable.RECTANGLE
        drawable.cornerRadius = dp(12).toFloat()
        if (selected) {
            drawable.setColor(ThemeKit.accent(this))
        } else {
            drawable.setColor(0x1F787880)
            drawable.setStroke(dp(1), 0x29787880)
        }
        return drawable
    }

    private fun renderServersGrid(visible: List<Pair<Int, XrayProfile>>, selected: Int) {
        val grid = GridLayout(this)
        grid.columnCount = 2
        val cardWidth = (resources.displayMetrics.widthPixels - dp(36) - dp(6)) / 2
        visible.forEach { (index, profile) ->
            val card = buildServerRow(index, profile, index == selected)
            val lp = GridLayout.LayoutParams()
            lp.width = cardWidth
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.setMargins(0, dp(3), dp(6), dp(3))
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            lp.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            card.layoutParams = lp
            grid.addView(card)
        }
        serversContainer.addView(grid)
    }

    private fun renderSpeed() {
        updateAdsCounter()
        val block = findViewById<View>(R.id.stat_speed_block)
        val show = VpnSettings.showSpeed(this)
        if (block != null) block.visibility = if (show) View.VISIBLE else View.GONE
        val totals = if (currentState == VpnTunnelService.STATE_CONNECTED)
            tunByteTotals() ?: trafficStatsTotals()
        else null
        if (totals == null) {
            if (lastSpeedTime > 0) speedGraph.addSample(0f, 0f)
            lastRxBytes = 0
            lastTxBytes = 0
            lastSpeedTime = 0
            if (show) speedText.text = getString(R.string.stat_no_data)
            return
        }
        val now = System.currentTimeMillis()
        if (lastSpeedTime > 0 && now > lastSpeedTime) {
            val seconds = (now - lastSpeedTime) / 1000.0
            val rx = (totals.first - lastRxBytes).coerceAtLeast(0L)
            val tx = (totals.second - lastTxBytes).coerceAtLeast(0L)
            speedGraph.addSample((rx / seconds).toFloat(), (tx / seconds).toFloat())
            if (show) {
                speedText.text = getString(
                    R.string.speed_fmt,
                    formatSpeed(rx / seconds),
                    formatSpeed(tx / seconds)
                )
            }
        } else {
            speedGraph.addSample(0f, 0f)
            if (show) speedText.text = getString(R.string.speed_fmt, formatSpeed(0.0), formatSpeed(0.0))
        }
        lastRxBytes = totals.first
        lastTxBytes = totals.second
        lastSpeedTime = now
    }

    private fun updateAdsCounter() {
        if (!VpnSettings.adBlock(this)) {
            adsBlockedText.visibility = View.GONE
            adsLogOffset = 0
            return
        }
        adsBlockedText.visibility = View.VISIBLE
        countBlockedFromAccessLog()
        adsBlockedText.text = getString(R.string.ads_blocked_fmt, AdBlockCounter.today(this))
    }

    /**
     * Читает access-лог ядра инкрементально (с последней позиции) и считает строки,
     * в которых соединение заблокировано рекламным правилом. Ядро не передаёт
     * access-лог через onEmitStatus, поэтому лог пишется в файл и парсится здесь.
     */
    private fun countBlockedFromAccessLog() {
        val logFile = java.io.File(filesDir, "xray_access.log")
        if (!logFile.exists()) return
        val len = logFile.length()
        if (len < adsLogOffset) adsLogOffset = 0
        if (len <= adsLogOffset) return
        var blocked = 0
        runCatching {
            logFile.inputStream().use { ins ->
                var skipped = 0L
                while (skipped < adsLogOffset) {
                    val n = ins.skip(adsLogOffset - skipped)
                    if (n <= 0) break
                    skipped += n
                }
                ins.bufferedReader().forEachLine { line ->
                    if (line.contains("accepted") &&
                        (line.contains("[block") || line.contains("-> block") ||
                            line.contains("blackhole") || line.contains("rejected"))
                    ) blocked++
                }
            }
            adsLogOffset = len
            if (blocked > 0) AdBlockCounter.increment(this, blocked)
        }
    }

    /**
     * Фолбэк: системные счётчики трафика. Нужен для root- и прокси-режимов,
     * где нет tun-интерфейса и /sys/class/net/tun* недоступен — без этого
     * график скорости всегда пустой.
     */
    private fun trafficStatsTotals(): Pair<Long, Long>? {
        val rx = android.net.TrafficStats.getTotalRxBytes()
        val tx = android.net.TrafficStats.getTotalTxBytes()
        val unsupported = android.net.TrafficStats.UNSUPPORTED.toLong()
        if (rx == unsupported || tx == unsupported) return null
        return rx to tx
    }

    private fun tunByteTotals(): Pair<Long, Long>? {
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

    private fun updateResources() {
        val activityManager = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager
        val appMemKb = runCatching {
            activityManager?.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid()))
                ?.firstOrNull()?.totalPss
        }.getOrNull()
        val memInfo = android.app.ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val ramText = StringBuilder()
        if (appMemKb != null && appMemKb > 0) {
            ramText.append(formatBytes(appMemKb * 1024L))
        } else {
            ramText.append("—")
        }
        if (memInfo.totalMem > 0) {
            ramText.append(" / ").append(formatBytes(memInfo.totalMem))
        }
        resRamValue?.text = ramText.toString()

        val sample = readCpuTicks()
        if (sample == null) {
            resCpuValue?.text = getString(R.string.res_cpu_measuring)
        } else {
            val (ticks, now) = sample
            val prev = lastCpuSample
            lastCpuSample = sample
            if (prev == null || now <= prev.second || ticks < prev.first) {
                resCpuValue?.text = getString(R.string.res_cpu_measuring)
            } else {
                val seconds = (now - prev.second) / 1000.0
                val percent = if (seconds > 0) {
                    ((ticks - prev.first) / seconds).coerceIn(0.0, 100.0)
                } else {
                    0.0
                }
                resCpuValue?.text = String.format(Locale.US, "%.0f%%", percent)
            }
        }

        if (currentState == VpnTunnelService.STATE_CONNECTED) {
            val totals = tunByteTotals()
            resTrafficValue?.text = if (totals != null) {
                "↓ " + formatBytes(totals.first) + " • ↑ " + formatBytes(totals.second)
            } else {
                "—"
            }
        } else {
            resTrafficValue?.text = getString(R.string.stat_no_data)
        }
    }

    /** CPU-тики процесса (utime+stime) и метка времени; CLK_TCK = 100. */
    private fun readCpuTicks(): Pair<Long, Long>? = runCatching {
        val line = java.io.File("/proc/self/stat").readText().trim()
        val end = line.lastIndexOf(')')
        if (end < 0) return@runCatching null
        val rest = line.substring(end + 2).split(' ')
        // После "pid (comm) ": index 0 = state, utime = field 14 → index 11, stime = field 15 → index 12.
        val utime = rest.getOrNull(11)?.toLongOrNull() ?: return@runCatching null
        val stime = rest.getOrNull(12)?.toLongOrNull() ?: return@runCatching null
        Pair(utime + stime, System.currentTimeMillis())
    }.getOrNull()

    // ---------- Обновления ----------

    /** Проверка обновлений с GitHub Releases; manual=true — показать результат тостом. */
    private fun checkForUpdates(manual: Boolean) {
        val currentVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (_: Exception) {
            "?"
        }
        Thread {
            val info = UpdateChecker.check(currentVersion)
            runOnUiThread {
                when {
                    info != null -> showUpdateDialog(info)
                    manual -> toast(getString(R.string.update_up_to_date))
                }
            }
        }.start()
    }

    private fun showUpdateDialog(info: UpdateChecker.UpdateInfo) {
        val currentVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (_: Exception) {
            "?"
        }
        val message = getString(R.string.update_available_msg, currentVersion, info.versionName) +
            if (info.notes.isBlank()) "" else "\n\n" + info.notes
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.update_available_title, info.versionName))
            .setMessage(message)
            .setPositiveButton(getString(R.string.action_update)) { _, _ -> downloadUpdate(info.apkUrl) }
            .setNegativeButton(getString(R.string.action_later), null)
            .show()
    }

    private fun downloadUpdate(apkUrl: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls()
        ) {
            toast(getString(R.string.update_install_permission))
            runCatching {
                startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                )
            }
            return
        }
        try {
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle(getString(R.string.update_download_title))
                .setDescription(getString(R.string.update_download_desc))
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "AstraVPN-update.apk"
                )
            updateDownloadId = manager.enqueue(request)
            registerUpdateReceiver()
            toast(getString(R.string.update_downloading))
        } catch (_: Exception) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) }
        }
    }

    private fun registerUpdateReceiver() {
        unregisterUpdateReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: return
                if (id != updateDownloadId) return
                val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val uri = manager.getUriForDownloadedFile(id)
                if (uri == null) {
                    toast(getString(R.string.update_check_failed))
                    return
                }
                val install = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(install) }
                    .onFailure { toast(getString(R.string.update_check_failed)) }
                unregisterUpdateReceiver()
            }
        }
        updateReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterUpdateReceiver() {
        updateReceiver?.let { runCatching { unregisterReceiver(it) } }
        updateReceiver = null
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(Locale.US, "%.1f ГБ", bytes / 1073741824.0)
        bytes >= 1048576L -> String.format(Locale.US, "%.1f МБ", bytes / 1048576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f КБ", bytes / 1024.0)
        else -> "$bytes Б"
    }

    private fun formatUptime(ms: Long): String {
        val totalMinutes = ms / 60000L
        val days = totalMinutes / 1440L
        val hours = (totalMinutes % 1440L) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0 -> String.format(Locale.US, "%dd %dh %dm", days, hours, minutes)
            hours > 0 -> String.format(Locale.US, "%dh %dm", hours, minutes)
            else -> String.format(Locale.US, "%dm", minutes)
        }
    }

    private fun formatSpeed(bytesPerSecond: Double): String = when {
        bytesPerSecond >= 1048576.0 -> String.format(Locale.US, "%.1f MB/s", bytesPerSecond / 1048576.0)
        bytesPerSecond >= 1024.0 -> String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
        else -> String.format(Locale.US, "%.0f B/s", bytesPerSecond)
    }

    private fun buildServerRow(index: Int, profile: XrayProfile, isSelected: Boolean): LinearLayout {
        val row = LinearLayout(this)
        row.tag = "server_row_$index"
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundResource(
            if (isSelected) ThemeKit.cardSelected(this) else ThemeKit.card(this)
        )
        row.foreground = rippleDrawable()
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = dp(6)
        row.layoutParams = params

        val textColumn = LinearLayout(this)
        textColumn.orientation = LinearLayout.VERTICAL
        val textParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        textParams.marginEnd = dp(8)
        textColumn.layoutParams = textParams

        val name = TextView(this)
        name.typeface = Typeface.create(ThemeKit.font(this), Typeface.NORMAL)
        name.text = profile.name.ifBlank { "${profile.protocol.uppercase()} ${profile.address}" }
        name.textSize = 15f
        name.setTypeface(name.typeface, Typeface.BOLD)
        name.maxLines = 1
        name.ellipsize = android.text.TextUtils.TruncateAt.END
        textColumn.addView(name)

        val subtitle = TextView(this)
        subtitle.typeface = Typeface.create(ThemeKit.font(this), Typeface.NORMAL)
        subtitle.text = "${profile.address}:${profile.port}"
        subtitle.textSize = 12f
        subtitle.alpha = 0.6f
        subtitle.maxLines = 1
        subtitle.ellipsize = android.text.TextUtils.TruncateAt.END
        textColumn.addView(subtitle)

        speedResults[index]?.let { mbps ->
            val speed = TextView(this)
            speed.text = String.format(Locale.US, getString(R.string.speed_mbps_fmt), mbps)
            speed.textSize = 12f
            speed.setTypeface(speed.typeface, Typeface.BOLD)
            speed.setTextColor(ThemeKit.connected(this))
            speed.maxLines = 1
            val speedParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            speedParams.topMargin = dp(3)
            speed.layoutParams = speedParams
            textColumn.addView(speed)
        }

        val chip = TextView(this)
        chip.text = protocolLabel(profile.protocol)
        chip.textSize = 10f
        chip.setTypeface(chip.typeface, Typeface.BOLD)
        chip.setTextColor(Color.WHITE)
        chip.background = chipDrawable(profile.protocol)
        chip.setPadding(dp(8), dp(3), dp(8), dp(3))
        chip.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) }

        val ping = TextView(this)
        ping.tag = "server_ping_$index"
        ping.textSize = 12f
        ping.setTypeface(ping.typeface, Typeface.BOLD)
        val known = latencyMap[index]
        if (known != null) renderPingBadge(ping, known)
        ping.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }

        val check = TextView(this)
        check.text = if (isSelected) "✓" else ""
        check.textSize = 18f
        check.setTextColor(ContextCompat.getColor(this, R.color.primary))
        check.setPadding(dp(6), 0, 0, 0)

        row.addView(textColumn)
        row.addView(chip)
        row.addView(ping)
        row.addView(check)

        row.setOnClickListener {
            val config = VpnConfigStore.load(this)
            VpnConfigStore.save(this, config.copy(selectedProfile = index))
            renderServers()
        }
        row.setOnLongClickListener {
            showServerMenu(index, profile)
            true
        }
        return row
    }

    private fun showServerMenu(index: Int, profile: XrayProfile) {
        val name = profile.name.ifBlank { "${profile.protocol.uppercase()} ${profile.address}" }
        val favKey = VpnSettings.favoriteKey(profile.address, profile.port)
        val isFavorite = VpnSettings.favorites(this).contains(favKey)
        val options = arrayOf(
            getString(R.string.menu_select),
            getString(R.string.menu_ping),
            getString(if (isFavorite) R.string.menu_unfavorite else R.string.menu_favorite),
            getString(R.string.action_delete)
        )
        VpnDialog.Builder(this)
            .setTitle(name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val config = VpnConfigStore.load(this)
                        VpnConfigStore.save(this, config.copy(selectedProfile = index))
                        renderServers()
                    }
                    1 -> {
                        toast(getString(R.string.toast_testing))
                        testExecutor.execute {
                            val latency = serverPing(profile)
                            runOnUiThread {
                                latencyMap[index] = latency
                                updateServerRowLatency(index, latency)
                                renderServersCount()
                            }
                        }
                    }
                    2 -> {
                        VpnSettings.toggleFavorite(this, favKey)
                        renderServers()
                    }
                    else -> {
                        if (VpnSettings.confirmDelete(this)) {
                            confirmDelete(index, name)
                        } else {
                            deleteServer(index)
                        }
                    }
                }
            }
            .show()
    }

    private fun confirmDelete(index: Int, name: String) {
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.delete_dialog_title))
            .setMessage(getString(R.string.delete_dialog_message, name))
            .setPositiveButton(getString(R.string.action_delete)) { _, _ ->
                deleteServer(index)
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun protocolLabel(protocol: String): String = when (protocol.lowercase(Locale.ROOT)) {
        "shadowsocks" -> "SS"
        else -> protocol.uppercase(Locale.ROOT).take(6)
    }

    private fun chipDrawable(protocol: String): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.shape = GradientDrawable.RECTANGLE
        drawable.cornerRadius = dp(6).toFloat()
        if (VpnSettings.glassAccent(this)) {
            drawable.setColor(0x1F787880)
            drawable.setStroke(dp(1), 0x29787880)
            return drawable
        }
        val color = when (protocol.lowercase(Locale.ROOT)) {
            "vless" -> Color.parseColor("#7C4DFF")
            "vmess" -> Color.parseColor("#2D6BFF")
            "trojan" -> Color.parseColor("#E07B39")
            else -> Color.parseColor("#E04B9A")
        }
        drawable.setColor(color)
        return drawable
    }

    private fun rippleDrawable(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return ContextCompat.getDrawable(this, value.resourceId)
    }

    private fun deleteServer(index: Int) {
        val profiles = loadProfiles().toMutableList()
        if (index < 0 || index >= profiles.size) return
        profiles.removeAt(index)
        val config = VpnConfigStore.load(this)
        val newSelected = when {
            profiles.isEmpty() -> 0
            config.selectedProfile == index -> 0
            config.selectedProfile > index -> config.selectedProfile - 1
            else -> config.selectedProfile
        }
        VpnConfigStore.save(
            this,
            config.copy(
                profilesJson = ProfileStorage.toJson(profiles),
                selectedProfile = newSelected
            )
        )
        renderServers()
    }

    private fun renderState(message: String?) {
        val previousState = lastRenderedState
        lastRenderedState = currentState
        if (previousState != null && previousState != currentState) {
            ThemeMotion.respond(powerButton.getChildAt(0))
            ThemeMotion.respond(statusDot)
        }
        val stateText = when (currentState) {
            VpnTunnelService.STATE_CONNECTED -> getString(R.string.status_connected)
            VpnTunnelService.STATE_CONNECTING -> getString(R.string.status_connecting)
            else -> getString(R.string.status_disconnected)
        }
        statusText.text = stateText
        val stateColor = when (currentState) {
            VpnTunnelService.STATE_CONNECTED -> ThemeKit.connected(this)
            VpnTunnelService.STATE_CONNECTING -> ThemeKit.accent(this)
            else -> ThemeKit.error(this)
        }
        statusText.setTextColor(stateColor)
        (statusDot.background as? GradientDrawable)?.setColor(stateColor)
        if (message.isNullOrBlank()) {
            statusMessage.visibility = View.GONE
        } else {
            statusMessage.text = message
            statusMessage.visibility = View.VISIBLE
        }
        powerButton.setBackgroundResource(
            if (currentState == VpnTunnelService.STATE_CONNECTED) {
                ThemeKit.powerOn(this)
            } else {
                ThemeKit.power(this)
            }
        )
        powerButton.setConnected(currentState == VpnTunnelService.STATE_CONNECTED)
        if (currentState != VpnTunnelService.STATE_CONNECTED) {
            lastRxBytes = -1L
            lastTxBytes = -1L
            lastSpeedTime = 0L
        }
        speedText.visibility =
            if (currentState == VpnTunnelService.STATE_CONNECTED && VpnSettings.showSpeed(this)) {
                View.VISIBLE
            } else {
                View.GONE
            }
        reconnectButton.visibility =
            if (currentState == VpnTunnelService.STATE_CONNECTED) View.VISIBLE else View.GONE
        if (currentState == VpnTunnelService.STATE_CONNECTED) {
            uiHandler.removeCallbacks(uptimeRunnable)
            uiHandler.post(uptimeRunnable)
        } else {
            uiHandler.removeCallbacks(uptimeRunnable)
        }
        renderUptime()
        renderServers()
    }

    private fun renderUptime() {
        if (currentState == VpnTunnelService.STATE_CONNECTED && connectedAt > 0L) {
            val seconds = (System.currentTimeMillis() - connectedAt) / 1000
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            uptimeText.text = String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
            uptimeText.visibility = View.VISIBLE
        } else {
            uptimeText.visibility = View.GONE
        }
    }

    /** Диагностика в один тап: сервер, DNS, сайт через туннель. */
    /** Проверка DNS-пресетов на доступ к нейросетям (раздел «Инструменты»). */
    /**
     * Проверка реального доступа к известным платформам и белому списку РФ.
     * Каждая платформа проверяется параллельно, статусы обновляются в диалоге живьём:
     * «работает» (зелёный) / «ограничен» (красный). Итог — вердикт про белый список РФ.
     */
    /**
     * Проверка реального доступа к известным платформам и белому списку РФ.
     * Список прокручивается; кнопки «Обновить» и «Закрыть» прямо в диалоге.
     * Статусы обновляются живьём: «работает» (зелёный) / «ограничен» (красный).
     */
    private fun showAccessCheck() {
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(24), dp(10), dp(24), dp(8))
        }
        val summary = TextView(this).apply {
            textSize = 14f
            setTextColor(ThemeKit.onSurfaceAlpha(this@MainActivity, 0xCC))
            text = getString(R.string.access_check_running)
        }
        container.addView(summary)
        val rows = AccessChecker.PLATFORMS.map { platform ->
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val name = TextView(this).apply {
                textSize = 15f
                setTextColor(ThemeKit.onSurface(this@MainActivity))
                text = if (platform.isRf) "\uD83C\uDDF7\uD83C\uDDFA " + platform.name else platform.name
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val status = TextView(this).apply {
                textSize = 14f
                text = getString(R.string.access_checking)
            }
            row.addView(name)
            row.addView(status)
            container.addView(row)
            name to status
        }
        // Кнопка «Обновить»
        val refreshButton = TextView(this).apply {
            gravity = android.view.Gravity.CENTER
            textSize = 14f
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            text = getString(R.string.action_refresh)
            background = androidx.core.content.ContextCompat.getDrawable(this@MainActivity, ThemeKit.drawable(this@MainActivity, R.attr.bgPill))
            setTextColor(ThemeKit.onSurface(this@MainActivity))
            isClickable = true
            isFocusable = true
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(10) }
        }
        container.addView(refreshButton)
        // Прокрутка: список большой, диалог должен листаться
        val scroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            addView(container)
        }
        val dialog = VpnDialog.Builder(this)
            .setTitle(getString(R.string.access_check_title))
            .setView(scroll)
            .setPositiveButton(getString(R.string.action_close), null)
            .create()
        refreshButton.setOnClickListener { startAccessCheckRun(container, summary, rows) }
        dialog.show()
        startAccessCheckRun(container, summary, rows)
    }

    /** Один прогон проверки доступа; повторные прогоны сбрасывают статусы и вердикт. */
    private fun startAccessCheckRun(
        container: android.widget.LinearLayout,
        summary: TextView,
        rows: List<Pair<TextView, TextView>>
    ) {
        val runId = ++accessCheckRunId
        summary.text = getString(R.string.access_check_running)
        // Убираем вердикт прошлого прогона (он добавляется в конец контейнера)
        while (container.childCount > rows.size + 2) {
            container.removeViewAt(container.childCount - 1)
        }
        rows.forEach { (_, status) ->
            status.text = getString(R.string.access_checking)
            status.setTextColor(ThemeKit.onSurfaceAlpha(this, 0xCC))
        }
        val total = AccessChecker.PLATFORMS.size
        val done = AtomicInteger(0)
        val results = java.util.Collections.synchronizedMap(mutableMapOf<AccessChecker.Platform, AccessChecker.Result>())
        AccessChecker.PLATFORMS.forEachIndexed { index, platform ->
            testExecutor.execute {
                val result = AccessChecker.check(platform)
                results[platform] = result
                if (accessCheckRunId != runId) return@execute
                runOnUiThread {
                    if (accessCheckRunId != runId) return@runOnUiThread
                    val status = rows[index].second
                    when (result.status) {
                        AccessChecker.Status.OK -> {
                            status.text = getString(R.string.access_works)
                            status.setTextColor(ThemeKit.connected(this))
                        }
                        AccessChecker.Status.RESTRICTED -> {
                            status.text = getString(R.string.access_restricted)
                            status.setTextColor(ThemeKit.error(this))
                        }
                    }
                    if (result.latencyMs >= 0) {
                        status.text = status.text.toString() + " · " + result.latencyMs + " мс"
                    }
                    if (done.incrementAndGet() == total) {
                        val rf = results.values.filter { it.platform.isRf }
                        val intl = results.values.filter { !it.platform.isRf }
                        val rfOk = rf.count { it.status == AccessChecker.Status.OK }
                        val intlOk = intl.count { it.status == AccessChecker.Status.OK }
                        summary.text = buildString {
                            append(getString(R.string.access_intl_ok_fmt, intlOk, intl.size))
                            append("\n")
                            append(getString(R.string.access_rf_ok_fmt, rfOk, rf.size))
                        }
                        val verdict = when {
                            rfOk < rf.size -> getString(R.string.access_rf_blocked)
                            intlOk == intl.size -> getString(R.string.access_all_ok)
                            else -> getString(R.string.access_rf_whitelist)
                        }
                        summary.setTextColor(
                            if (verdict == getString(R.string.access_all_ok)) ThemeKit.connected(this)
                            else ThemeKit.accent(this)
                        )
                        val verdictView = TextView(this).apply {
                            textSize = 14f
                            setTextColor(
                                if (verdict == getString(R.string.access_all_ok)) ThemeKit.connected(this@MainActivity)
                                else ThemeKit.accent(this@MainActivity)
                            )
                            text = verdict
                            setPadding(0, dp(10), 0, 0)
                        }
                        container.addView(verdictView)
                    }
                }
            }
        }
    }

    private fun showDnsAccessCheck() {
        toast(getString(R.string.dns_check_running))
        val presets = VpnSettings.dnsPresets()
        Thread {
            val results = DnsTester.testAll(presets.map { it.label to it.primary })
                .sortedWith(
                    compareByDescending<DnsTester.Result> { it.hasAiAccess }
                        .thenByDescending { it.aiOk }
                        .thenBy { if (it.latencyMs < 0) Int.MAX_VALUE else it.latencyMs }
                )
            val sb = StringBuilder()
            for (r in results) {
                if (r.reachable) {
                    sb.append("\u2713 ").append(r.label).append(" \u00b7 ")
                    if (r.latencyMs >= 0) sb.append(r.latencyMs).append(" \u043c\u0441 \u00b7 ")
                    sb.append(getString(R.string.dns_check_access_fmt, r.aiOk, r.aiTotal))
                } else {
                    sb.append("\u2717 ").append(r.label).append(" \u2014 ").append(getString(R.string.dns_check_no_reply))
                }
                sb.append("\n")
            }
            sb.append("\n").append(getString(R.string.dns_check_note))
            val text = sb.toString()
            runOnUiThread {
                VpnDialog.Builder(this)
                    .setTitle(getString(R.string.dns_check_title))
                    .setMessage(text)
                    .setPositiveButton(getString(R.string.action_cancel), null)
                    .show()
            }
        }.start()
    }

    /** Авто-подбор: проверяет все DNS-пресеты, выбирает рабочий и сразу подключается. */
    private fun runDnsAutoSelect() {
        toast(getString(R.string.dns_auto_running))
        val presets = VpnSettings.dnsPresets()
        Thread {
            val results = DnsTester.testAll(presets.map { it.label to it.primary })
            val best = results.filter { it.reachable }
                .sortedWith(
                    compareByDescending<DnsTester.Result> { it.hasAiAccess }
                        .thenByDescending { it.aiOk }
                        .thenBy { if (it.latencyMs < 0) Int.MAX_VALUE else it.latencyMs }
                )
                .firstOrNull()
            runOnUiThread {
                if (best == null) {
                    toast(getString(R.string.dns_auto_none))
                    return@runOnUiThread
                }
                val preset = presets.first { it.label == best.label }
                VpnSettings.setVpnDns(this, preset.primary + ", " + preset.secondary)
                val latency = if (best.latencyMs >= 0) best.latencyMs.toString() + " мс" else getString(R.string.dns_check_no_reply)
                toast(getString(R.string.dns_auto_done_fmt, best.label, latency))
                startVpnService()
            }
        }.start()
    }

    /** Сценарий: настроить пачку опций одним тапом и сразу подключить VPN. */
    private fun applyScenario(scenario: Int, label: String) {
        when (scenario) {
            SCENARIO_PRIVACY -> {
                VpnSettings.setAdBlock(this, true)
                VpnSettings.setDnsOnlyMode(this, false)
                VpnSettings.setRootMode(this, false)
                VpnSettings.setVpnDns(this, "83.220.169.155, 212.109.195.93")
            }
            SCENARIO_AI -> {
                VpnSettings.setDnsOnlyMode(this, true)
                VpnSettings.setAdBlock(this, true)
                VpnSettings.setVpnDns(this, "83.220.169.155, 212.109.195.93")
            }
            SCENARIO_STANDARD -> {
                VpnSettings.setDnsOnlyMode(this, false)
                VpnSettings.setRootMode(this, false)
                VpnSettings.setAdBlock(this, true)
                VpnSettings.setVpnDns(this, "1.1.1.1, 1.0.0.1")
            }
        }
        toast(getString(R.string.scenario_applied_fmt, label))
        startVpnService()
    }

    private fun dumpPrefs(prefs: android.content.SharedPreferences): org.json.JSONObject {
        val o = org.json.JSONObject()
        for ((k, v) in prefs.all) {
            when (v) {
                is Boolean -> o.put(k, v)
                is Int -> o.put(k, v)
                is Long -> o.put(k, v)
                is Float -> o.put(k, v.toDouble())
                is String -> o.put(k, v)
                is Set<*> -> o.put(k, org.json.JSONArray(v.map { it.toString() }))
            }
        }
        return o
    }

    private fun writeBackup(uri: Uri) {
        try {
            val root = org.json.JSONObject()
            root.put("app", "astra-vpn")
            root.put("version", 1)
            root.put(
                "settings",
                dumpPrefs(getSharedPreferences("xvpn_settings", MODE_PRIVATE))
            )
            root.put("config", dumpPrefs(getSharedPreferences("vpn_config", MODE_PRIVATE)))
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString().toByteArray(Charsets.UTF_8))
            }
            toast(getString(R.string.backup_done))
        } catch (e: Exception) {
            toast(getString(R.string.backup_failed))
        }
    }

    private fun readBackup(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            val root = org.json.JSONObject(text)
            if (root.optString("app") != "astra-vpn") {
                toast(getString(R.string.backup_bad))
                return
            }
            restorePrefs(
                getSharedPreferences("xvpn_settings", MODE_PRIVATE),
                root.optJSONObject("settings")
            )
            restorePrefs(
                getSharedPreferences("vpn_config", MODE_PRIVATE),
                root.optJSONObject("config")
            )
            toast(getString(R.string.backup_restored))
            recreate()
        } catch (e: Exception) {
            toast(getString(R.string.backup_failed))
        }
    }

    private fun restorePrefs(prefs: android.content.SharedPreferences, data: org.json.JSONObject?) {
        if (data == null) return
        val skip = setOf("connected_at", "limit_notified")
        val editor = prefs.edit()
        for (key in data.keys()) {
            if (key in skip) continue
            when (val v = data.get(key)) {
                is Boolean -> editor.putBoolean(key, v)
                is Int -> editor.putInt(key, v)
                is Long -> editor.putLong(key, v)
                is Double -> editor.putFloat(key, v.toFloat())
                is String -> editor.putString(key, v)
                is org.json.JSONArray -> editor.putStringSet(
                    key,
                    (0 until v.length()).map { v.getString(it) }.toSet()
                )
            }
        }
        editor.apply()
    }

    /** Быстрое подключение: ярлык лончера -> сканер QR. */
    private fun launchQrScanner() {
        val options = ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(getString(R.string.qr_prompt))
            .setBeepEnabled(false)
            .setOrientationLocked(true)
        qrScanLauncher.launch(options)
    }

    /** Автообновление подписки раз в 12 часов (без уведомлений). */
    private fun maybeAutoUpdateSubscription() {
        val link = VpnConfigStore.load(this).xrayLink.trim()
        if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) return
        val last = prefs().getLong(KEY_LAST_SUB_UPDATE, 0L)
        if (System.currentTimeMillis() - last < SUB_UPDATE_INTERVAL_MS) return
        Thread {
            val result = runCatching { SubscriptionFetcher.fetchWithInfo(link) }.getOrNull()
            if (result == null || result.profiles.isEmpty()) return@Thread
            if (result.userInfo != null) {
                prefs().edit().putString(
                    KEY_SUB_USERINFO,
                    "${result.userInfo.upload},${result.userInfo.download},${result.userInfo.total},${result.userInfo.expire}"
                ).apply()
            }
            prefs().edit().putLong(KEY_LAST_SUB_UPDATE, System.currentTimeMillis()).apply()
            saveProfiles(result.profiles, link)
            runOnUiThread {
                renderServers()
                renderSubscriptionInfo()
            }
        }.start()
    }

    /** Тихий пинг всех серверов не чаще раза в час. */
    private fun maybeAutoPingRefresh() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) return
        val last = prefs().getLong(KEY_LAST_PING_RUN, 0L)
        if (System.currentTimeMillis() - last < PING_REFRESH_INTERVAL_MS) return
        prefs().edit().putLong(KEY_LAST_PING_RUN, System.currentTimeMillis()).apply()
        val pending = AtomicInteger(profiles.size)
        profiles.forEachIndexed { index, profile ->
            testExecutor.execute {
                val latency = serverPing(profile)
                runOnUiThread {
                    latencyMap[index] = latency
                    updateServerRowLatency(index, latency)
                    if (pending.decrementAndGet() == 0) renderServersCount()
                }
            }
        }
    }

    /** Экспорт живого графика скорости в PNG. */
    private fun writeGraphPng(uri: Uri) {
        val saved = runCatching {
            val width = maxOf(speedGraph.width, 900)
            val height = maxOf(speedGraph.height * 2, 480)
            val stats = "\u2193 " + formatSpeed(speedGraph.maxDownBps().toDouble()) +
                "   \u2191 " + formatSpeed(speedGraph.maxUpBps().toDouble())
            val bitmap = speedGraph.renderBitmap(
                width, height,
                ThemeKit.color(this, android.R.attr.colorBackground),
                ThemeKit.onSurface(this),
                getString(R.string.graph_title),
                stats,
                getString(R.string.graph_no_data)
            )
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            true
        }.getOrDefault(false)
        toast(getString(if (saved) R.string.graph_saved else R.string.backup_failed))
    }

    /** 4.8: проверка канала под DPI — задержка/потери/обфускация + живая альтернатива. */
    private fun runChannelCheck() {
        val latencyView = findViewById<TextView>(R.id.channel_latency_value)
        val lossView = findViewById<TextView>(R.id.channel_loss_value)
        val obfsView = findViewById<TextView>(R.id.channel_obfs_value)
        val altView = findViewById<TextView>(R.id.channel_alt_value)
        latencyView.text = "…"
        lossView.text = "…"
        obfsView.text = "…"
        altView.text = "…"
        testExecutor.execute {
            val profiles = loadProfiles()
            val config = VpnConfigStore.load(this)
            val profile = profiles.getOrNull(config.selectedProfile) ?: profiles.firstOrNull()
            if (profile == null) {
                uiHandler.post { toast(getString(R.string.channel_no_server)) }
                return@execute
            }
            val probes = List(3) { TransportEngine.probe(profile) }
            val ok = probes.filter { it.ok }
            val latency = ok.minOfOrNull { it.latencyMs } ?: -1
            val lossPct = (probes.size - ok.size) * 100 / probes.size
            val obfs = ok.isNotEmpty() && ok.all { it.obfuscated }
            val alt = TransportEngine.bestAlternative(profiles, profile)
            uiHandler.post {
                latencyView.text = if (latency >= 0) getString(R.string.ping_ms, latency)
                else getString(R.string.channel_unreachable)
                lossView.text = getString(R.string.channel_loss_pct, lossPct)
                obfsView.text = getString(if (obfs) R.string.channel_obfs_ok else R.string.channel_obfs_fail)
                altView.text = if (alt == null) getString(R.string.channel_alt_none)
                else getString(
                    R.string.diag_server_fmt,
                    "${alt.protocol.uppercase()} ${alt.address}:${alt.port}"
                )
            }
        }
    }

    private fun runDiagnostics() {
        toast(getString(R.string.diag_running))
        testExecutor.execute {
            val sb = StringBuilder()
            val profiles = loadProfiles()
            val config = VpnConfigStore.load(this)
            val profile = profiles.getOrNull(config.selectedProfile) ?: profiles.firstOrNull()
            if (profile == null) {
                sb.append(getString(R.string.diag_no_server)).append("\n")
            } else {
                val name = profile.name.ifBlank { "${profile.protocol.uppercase()} ${profile.address}" }
                sb.append(getString(R.string.diag_server_fmt, name)).append("\n")
                sb.append(getString(R.string.diag_tcp)).append(": ")
                val latency = tcpPing(profile.address, profile.port)
                sb.append(
                    if (latency >= 0) getString(R.string.ping_ms, latency)
                    else getString(R.string.ping_unreachable)
                ).append("\n")
            }
            val dnsOk = try {
                java.net.InetAddress.getByName("www.gstatic.com") != null
            } catch (_: Exception) {
                false
            }
            sb.append(getString(R.string.diag_dns)).append(": ")
                .append(getString(if (dnsOk) R.string.diag_ok else R.string.diag_fail)).append("\n")
            if (currentState == VpnTunnelService.STATE_CONNECTED &&
                VpnSettings.engine(this) == VpnSettings.ENGINE_XRAY &&
                VpnSettings.localProxy(this)
            ) {
                sb.append(getString(R.string.diag_http)).append(": ")
                val httpOk = try {
                    val proxy = java.net.Proxy(
                        java.net.Proxy.Type.SOCKS,
                        InetSocketAddress("127.0.0.1", VpnSettings.socksPort(this))
                    )
                    val conn = java.net.URL("http://connectivitycheck.gstatic.com/generate_204")
                        .openConnection(proxy) as java.net.HttpURLConnection
                    conn.connectTimeout = PING_TIMEOUT_MS
                    conn.readTimeout = PING_TIMEOUT_MS
                    val code = conn.responseCode
                    conn.disconnect()
                    code in 200..299
                } catch (_: Exception) {
                    false
                }
                sb.append(getString(if (httpOk) R.string.diag_ok else R.string.diag_fail))
            } else {
                sb.append(getString(R.string.diag_http)).append(": ")
                    .append(getString(R.string.diag_skipped))
            }
            val report = sb.toString()
            runOnUiThread {
                VpnDialog.Builder(this)
                    .setTitle(getString(R.string.diag_title))
                    .setMessage(report)
                    .setPositiveButton(getString(R.string.action_copy)) { _, _ ->
                        val clipboard = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Astra VPN", report)
                        )
                        toast(getString(R.string.log_copied))
                    }
                    .setNegativeButton(getString(R.string.action_cancel), null)
                    .show()
            }
        }
    }

    /** Журнал последних событий подключения с кнопкой копирования. */
    private fun showConnectionLog() {
        val text = ConnectionLog.recent(this).ifBlank { getString(R.string.diag_no_server) }
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTextColor(ThemeKit.onSurface(this))
        view.setPadding(dp(20), dp(12), dp(20), dp(12))
        val scroll = android.widget.ScrollView(this)
        scroll.addView(view)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.tool_log))
            .setView(scroll)
            .setPositiveButton(getString(R.string.action_copy)) { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(
                    android.content.ClipData.newPlainText("Astra VPN", text)
                )
                toast(getString(R.string.log_copied))
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    /** Статистика трафика по дням: сегодня / 7 дней / 30 дней. */
    private fun renderTrafficStats() {
        fun fmt(pair: Pair<Long, Long>): String =
            "\u2193 " + formatBytes(pair.first) + " \u2022 \u2191 " + formatBytes(pair.second)
        statsTodayValue?.text = fmt(TrafficStatsStore.today(this))
        statsWeekValue?.text = fmt(TrafficStatsStore.sum(this, 7))
        statsMonthValue?.text = fmt(TrafficStatsStore.sum(this, 30))
    }

    /** Режим расхода ресурсов: селектор в «Инструментах». */
    private fun setResourceMode(mode: String) {
        VpnSettings.setResourceMode(this, mode)
        renderResourceModes()
        toast(getString(R.string.resource_mode_hint))
    }

    private fun renderResourceModes() {
        val current = VpnSettings.resourceMode(this)
        val accent = ThemeKit.accent(this)
        val normal = ThemeKit.onSurfaceAlpha(this, 0x66)
        mapOf(
            R.id.mode_perf to VpnSettings.RESOURCE_MODE_PERFORMANCE,
            R.id.mode_battery to VpnSettings.RESOURCE_MODE_BATTERY,
            R.id.mode_traffic to VpnSettings.RESOURCE_MODE_TRAFFIC
        ).forEach { (id, mode) ->
            val chip = findViewById<TextView>(id) ?: return@forEach
            val active = mode == current
            chip.setTextColor(if (active) accent else normal)
            chip.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val SCENARIO_PRIVACY = 1
        private const val SCENARIO_AI = 2
        private const val SCENARIO_STANDARD = 3
        private const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val PING_TIMEOUT_MS = 3000
        private const val PING_GOOD_MS = 200
        private const val RECONNECT_DELAY_MS = 1000L
        private const val PREFS_NAME = "xvpn_settings"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_CONNECTED_AT = "connected_at"
        private const val KEY_SPEED_RESULTS = "speed_results"
        private const val KEY_LAST_SUB_UPDATE = "last_sub_update"
        private const val KEY_SUB_USERINFO = "sub_userinfo"
        private const val KEY_LIMIT_NOTIFIED = "sub_limit_notified"
        private const val KEY_LAST_PING_RUN = "last_ping_run"
        private const val ACTION_SCAN_QR = "com.vbrowser.vpnclient.action.SCAN_QR"
        private const val SUB_UPDATE_INTERVAL_MS = 12 * 60 * 60 * 1000L
        private const val PING_REFRESH_INTERVAL_MS = 60 * 60 * 1000L
        const val EXTRA_TOGGLE_VPN = "com.vbrowser.vpnclient.extra.TOGGLE_VPN"
    }
}
