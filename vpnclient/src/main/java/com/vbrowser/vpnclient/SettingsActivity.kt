package com.vbrowser.vpnclient

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.app.ActivityManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.os.LocaleListCompat
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.RuBypassList
import com.vbrowser.vpnclient.vpn.VpnSettings
import com.vbrowser.vpnclient.vpn.DnsTester

class SettingsActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        applyLanguage()
        ThemeKit.apply(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val scroll = ScrollView(this)
        scroll.clipToPadding = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(18), dp(14), dp(18), dp(30))
        scroll.addView(list)

        buildHeader()
        buildInterfaceSection()
        buildNetworkSection()
        buildCoreSection()
        buildAdvancedSection()
        buildDeviceSection()
        buildAboutSection()
    }

    // ---------- Sections ----------

    private fun buildHeader() {
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.layoutParams = linearParams().apply { bottomMargin = dp(20) }

        val back = FrameLayout(this)
        back.setBackgroundResource(ThemeKit.pill(this))
        back.isClickable = true
        back.isFocusable = true
        back.layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
        val backIcon = ImageView(this)
        backIcon.setImageResource(R.drawable.ic_back)
        backIcon.layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
        back.addView(backIcon)
        back.setOnClickListener { finish() }
        header.addView(back)

        val title = TextView(this)
        title.text = getString(R.string.settings_title)
        title.textSize = 22f
        title.setTypeface(title.typeface, Typeface.BOLD)
        title.setTextColor(ThemeKit.onSurface(this))
        val titleParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        titleParams.marginStart = dp(14)
        title.layoutParams = titleParams
        header.addView(title)

        list.addView(header)
    }

    private fun buildInterfaceSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_interface)))

        val uiCard = glassCard()
        uiCard.addView(
            toggleRow(getString(R.string.setting_show_speed), VpnSettings.showSpeed(this)) { enabled -> VpnSettings.setShowSpeed(this, enabled) }
        )
        uiCard.addView(divider())
        uiCard.addView(
            toggleRow(getString(R.string.setting_confirm_delete), VpnSettings.confirmDelete(this)) { enabled -> VpnSettings.setConfirmDelete(this, enabled) }
        )
        uiCard.addView(divider())
        uiCard.addView(
            toggleRow(getString(R.string.setting_two_column), VpnSettings.twoColumn(this)) { enabled ->
                VpnSettings.setTwoColumn(this, enabled)
                rebuildAll()
            }
        )
        uiCard.addView(divider())
        uiCard.addView(
            toggleRow(getString(R.string.setting_show_all_tab), VpnSettings.showAllTab(this)) { enabled ->
                VpnSettings.setShowAllTab(this, enabled)
                rebuildAll()
            }
        )
        uiCard.addView(divider())
        uiCard.addView(
            toggleRow(getString(R.string.setting_dynamic_colors), VpnSettings.glassAccent(this)) { enabled -> VpnSettings.setGlassAccent(this, enabled) }
        )
        uiCard.addView(divider())
        val languageRow = valueRow(
            getString(R.string.setting_language),
            languageLabel(VpnSettings.language(this))
        )
        languageRow.setOnClickListener { showLanguageDialog() }
        uiCard.addView(languageRow)
        uiCard.addView(divider())
        val designRow = valueRow(
            getString(R.string.setting_design),
            ThemeKit.appearanceLabel(ThemeKit.current(this), this)
        )
        designRow.setOnClickListener { showDesignDialog() }
        uiCard.addView(designRow)
        list.addView(uiCard)
    }

    private fun buildNetworkSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_network)))

        val modeCard = glassCard()
        val modeRow = valueRow(
            getString(R.string.setting_run_mode),
            runModeLabel(VpnSettings.runMode(this))
        )
        modeRow.setOnClickListener { showRunModeDialog() }
        modeCard.addView(modeRow)
        list.addView(modeCard)

        val netCard = glassCard()
        netCard.addView(
            toggleRow(getString(R.string.setting_ad_block), VpnSettings.adBlock(this)) { enabled -> VpnSettings.setAdBlock(this, enabled) }
        )
        netCard.addView(divider())
        netCard.addView(
            toggleRow(getString(R.string.setting_use_ipv6), VpnSettings.useIpv6(this)) { enabled -> VpnSettings.setUseIpv6(this, enabled) }
        )
        netCard.addView(divider())
        netCard.addView(
            toggleRow(getString(R.string.setting_prefer_ipv6), VpnSettings.preferIpv6(this)) { enabled -> VpnSettings.setPreferIpv6(this, enabled) }
        )
        netCard.addView(divider())
        netCard.addView(
            toggleRow(getString(R.string.setting_local_dns), VpnSettings.localDns(this)) { enabled -> VpnSettings.setLocalDns(this, enabled) }
        )
        netCard.addView(divider())
        netCard.addView(
            toggleRow(getString(R.string.setting_fakedns), VpnSettings.fakeDns(this)) { enabled -> VpnSettings.setFakeDns(this, enabled) }
        )
        netCard.addView(divider())
        val vpnDnsRow = valueRow(getString(R.string.setting_vpn_dns), VpnSettings.vpnDns(this))
        vpnDnsRow.setOnClickListener { showDnsPresetDialog() }
        netCard.addView(vpnDnsRow)
        netCard.addView(divider())
        netCard.addView(
            toggleRow(getString(R.string.setting_dns_only), VpnSettings.dnsOnlyMode(this)) { enabled -> VpnSettings.setDnsOnlyMode(this, enabled) }
        )
        netCard.addView(divider())
        netCard.addView(
            toggleRow(getString(R.string.setting_bypass_lan), VpnSettings.bypassLan(this)) { enabled -> VpnSettings.setBypassLan(this, enabled) }
        )
        netCard.addView(divider())
        val splitRow = valueRow(getString(R.string.setting_split), splitModeLabel(VpnSettings.splitMode(this)))
        splitRow.setOnClickListener { showSplitDialog() }
        netCard.addView(splitRow)
        netCard.addView(divider())
        val mtuRow = valueRow(getString(R.string.setting_mtu), VpnSettings.mtu(this).toString())
        mtuRow.setOnClickListener { showIntDialog(R.string.setting_mtu, VpnSettings.mtu(this), 1200, 9000, R.string.toast_mtu_invalid) { v -> VpnSettings.setMtu(this, v) } }
        netCard.addView(mtuRow)
        // 4.8: Always-on VPN / Kill Switch на уровне ОС
        netCard.addView(divider())
        val alwaysonRow = valueRow(
            getString(R.string.setting_alwayson),
            getString(R.string.setting_system_opens)
        )
        alwaysonRow.setOnClickListener {
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) }
                .onFailure { toast(getString(R.string.toast_no_vpn_settings)) }
        }
        netCard.addView(alwaysonRow)
        // 4.8: системные исключения приложений (Android 15+)
        netCard.addView(divider())
        val exclusionsRow = valueRow(
            getString(R.string.setting_exclusions),
            getString(R.string.setting_system_opens)
        )
        exclusionsRow.setOnClickListener {
            runCatching {
                startActivity(Intent("android.settings.VPN_APP_EXCLUSION_SETTINGS"))
            }.onFailure {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) }
                    .onFailure { toast(getString(R.string.toast_no_vpn_settings)) }
            }
        }
        netCard.addView(exclusionsRow)
        list.addView(netCard)
    }

    private fun buildCoreSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_core)))

        val engineCard = glassCard()
        val engineRow = valueRow(
            getString(R.string.setting_engine),
            engineLabel(VpnSettings.engine(this))
        )
        engineRow.setOnClickListener { showEngineDialog() }
        engineCard.addView(engineRow)
        // 4.8: адаптивный транспорт — авто-переезд на живой профиль
        engineCard.addView(divider())
        engineCard.addView(
            toggleRow(getString(R.string.setting_transport_switch), VpnSettings.transportAutoSwitch(this)) { enabled ->
                VpnSettings.setTransportAutoSwitch(this, enabled)
            }
        )
        list.addView(engineCard)

        val sniffCard = glassCard()
        sniffCard.addView(
            toggleRow(getString(R.string.setting_sniffing), VpnSettings.sniffing(this)) { enabled -> VpnSettings.setSniffing(this, enabled) }
        )
        sniffCard.addView(divider())
        sniffCard.addView(
            toggleRow(getString(R.string.setting_route_only), VpnSettings.routeOnly(this)) { enabled -> VpnSettings.setRouteOnly(this, enabled) }
        )
        list.addView(sniffCard)

        val proxyCard = glassCard()
        proxyCard.addView(
            toggleRow(getString(R.string.setting_local_proxy), VpnSettings.localProxy(this)) { enabled -> VpnSettings.setLocalProxy(this, enabled) }
        )
        proxyCard.addView(divider())
        proxyCard.addView(
            toggleRow(getString(R.string.setting_allow_lan), VpnSettings.allowLan(this)) { enabled -> VpnSettings.setAllowLan(this, enabled) }
        )
        proxyCard.addView(divider())
        proxyCard.addView(
            toggleRow(getString(R.string.setting_dynamic_port), VpnSettings.dynamicPort(this)) { enabled -> VpnSettings.setDynamicPort(this, enabled) }
        )
        proxyCard.addView(divider())
        val portRow = valueRow(getString(R.string.setting_proxy_port), VpnSettings.socksPort(this).toString())
        portRow.setOnClickListener { showIntDialog(R.string.setting_proxy_port, VpnSettings.socksPort(this), 1024, 65535, R.string.toast_port_invalid) { v -> VpnSettings.setSocksPort(this, v) } }
        proxyCard.addView(portRow)
        proxyCard.addView(divider())
        proxyCard.addView(
            toggleRow(getString(R.string.setting_socks_udp), VpnSettings.socksUdp(this)) { enabled -> VpnSettings.setSocksUdp(this, enabled) }
        )
        list.addView(proxyCard)

        val dnsCard = glassCard()
        val remoteRow = valueRow(getString(R.string.setting_remote_dns), VpnSettings.remoteDns(this))
        remoteRow.setOnClickListener { showTextDialog(R.string.setting_remote_dns, VpnSettings.remoteDns(this)) { v -> VpnSettings.setRemoteDns(this, v) } }
        dnsCard.addView(remoteRow)
        dnsCard.addView(divider())
        val directRow = valueRow(getString(R.string.setting_direct_dns), VpnSettings.directDns(this))
        directRow.setOnClickListener { showTextDialog(R.string.setting_direct_dns, VpnSettings.directDns(this)) { v -> VpnSettings.setDirectDns(this, v) } }
        dnsCard.addView(directRow)
        list.addView(dnsCard)

        val routingCard = glassCard()
        val strategyRow = valueRow(
            getString(R.string.setting_domain_strategy),
            VpnSettings.domainStrategy(this)
        )
        strategyRow.setOnClickListener { showDomainStrategyDialog() }
        routingCard.addView(strategyRow)
        routingCard.addView(divider())
        val logRow = valueRow(getString(R.string.setting_log_level), VpnSettings.logLevel(this))
        logRow.setOnClickListener { showLogLevelDialog() }
        routingCard.addView(logRow)
        list.addView(routingCard)

        val muxCard = glassCard()
        muxCard.addView(
            toggleRow(getString(R.string.setting_mux), VpnSettings.muxEnabled(this)) { enabled -> VpnSettings.setMuxEnabled(this, enabled) }
        )
        muxCard.addView(divider())
        val muxRow = valueRow(
            getString(R.string.setting_mux_concurrency),
            VpnSettings.muxConcurrency(this).toString()
        )
        muxRow.setOnClickListener { showIntDialog(R.string.setting_mux_concurrency, VpnSettings.muxConcurrency(this), 1, 128, R.string.toast_number_invalid) { v -> VpnSettings.setMuxConcurrency(this, v) } }
        muxCard.addView(muxRow)
        list.addView(muxCard)

        val fragmentCard = glassCard()
        fragmentCard.addView(
            toggleRow(getString(R.string.setting_fragment), VpnSettings.fragmentEnabled(this)) { enabled -> VpnSettings.setFragmentEnabled(this, enabled) }
        )
        list.addView(fragmentCard)
    }

    private fun buildAdvancedSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_advanced)))

        val advancedCard = glassCard()
        advancedCard.addView(
            toggleRow(getString(R.string.setting_boot_connect), VpnSettings.bootConnect(this)) { enabled -> VpnSettings.setBootConnect(this, enabled) }
        )
        advancedCard.addView(divider())
        advancedCard.addView(
            toggleRow(getString(R.string.setting_auto_best), VpnSettings.autoBest(this)) { enabled -> VpnSettings.setAutoBest(this, enabled) }
        )
        advancedCard.addView(divider())
        advancedCard.addView(
            toggleRow(getString(R.string.setting_auto_reconnect), VpnSettings.autoReconnect(this)) { enabled -> VpnSettings.setAutoReconnect(this, enabled) }
        )
        advancedCard.addView(divider())
        advancedCard.addView(
            toggleRow(getString(R.string.setting_kill_switch), VpnSettings.killSwitch(this)) { enabled -> VpnSettings.setKillSwitch(this, enabled) }
        )
        advancedCard.addView(divider())
        advancedCard.addView(
            toggleRow(getString(R.string.setting_root_mode), VpnSettings.rootMode(this)) { enabled -> VpnSettings.setRootMode(this, enabled) }
        )
        advancedCard.addView(divider())
        val systemRow = settingRow(getString(R.string.setting_system_vpn), null)
        systemRow.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                .onFailure { toast(getString(R.string.toast_no_vpn_settings)) }
        }
        advancedCard.addView(systemRow)
        advancedCard.addView(divider())
        val clearRow = settingRow(getString(R.string.setting_clear_servers), null)
        (clearRow.getChildAt(0) as TextView).setTextColor(ThemeKit.error(this))
        clearRow.setOnClickListener {
            VpnDialog.Builder(this)
                .setTitle(getString(R.string.setting_clear_servers))
                .setMessage(getString(R.string.setting_clear_servers_confirm))
                .setPositiveButton(getString(R.string.action_delete)) { _, _ -> clearServers() }
                .setNegativeButton(getString(R.string.action_cancel), null)
                .show()
        }
        advancedCard.addView(clearRow)
        list.addView(advancedCard)
    }

    private fun buildDeviceSection() {
        list.addView(sectionLabel(getString(R.string.device_section)))
        val card = glassCard()
        card.addView(settingRow(getString(R.string.device_model), "${Build.MANUFACTURER} ${Build.MODEL}".trim()))
        card.addView(divider())
        card.addView(
            settingRow(
                getString(R.string.device_android),
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            )
        )
        card.addView(divider())
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val ramText = if (memInfo.totalMem > 0) {
            val used = memInfo.totalMem - memInfo.availMem
            "${formatBytes(used)} / ${formatBytes(memInfo.totalMem)}"
        } else {
            "?"
        }
        card.addView(settingRow(getString(R.string.device_ram), ramText))
        card.addView(divider())
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "?"
        val cpuText = "${Runtime.getRuntime().availableProcessors()} cores, $abi"
        card.addView(settingRow(getString(R.string.device_cpu), cpuText))
        card.addView(divider())
        card.addView(
            settingRow(getString(R.string.device_uptime), formatUptime(SystemClock.elapsedRealtime()))
        )
        list.addView(card)
    }

    private fun buildAboutSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_about)))
        val card = glassCard()
        card.addView(settingRow(getString(R.string.about_version), versionName()))
        card.addView(divider())
        card.addView(settingRow(getString(R.string.about_core), getString(R.string.about_core_value)))
        card.addView(divider())
        card.addView(settingRow(getString(R.string.about_protocols), getString(R.string.about_protocols_value)))
        card.addView(divider())
        card.addView(settingRow(getString(R.string.about_author), getString(R.string.about_author_value)))
        card.addView(divider())
        val updateRow = settingRow(getString(R.string.setting_check_updates), null)
        updateRow.setOnClickListener { checkForUpdates() }
        card.addView(updateRow)
        list.addView(card)
    }

    // ---------- Actions ----------

    private fun clearServers() {
        val config = VpnConfigStore.load(this)
        VpnConfigStore.save(this, config.copy(profilesJson = "", selectedProfile = 0))
        Toast.makeText(this, R.string.toast_servers_cleared, Toast.LENGTH_SHORT).show()
    }

    private fun showLanguageDialog() {
        val values = arrayOf("system", "ru")
        val labels = arrayOf(
            getString(R.string.language_system),
            getString(R.string.language_ru)
        )
        val current = values.indexOf(VpnSettings.language(this)).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_language))
            .setSingleChoiceItems(labels, current) { dialog, which ->
                VpnSettings.setLanguage(this, values[which])
                dialog.dismiss()
                applyLanguage()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    /** Применяет выбранный язык ко всему приложению (per-app locales). */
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

    private fun showRunModeDialog() {
        val values = arrayOf(VpnSettings.RUN_MODE_VPN, VpnSettings.RUN_MODE_PROXY)
        val labels = arrayOf(
            getString(R.string.run_mode_vpn),
            getString(R.string.run_mode_proxy)
        )
        val current = values.indexOf(VpnSettings.runMode(this)).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_run_mode))
            .setSingleChoiceItems(labels, current) { dialog, which ->
                VpnSettings.setRunMode(this, values[which])
                dialog.dismiss()
                rebuildAll()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showSplitDialog() {
        val modes = arrayOf(
            getString(R.string.split_off),
            getString(R.string.split_ru),
            getString(R.string.split_block),
            getString(R.string.split_allow)
        )
        val values = arrayOf(
            VpnSettings.SPLIT_MODE_OFF,
            VpnSettings.SPLIT_MODE_RU,
            VpnSettings.SPLIT_MODE_BLOCK,
            VpnSettings.SPLIT_MODE_ALLOW
        )
        val current = VpnSettings.splitMode(this)
        val checked = values.indexOf(current).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_split))
            .setSingleChoiceItems(modes, checked) { dialog, which ->
                when (values[which]) {
                    VpnSettings.SPLIT_MODE_OFF -> {
                        // Режим и список сохраняются вместе: OFF сбрасывает список.
                        VpnSettings.setSplitMode(this, VpnSettings.SPLIT_MODE_OFF)
                        VpnSettings.setSplitApps(this, emptySet())
                        rebuildAll()
                        dialog.dismiss()
                    }
                    VpnSettings.SPLIT_MODE_RU -> {
                        // Авто-режим: встроенный список российских приложений,
                        // ручной выбор не нужен.
                        VpnSettings.setSplitMode(this, VpnSettings.SPLIT_MODE_RU)
                        VpnSettings.setSplitApps(this, emptySet())
                        val found = RuBypassList.installed(this).size
                        toast(getString(R.string.split_ru_found_fmt, found))
                        rebuildAll()
                        dialog.dismiss()
                    }
                    else -> {
                        // Режим сохранится только после подтверждения в пикере.
                        dialog.dismiss()
                        showAppPicker(values[which], current)
                    }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    /** Приложение в списке выбора: метка, пакет, иконка. */
    private data class AppEntry(val label: String, val pkg: String, val icon: android.graphics.drawable.Drawable?)

    private fun showAppPicker(mode: String, previousMode: String) {
        val apps = installedApps()
        if (apps.isEmpty()) {
            toast(getString(R.string.toast_no_apps))
            return
        }
        val selected = VpnSettings.splitApps(this).toMutableSet()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        // Подсказка: когда применяются изменения
        container.addView(TextView(this).apply {
            text = getString(R.string.split_apply_hint)
            textSize = 12f
            setTextColor(ThemeKit.onSurfaceAlpha(this@SettingsActivity, 0x99))
            setPadding(0, 0, 0, dp(8))
        })
        // Счётчик выбранных + кнопка «снять всё»
        val counterBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val counter = TextView(this).apply {
            textSize = 13f
            setTextColor(ThemeKit.accent(this@SettingsActivity))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearButton = TextView(this).apply {
            text = getString(R.string.split_clear)
            textSize = 13f
            setTextColor(ThemeKit.error(this@SettingsActivity))
            isClickable = true
            isFocusable = true
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        counterBar.addView(counter)
        counterBar.addView(clearButton)
        container.addView(counterBar)
        val search = EditText(this).apply {
            hint = getString(R.string.split_search_hint)
            setSingleLine(true)
            textSize = 15f
            setTextColor(ThemeKit.onSurface(this@SettingsActivity))
            setHintTextColor(0x80787880.toInt())
            background = ContextCompat.getDrawable(this@SettingsActivity, ThemeKit.pill(this@SettingsActivity))
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
        }
        container.addView(search)
        val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listHost) }
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(420)
        )
        container.addView(scroll)

        var currentFilter = ""
        fun updateCounter() {
            counter.text = getString(R.string.split_selected_fmt, selected.size)
        }
        fun render(filter: String) {
            currentFilter = filter
            listHost.removeAllViews()
            val query = filter.trim().lowercase()
            var count = 0
            apps.forEach { app ->
                if (query.isNotEmpty() &&
                    !app.label.lowercase().contains(query) &&
                    !app.pkg.lowercase().contains(query)
                ) return@forEach
                count++
                listHost.addView(appRow(app, selected) {
                    updateCounter()
                })
            }
            if (count == 0) {
                val empty = TextView(this).apply {
                    text = getString(R.string.split_no_results)
                    textSize = 14f
                    setTextColor(ThemeKit.onSurfaceAlpha(this@SettingsActivity, 0x99))
                    setPadding(dp(8), dp(18), dp(8), dp(18))
                }
                listHost.addView(empty)
            }
        }
        clearButton.setOnClickListener {
            selected.clear()
            render(currentFilter)
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                render(search.text.toString())
            }
        })
        updateCounter()
        render("")

        // Режим и список сохраняются вместе только по «ОК». Отмена оставляет
        // предыдущие настройки. Пустой список в режиме «только выбранные»
        // убил бы интернет у всех — требуем хотя бы одно приложение.
        fun saveSelection(): Boolean {
            if (selected.isEmpty()) {
                VpnSettings.setSplitMode(this, previousMode)
                toast(getString(R.string.split_empty_warning))
                rebuildAll()
                return false
            }
            VpnSettings.setSplitMode(this, mode)
            VpnSettings.setSplitApps(this, selected)
            rebuildAll()
            return true
        }
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.split_choose_apps))
            .setView(container)
            .setPositiveButton(getString(R.string.dialog_ok)) { _, _ ->
                saveSelection()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun appRow(app: AppEntry, selected: MutableSet<String>, onChanged: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(6), dp(8))
            background = ContextCompat.getDrawable(this@SettingsActivity, ThemeKit.card(this@SettingsActivity))
            val margin = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            margin.topMargin = dp(6)
            layoutParams = margin
            isClickable = true
            isFocusable = true
        }
        val icon = android.widget.ImageView(this).apply {
            app.icon?.let { setImageDrawable(it) } ?: setImageResource(android.R.drawable.sym_def_app_icon)
            val lp = LinearLayout.LayoutParams(dp(38), dp(38))
            lp.marginEnd = dp(10)
            layoutParams = lp
        }
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this)
        title.text = app.label
        title.textSize = 15f
        title.setTextColor(ThemeKit.onSurface(this))
        val sub = TextView(this)
        sub.text = app.pkg
        sub.textSize = 11f
        sub.alpha = 0.55f
        text.addView(title)
        text.addView(sub)
        val box = android.widget.CheckBox(this).apply {
            isChecked = app.pkg in selected
            isClickable = false
            isFocusable = false
        }
        row.addView(icon)
        row.addView(text)
        row.addView(box)
        row.setOnClickListener {
            if (app.pkg in selected) {
                selected.remove(app.pkg)
                box.isChecked = false
            } else {
                selected.add(app.pkg)
                box.isChecked = true
            }
            onChanged()
        }
        return row
    }

    private fun installedApps(): List<AppEntry> = try {
        packageManager.getInstalledPackages(0)
            .mapNotNull { info ->
                val pkg = info.packageName ?: return@mapNotNull null
                if (pkg == packageName) return@mapNotNull null
                val appInfo = info.applicationInfo ?: return@mapNotNull null
                val label = try {
                    appInfo.loadLabel(packageManager)?.toString() ?: pkg
                } catch (_: Exception) {
                    pkg
                }
                val icon = try {
                    appInfo.loadIcon(packageManager) as? android.graphics.drawable.Drawable
                } catch (_: Exception) {
                    null
                }
                AppEntry(label, pkg, icon)
            }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    } catch (_: Exception) {
        emptyList()
    }

    private fun splitModeLabel(value: String): String = when (value) {
        VpnSettings.SPLIT_MODE_BLOCK -> getString(R.string.split_block)
        VpnSettings.SPLIT_MODE_ALLOW -> getString(R.string.split_allow)
        VpnSettings.SPLIT_MODE_RU -> getString(R.string.split_ru)
        else -> getString(R.string.split_off)
    }

    private fun showEngineDialog() {
        val values = arrayOf(VpnSettings.ENGINE_XRAY, VpnSettings.ENGINE_BUILTIN)
        val labels = arrayOf(
            getString(R.string.engine_xray),
            getString(R.string.engine_builtin)
        )
        val current = values.indexOf(VpnSettings.engine(this)).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_engine))
            .setSingleChoiceItems(labels, current) { dialog, which ->
                VpnSettings.setEngine(this, values[which])
                dialog.dismiss()
                rebuildAll()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun engineLabel(value: String): String = when (value) {
        VpnSettings.ENGINE_BUILTIN -> getString(R.string.engine_builtin)
        else -> getString(R.string.engine_xray)
    }

    private fun showLogLevelDialog() {
        val levels = arrayOf("debug", "info", "warning", "error", "none")
        val current = levels.indexOf(VpnSettings.logLevel(this)).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_log_level))
            .setSingleChoiceItems(levels, current) { dialog, which ->
                VpnSettings.setLogLevel(this, levels[which])
                dialog.dismiss()
                rebuildAll()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showDomainStrategyDialog() {
        val values = arrayOf("AsIs", "IPIfNonMatch")
        val current = values.indexOf(VpnSettings.domainStrategy(this)).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_domain_strategy))
            .setSingleChoiceItems(values, current) { dialog, which ->
                VpnSettings.setDomainStrategy(this, values[which])
                dialog.dismiss()
                rebuildAll()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showTextDialog(titleRes: Int, current: String, onCommit: (String) -> Unit) {
        val input = EditText(this)
        input.setText(current)
        VpnDialog.Builder(this)
            .setTitle(getString(titleRes))
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_ok)) { _, _ ->
                onCommit(input.text.toString().trim())
                rebuildAll()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showIntDialog(
        titleRes: Int,
        current: Int,
        min: Int,
        max: Int,
        errorRes: Int,
        onCommit: (Int) -> Unit
    ) {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.setText(current.toString())
        VpnDialog.Builder(this)
            .setTitle(getString(titleRes))
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_ok)) { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value != null && value in min..max) {
                    onCommit(value)
                    rebuildAll()
                } else {
                    Toast.makeText(this, errorRes, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun rebuildAll() {
        while (list.childCount > 1) {
            list.removeViewAt(1)
        }
        buildInterfaceSection()
        buildNetworkSection()
        buildCoreSection()
        buildAdvancedSection()
        buildDeviceSection()
        buildAboutSection()
    }

    private fun languageLabel(value: String): String = when (value) {
        "ru" -> getString(R.string.language_ru)
        else -> getString(R.string.language_system)
    }

    private fun runModeLabel(value: String): String = when (value) {
        VpnSettings.RUN_MODE_PROXY -> getString(R.string.run_mode_proxy)
        else -> getString(R.string.run_mode_vpn)
    }

    /** Ручная проверка обновлений с GitHub Releases. */
    private fun checkForUpdates() {
        toast(getString(R.string.update_checking))
        val currentVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (_: Exception) {
            "?"
        }
        Thread {
            val info = com.vbrowser.vpnclient.vpn.UpdateChecker.check(currentVersion)
            runOnUiThread {
                if (info == null) {
                    toast(getString(R.string.update_up_to_date))
                    return@runOnUiThread
                }
                val message = getString(R.string.update_available_msg, currentVersion, info.versionName) +
                    if (info.notes.isBlank()) "" else "\n\n" + info.notes
                VpnDialog.Builder(this)
                    .setTitle(getString(R.string.update_available_title, info.versionName))
                    .setMessage(message)
                    .setPositiveButton(getString(R.string.action_update)) { _, _ ->
                        runCatching {
                            startActivity(
                                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(info.apkUrl))
                            )
                        }
                    }
                    .setNegativeButton(getString(R.string.action_later), null)
                    .show()
            }
        }.start()
    }

    /** Выбор DNS: готовые пресеты публичных резолверов или своё значение. */
    private fun showDnsPresetDialog() {
        val presets = VpnSettings.dnsPresets()
        val current = VpnSettings.vpnDns(this)
        val options = Array(presets.size + 2) { i ->
            if (i == 0) {
                getString(R.string.dns_preset_check)
            } else if (i <= presets.size) {
                val p = presets[i - 1]
                val marker = if (p.tag.isNotEmpty()) "(" + p.tag + ") " else ""
                marker + p.label + " \u00b7 " + p.primary + " (" + p.note + ")"
            } else {
                getString(R.string.dns_preset_custom)
            }
        }
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.dns_preset_title))
            .setItems(options) { _, which ->
                when {
                    which == 0 -> runDnsAccessCheck()
                    which <= presets.size -> {
                        val p = presets[which - 1]
                        val value = p.primary + ", " + p.secondary
                        VpnSettings.setVpnDns(this, value)
                    }
                    else -> showTextDialog(R.string.setting_vpn_dns, current) { v -> VpnSettings.setVpnDns(this, v) }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    /** Параллельная проверка всех DNS-пресетов: отвечает ли сервер и есть ли доступ к нейросетям. */
    private fun runDnsAccessCheck() {
        toast(getString(R.string.dns_check_running))
        val presets = VpnSettings.dnsPresets()
        Thread {
            val results = DnsTester.testAll(presets.map { it.label to it.primary })
                .sortedWith(
                    compareByDescending<com.vbrowser.vpnclient.vpn.DnsTester.Result> { it.hasAiAccess }
                        .thenByDescending { it.aiOk }
                        .thenBy { if (it.latencyMs < 0) Int.MAX_VALUE else it.latencyMs }
                )
            val sb = StringBuilder()
            for (r in results) {
                when {
                    r.reachable -> {
                        sb.append("\u2713 ")
                        sb.append(r.label)
                        sb.append(" \u00b7 ")
                        if (r.latencyMs >= 0) {
                            sb.append(r.latencyMs).append(" \u043c\u0441 \u00b7 ")
                        }
                        sb.append(getString(R.string.dns_check_access_fmt, r.aiOk, r.aiTotal))
                        sb.append("\n")
                    }
                    else -> sb.append("\u2717 ").append(r.label).append(" \u2014 ").append(getString(R.string.dns_check_no_reply)).append("\n")
                }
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

    private fun showDesignDialog() {
        val names = arrayOf(
            getString(R.string.appearance_system),
            getString(R.string.appearance_light),
            getString(R.string.appearance_dark)
        )
        val values = arrayOf(
            ThemeKit.MODE_SYSTEM,
            ThemeKit.MODE_LIGHT,
            ThemeKit.MODE_DARK
        )
        val checked = values.indexOf(ThemeKit.current(this)).coerceAtLeast(0)
        VpnDialog.Builder(this)
            .setTitle(getString(R.string.setting_design))
            .setSingleChoiceItems(names, checked) { dialog, which ->
                dialog.dismiss()
                if (values[which] != ThemeKit.current(this)) {
                    ThemeKit.setTheme(this, values[which])
                    recreate()
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(java.util.Locale.US, "%.1f ГБ", bytes / 1073741824.0)
        bytes >= 1048576L -> String.format(java.util.Locale.US, "%.1f МБ", bytes / 1048576.0)
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f КБ", bytes / 1024.0)
        else -> "$bytes Б"
    }

    private fun formatUptime(ms: Long): String {
        val totalMinutes = ms / 60000L
        val days = totalMinutes / 1440L
        val hours = (totalMinutes % 1440L) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0 -> String.format(java.util.Locale.US, "%dd %dh %dm", days, hours, minutes)
            hours > 0 -> String.format(java.util.Locale.US, "%dh %dm", hours, minutes)
            else -> String.format(java.util.Locale.US, "%dm", minutes)
        }
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    // ---------- UI helpers ----------

    private fun sectionLabel(text: String): TextView {
        val label = TextView(this)
        label.text = text.uppercase()
        label.textSize = 13f
        label.letterSpacing = 0.08f
        label.setTypeface(label.typeface, Typeface.BOLD)
        label.alpha = 0.7f
        label.setTextColor(ThemeKit.onSurface(this))
        val params = linearParams()
        params.topMargin = dp(14)
        params.bottomMargin = dp(8)
        params.marginStart = dp(4)
        label.layoutParams = params
        return label
    }

    private fun glassCard(): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundResource(ThemeKit.card(this))
        card.layoutParams = linearParams().apply { bottomMargin = dp(12) }
        return card
    }

    private fun settingRow(title: String, value: String?): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(14), dp(16), dp(14))
        row.isClickable = true
        row.isFocusable = true
        row.foreground = ripple()

        val titleView = TextView(this)
        titleView.text = title
        titleView.textSize = 15f
        titleView.setTextColor(ThemeKit.onSurface(this))
        titleView.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(titleView)

        if (value != null) {
            val valueView = TextView(this)
            valueView.text = value
            valueView.textSize = 14f
            valueView.setTypeface(valueView.typeface, Typeface.BOLD)
            valueView.alpha = 0.75f
            valueView.setTextColor(ThemeKit.onSurface(this))
            valueView.maxLines = 2
            val valueParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            valueParams.marginStart = dp(10)
            valueView.layoutParams = valueParams
            row.addView(valueView)
        }
        return row
    }

    private fun toggleRow(title: String, checked: Boolean, onSet: (Boolean) -> Unit): LinearLayout {
        val row = settingRow(title, null)
        val switch = Switch(this)
        switch.isChecked = checked
        val track = ThemeKit.styleSwitch(this, switch)
        switch.setOnCheckedChangeListener { _, isChecked ->
            ThemeMotion.animateTrack(this, switch, track, isChecked)
            onSet(isChecked)
        }
        row.addView(switch)
        row.setOnClickListener { switch.toggle() }
        return row
    }

    private fun valueRow(title: String, value: String): LinearLayout = settingRow(title, value)

    private fun divider(): View {
        val divider = View(this)
        divider.setBackgroundColor(ThemeKit.onSurfaceAlpha(this, 0x1F))
        divider.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        )
        return divider
    }

    private fun ripple(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return ContextCompat.getDrawable(this, value.resourceId)
    }

    private fun linearParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
