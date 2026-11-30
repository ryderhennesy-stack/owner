package com.vbrowser.app

import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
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
    private lateinit var permissionsSwitch: Switch
    private lateinit var dataSaverSwitch: Switch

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
        permissionsSwitch = findViewById(R.id.settings_permissions)
        dataSaverSwitch = findViewById(R.id.settings_data_saver)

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
        permissionsSwitch.isChecked = settings.sitePermissions
        dataSaverSwitch.isChecked = settings.dataSaver

        themeSpinner.onItemSelectedListener = spinnerListener { save() }
        engineSpinner.onItemSelectedListener = spinnerListener { save() }
        zoomSpinner.onItemSelectedListener = spinnerListener { save() }
        javascriptSwitch.setOnCheckedChangeListener { _, _ -> save() }
        desktopSwitch.setOnCheckedChangeListener { _, _ -> save() }
        tilesSwitch.setOnCheckedChangeListener { _, _ -> save() }
        permissionsSwitch.setOnCheckedChangeListener { _, _ -> save() }
        dataSaverSwitch.setOnCheckedChangeListener { _, _ -> save() }

        findViewById<Button>(R.id.button_passwords).setOnClickListener { showPasswordsDialog() }

        monitorCard = findViewById(R.id.device_monitor_card)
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

    private fun showPasswordsDialog() {
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(20), dp(8), dp(20), dp(8))
        populatePasswordContainer(container)
        val scroll = ScrollView(this)
        scroll.addView(container)
        AlertDialog.Builder(this)
            .setTitle(R.string.passwords_manage)
            .setView(scroll)
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun populatePasswordContainer(container: LinearLayout) {
        container.removeAllViews()
        val entries = PasswordStore.entries(this)
        if (entries.isEmpty()) {
            val empty = TextView(this)
            empty.text = getString(R.string.passwords_empty)
            val density = resources.displayMetrics.density
            empty.setPadding(0, ((12 * density).toInt()), 0, ((12 * density).toInt()))
            container.addView(empty)
        }
        entries.forEach { entry ->
            container.addView(buildPasswordRow(entry) {
                populatePasswordContainer(container)
            })
        }
        val addButton = Button(this)
        addButton.text = getString(R.string.passwords_add)
        addButton.setOnClickListener {
            showAddPasswordDialog {
                populatePasswordContainer(container)
            }
        }
        container.addView(addButton)
    }

    private fun buildPasswordRow(entry: PasswordEntry, onChanged: () -> Unit): LinearLayout {
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, dp(8), 0, dp(8))
        row.isClickable = true
        row.background = rippleDrawableCompat()
        val site = TextView(this)
        site.text = entry.site
        site.textSize = 15f
        site.setTypeface(site.typeface, android.graphics.Typeface.BOLD)
        val login = TextView(this)
        login.text = entry.login.ifBlank { "—" }
        login.textSize = 13f
        val password = TextView(this)
        password.text = "•".repeat(entry.password.length.coerceIn(4, 12))
        password.textSize = 13f
        row.addView(site)
        row.addView(login)
        row.addView(password)
        row.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(entry.site)
                .setMessage("${getString(R.string.passwords_login_hint)}: ${entry.login}\n${getString(R.string.passwords_password_hint)}: ${entry.password}")
                .setPositiveButton(R.string.action_delete) { _, _ ->
                    PasswordStore.remove(this, entry)
                    onChanged()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        return row
    }

    private fun showAddPasswordDialog(onChanged: (List<PasswordEntry>) -> Unit) {
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(20), dp(8), dp(20), 0)
        val siteInput = EditText(this)
        siteInput.hint = getString(R.string.passwords_site_hint)
        val loginInput = EditText(this)
        loginInput.hint = getString(R.string.passwords_login_hint)
        val passwordInput = EditText(this)
        passwordInput.hint = getString(R.string.passwords_password_hint)
        column.addView(siteInput)
        column.addView(loginInput)
        column.addView(passwordInput)
        AlertDialog.Builder(this)
            .setTitle(R.string.passwords_add)
            .setView(column)
            .setPositiveButton(R.string.action_add) { _, _ ->
                val site = siteInput.text.toString().trim()
                val password = passwordInput.text.toString()
                if (site.isEmpty() || password.isEmpty()) {
                    Toast.makeText(this, R.string.passwords_field_empty, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                PasswordStore.add(this, PasswordEntry(site, loginInput.text.toString().trim(), password))
                Toast.makeText(this, R.string.passwords_saved_toast, Toast.LENGTH_SHORT).show()
                onChanged(PasswordStore.entries(this))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun rippleDrawableCompat(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return ContextCompat.getDrawable(this, value.resourceId)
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
                homeTiles = tilesSwitch.isChecked,
                sitePermissions = permissionsSwitch.isChecked,
                dataSaver = dataSaverSwitch.isChecked
            )
        )
        val theme = themeValues.getOrNull(themeSpinner.selectedItemPosition)
            ?: BrowserSettings.THEME_SYSTEM
        AppTheme.apply(theme)
    }
}
