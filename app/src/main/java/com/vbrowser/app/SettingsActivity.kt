package com.vbrowser.app

import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class SettingsActivity : AppCompatActivity() {

    private lateinit var themeSpinner: Spinner
    private lateinit var engineSpinner: Spinner
    private lateinit var zoomSpinner: Spinner
    private lateinit var javascriptSwitch: Switch
    private lateinit var desktopSwitch: Switch
    private lateinit var tilesSwitch: Switch

    private lateinit var deviceInfoCard: LinearLayout
    private lateinit var monitorCard: LinearLayout
    private val refreshHandler = Handler(Looper.getMainLooper())
    private var batteryValue: TextView? = null
    private var batteryBar: ProgressBar? = null
    private var ramValue: TextView? = null
    private var ramBar: ProgressBar? = null
    private var storageValue: TextView? = null
    private var storageBar: ProgressBar? = null
    private var cpuValue: TextView? = null
    private var networkValue: TextView? = null
    private var vpnValue: TextView? = null
    private var uptimeValue: TextView? = null

    private val refreshRunnable = object : Runnable {
        override fun run() {
            updateMonitor()
            refreshHandler.postDelayed(this, 1500)
        }
    }

    private val themeValues = arrayOf(
        BrowserSettings.THEME_SYSTEM,
        BrowserSettings.THEME_LIGHT,
        BrowserSettings.THEME_DARK
    )
    private val engineValues = arrayOf(
        BrowserSettings.ENGINE_DUCKDUCKGO,
        BrowserSettings.ENGINE_GOOGLE,
        BrowserSettings.ENGINE_BING,
        BrowserSettings.ENGINE_YANDEX
    )
    private val zoomValues = intArrayOf(100, 125, 150, 175)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = findViewById<View>(R.id.settings_scroll)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        title = getString(R.string.settings_title)

        themeSpinner = findViewById(R.id.settings_theme)
        engineSpinner = findViewById(R.id.settings_engine)
        zoomSpinner = findViewById(R.id.settings_zoom)
        javascriptSwitch = findViewById(R.id.settings_javascript)
        desktopSwitch = findViewById(R.id.settings_desktop)
        tilesSwitch = findViewById(R.id.settings_tiles)

        themeSpinner.adapter = arrayAdapter(R.array.theme_names)
        engineSpinner.adapter = arrayAdapter(R.array.engine_names)
        zoomSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            zoomValues.map { "$it%" }
        )

        val settings = SettingsStore.load(this)
        themeSpinner.setSelection(themeValues.indexOf(settings.theme).coerceAtLeast(0))
        engineSpinner.setSelection(engineValues.indexOf(settings.searchEngine).coerceAtLeast(0))
        zoomSpinner.setSelection(zoomValues.indexOf(settings.textZoom).coerceAtLeast(0))
        javascriptSwitch.isChecked = settings.javaScript
        desktopSwitch.isChecked = settings.desktopByDefault
        tilesSwitch.isChecked = settings.homeTiles

        themeSpinner.onItemSelectedListener = spinnerListener { save() }
        engineSpinner.onItemSelectedListener = spinnerListener { save() }
        zoomSpinner.onItemSelectedListener = spinnerListener { save() }
        javascriptSwitch.setOnCheckedChangeListener { _, _ -> save() }
        desktopSwitch.setOnCheckedChangeListener { _, _ -> save() }
        tilesSwitch.setOnCheckedChangeListener { _, _ -> save() }

        deviceInfoCard = findViewById(R.id.device_info_card)
        monitorCard = findViewById(R.id.device_monitor_card)
        populateDeviceInfo()
        buildMonitorViews()
    }

    override fun onResume() {
        super.onResume()
        refreshHandler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        refreshHandler.removeCallbacks(refreshRunnable)
    }

    private fun populateDeviceInfo() {
        val info = DeviceMonitor.deviceInfo(this)
        addInfoRow(deviceInfoCard, R.string.device_manufacturer, info.manufacturer)
        addInfoRow(deviceInfoCard, R.string.device_model, info.model)
        addInfoRow(deviceInfoCard, R.string.device_android, "${info.androidVersion} (API ${info.sdk})")
        addInfoRow(deviceInfoCard, R.string.device_patch, info.securityPatch)
        addInfoRow(deviceInfoCard, R.string.device_build, info.buildId)
        addInfoRow(deviceInfoCard, R.string.device_kernel, info.kernel)
        addInfoRow(deviceInfoCard, R.string.device_screen, info.screen)
        addInfoRow(deviceInfoCard, R.string.device_cpu, "${info.cpu}, ${info.cores}")
        addInfoRow(deviceInfoCard, R.string.device_webview, info.webviewVersion)
    }

    private fun addInfoRow(parent: LinearLayout, labelRes: Int, value: String) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(4), 0, dp(4))
        row.gravity = Gravity.CENTER_VERTICAL
        val label = TextView(this)
        label.text = getString(labelRes)
        label.textSize = 15f
        label.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val valueView = TextView(this)
        valueView.text = value
        valueView.textSize = 15f
        valueView.gravity = Gravity.END
        valueView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        row.addView(label)
        row.addView(valueView)
        parent.addView(row)
    }

    private fun buildMonitorViews() {
        batteryValue = addMonitorRow(R.string.monitor_battery, withBar = true).second
        batteryBar = lastMonitorBar
        ramValue = addMonitorRow(R.string.monitor_ram, withBar = true).second
        ramBar = lastMonitorBar
        storageValue = addMonitorRow(R.string.monitor_storage, withBar = true).second
        storageBar = lastMonitorBar
        cpuValue = addMonitorRow(R.string.monitor_cpu, withBar = false).second
        networkValue = addMonitorRow(R.string.monitor_network, withBar = false).second
        vpnValue = addMonitorRow(R.string.monitor_vpn, withBar = false).second
        uptimeValue = addMonitorRow(R.string.monitor_uptime, withBar = false).second
    }

    private var lastMonitorBar: ProgressBar? = null

    private fun addMonitorRow(labelRes: Int, withBar: Boolean): Pair<TextView, TextView> {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, dp(6), 0, dp(6))
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        val label = TextView(this)
        label.text = getString(labelRes)
        label.textSize = 15f
        label.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val value = TextView(this)
        value.textSize = 15f
        value.gravity = Gravity.END
        value.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        line.addView(label)
        line.addView(value)
        row.addView(line)
        if (withBar) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
            bar.max = 100
            bar.progressTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary))
            bar.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(8)
            ).apply { topMargin = dp(4) }
            row.addView(bar)
            lastMonitorBar = bar
        }
        monitorCard.addView(row)
        return label to value
    }

    private fun updateMonitor() {
        val snap = DeviceMonitor.snapshot(this)
        batteryValue?.text = if (snap.batteryPercent >= 0) {
            if (snap.batteryCharging) {
                "${snap.batteryPercent}% (${getString(R.string.monitor_battery_charging)})"
            } else {
                "${snap.batteryPercent}%"
            }
        } else {
            "-"
        }
        batteryBar?.progress = snap.batteryPercent.coerceIn(0, 100)
        ramValue?.text = "${DeviceMonitor.formatBytes(snap.ramUsed)} / ${DeviceMonitor.formatBytes(snap.ramTotal)}"
        ramBar?.progress = snap.ramUsedPercent
        storageValue?.text = "${DeviceMonitor.formatBytes(snap.storageTotal - snap.storageFree)} / ${DeviceMonitor.formatBytes(snap.storageTotal)}"
        storageBar?.progress = snap.storageUsedPercent
        cpuValue?.text = if (snap.cpuPercent < 0) {
            getString(R.string.monitor_cpu_measuring)
        } else {
            "${snap.cpuPercent}%"
        }
        networkValue?.text = when (snap.network) {
            DeviceMonitor.NETWORK_WIFI -> getString(R.string.network_wifi)
            DeviceMonitor.NETWORK_MOBILE -> getString(R.string.network_mobile)
            else -> getString(R.string.network_none)
        }
        vpnValue?.text = if (snap.vpnRunning) {
            getString(R.string.vpn_status_connected)
        } else {
            getString(R.string.vpn_status_disconnected)
        }
        uptimeValue?.text = DeviceMonitor.formatUptime(snap.uptimeMs)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun arrayAdapter(resId: Int): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, resources.getStringArray(resId))

    private fun spinnerListener(action: () -> Unit): AdapterView.OnItemSelectedListener =
        object : AdapterView.OnItemSelectedListener {
            private var first = true
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (first) {
                    first = false
                    return
                }
                action()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

    private fun save() {
        val current = SettingsStore.load(this)
        SettingsStore.save(
            this,
            current.copy(
                theme = themeValues.getOrNull(themeSpinner.selectedItemPosition) ?: current.theme,
                searchEngine = engineValues.getOrNull(engineSpinner.selectedItemPosition)
                    ?: current.searchEngine,
                textZoom = zoomValues.getOrNull(zoomSpinner.selectedItemPosition) ?: current.textZoom,
                javaScript = javascriptSwitch.isChecked,
                desktopByDefault = desktopSwitch.isChecked,
                homeTiles = tilesSwitch.isChecked
            )
        )
        val theme = themeValues.getOrNull(themeSpinner.selectedItemPosition)
            ?: BrowserSettings.THEME_SYSTEM
        AppTheme.apply(theme)
    }
}
