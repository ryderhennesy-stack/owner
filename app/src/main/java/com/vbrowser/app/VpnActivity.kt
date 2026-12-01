package com.vbrowser.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.vbrowser.app.vpn.ProfileStorage
import com.vbrowser.app.vpn.ShareLinkParser
import com.vbrowser.app.vpn.SubscriptionFetcher
import com.vbrowser.app.vpn.VpnConfig
import com.vbrowser.app.vpn.VpnConfigStore
import com.vbrowser.app.vpn.VpnTunnelService
import com.vbrowser.app.vpn.XrayProfile
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

class VpnActivity : AppCompatActivity() {

    private lateinit var modeGroup: RadioGroup
    private lateinit var xrayPanel: View
    private lateinit var xrayLinkField: EditText
    private lateinit var socksPanel: View
    private lateinit var hostField: EditText
    private lateinit var portField: EditText
    private lateinit var usernameField: EditText
    private lateinit var passwordField: EditText
    private lateinit var statusView: TextView
    private lateinit var serverSelected: TextView
    private lateinit var buttonServers: Button

    private val pingExecutor = Executors.newFixedThreadPool(8)
    private val pingResults = HashMap<Int, Int>()
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var currentState: String = VpnTunnelService.STATE_DISCONNECTED

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) startVpnService()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            startVpnService()
        }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val state = intent?.getStringExtra(VpnTunnelService.EXTRA_STATE) ?: return
            val message = intent.getStringExtra(VpnTunnelService.EXTRA_MESSAGE)
            renderState(state, message)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vpn)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = findViewById<View>(R.id.vpn_root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        modeGroup = findViewById(R.id.vpn_mode_group)
        xrayPanel = findViewById(R.id.vpn_xray_panel)
        xrayLinkField = findViewById(R.id.vpn_xray_link)
        socksPanel = findViewById(R.id.vpn_socks_panel)
        hostField = findViewById(R.id.vpn_host)
        portField = findViewById(R.id.vpn_port)
        usernameField = findViewById(R.id.vpn_username)
        passwordField = findViewById(R.id.vpn_password)
        statusView = findViewById(R.id.vpn_status)
        serverSelected = findViewById(R.id.vpn_server_selected)
        buttonServers = findViewById(R.id.button_servers)

        val config = VpnConfigStore.load(this)
        if (config.mode == VpnConfig.MODE_XRAY) {
            modeGroup.check(R.id.vpn_mode_xray)
        } else {
            modeGroup.check(R.id.vpn_mode_socks5)
        }
        xrayLinkField.setText(config.xrayLink)
        hostField.setText(config.serverHost)
        portField.setText(config.serverPort.toString())
        usernameField.setText(config.username)
        passwordField.setText(config.password)

        modeGroup.setOnCheckedChangeListener { _, _ -> updatePanels() }
        updatePanels()
        renderSelectedServer()

        buttonServers.setOnClickListener { showServerDialog() }

        findViewById<Button>(R.id.button_connect).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startVpnService()
            }
        }

        findViewById<Button>(R.id.button_disconnect).setOnClickListener {
            val stopIntent = Intent(this, VpnTunnelService::class.java)
                .setAction(VpnTunnelService.ACTION_STOP)
            startService(stopIntent)
        }

        findViewById<Button>(R.id.button_reconnect).setOnClickListener {
            if (currentState != VpnTunnelService.STATE_DISCONNECTED) {
                stopVpn()
                reconnectHandler.postDelayed({ startVpnService() }, RECONNECT_DELAY_MS)
            } else {
                startVpnService()
            }
        }

        renderState(VpnTunnelService.STATE_DISCONNECTED, null)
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

    override fun onStop() {
        super.onStop()
        unregisterReceiver(stateReceiver)
    }

    private fun updatePanels() {
        val xrayMode = modeGroup.checkedRadioButtonId == R.id.vpn_mode_xray
        xrayPanel.visibility = if (xrayMode) View.VISIBLE else View.GONE
        socksPanel.visibility = if (xrayMode) View.GONE else View.VISIBLE
    }

    private fun selectedMode(): String =
        if (modeGroup.checkedRadioButtonId == R.id.vpn_mode_xray) {
            VpnConfig.MODE_XRAY
        } else {
            VpnConfig.MODE_SOCKS5
        }

    private fun saveConfig() {
        val stored = VpnConfigStore.load(this)
        val link = xrayLinkField.text.toString().trim()
        val linkChanged = link != stored.xrayLink
        VpnConfigStore.save(
            this,
            stored.copy(
                mode = selectedMode(),
                serverHost = hostField.text.toString().trim(),
                serverPort = portField.text.toString().trim().toIntOrNull()?.coerceIn(1, 65535) ?: 1080,
                username = usernameField.text.toString().trim(),
                password = passwordField.text.toString(),
                xrayLink = link,
                profilesJson = if (linkChanged) "" else stored.profilesJson,
                selectedProfile = if (linkChanged) 0 else stored.selectedProfile
            )
        )
    }

    private fun renderSelectedServer() {
        val stored = VpnConfigStore.load(this)
        val profiles = ProfileStorage.fromJson(stored.profilesJson)
        if (profiles.isEmpty()) {
            serverSelected.setText(R.string.vpn_server_none)
        } else {
            val index = stored.selectedProfile.coerceIn(0, profiles.size - 1)
            serverSelected.text = getString(R.string.vpn_server_selected, profiles[index].name)
        }
    }

    private fun showServerDialog() {
        val input = xrayLinkField.text.toString().trim()
        if (input.isEmpty()) {
            Toast.makeText(this, R.string.vpn_error_empty_link, Toast.LENGTH_SHORT).show()
            return
        }
        buttonServers.isEnabled = false
        serverSelected.setText(R.string.vpn_servers_loading)
        Thread {
            val loaded = resolveProfiles(input)
            val cached = ProfileStorage.fromJson(VpnConfigStore.load(this).profilesJson)
            val profiles = loaded.ifEmpty { cached }
            runOnUiThread {
                buttonServers.isEnabled = true
                if (profiles.isEmpty()) {
                    serverSelected.setText(R.string.vpn_server_none)
                    Toast.makeText(this, R.string.vpn_error_no_servers, Toast.LENGTH_LONG).show()
                } else {
                    showServerPicker(input, loaded, profiles)
                }
            }
        }.start()
    }

    private fun resolveProfiles(input: String): List<XrayProfile> =
        if (input.startsWith("http://", true) || input.startsWith("https://", true)) {
            SubscriptionFetcher.fetch(input)
        } else {
            ShareLinkParser.parseAuto(input)
        }

    private fun stopVpn() {
        startService(
            Intent(this, VpnTunnelService::class.java).setAction(VpnTunnelService.ACTION_STOP)
        )
    }

    private fun showServerPicker(input: String, loaded: List<XrayProfile>, fallback: List<XrayProfile>) {
        var profiles = loaded.ifEmpty { fallback }
        var checked = VpnConfigStore.load(this).selectedProfile.coerceIn(0, profiles.size - 1)
        pingResults.clear()

        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(12), dp(4), dp(12), dp(8))

        val header = TextView(this)
        header.textSize = 13f
        header.setTextColor(Color.parseColor("#5F6368"))
        column.addView(header)

        val listContainer = LinearLayout(this)
        listContainer.orientation = LinearLayout.VERTICAL
        column.addView(listContainer)

        val buttonsRow = LinearLayout(this)
        buttonsRow.orientation = LinearLayout.HORIZONTAL
        val testButton = Button(this)
        testButton.text = getString(R.string.vpn_action_test)
        testButton.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val refreshButton = Button(this)
        refreshButton.text = getString(R.string.vpn_action_refresh)
        refreshButton.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        buttonsRow.addView(testButton)
        buttonsRow.addView(refreshButton)
        column.addView(buttonsRow)

        val scroll = ScrollView(this)
        scroll.addView(column)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.vpn_servers_title)
            .setView(scroll)
            .setNegativeButton(R.string.cancel, null)
            .create()

        fun renderRows() {
            header.text = if (pingResults.isEmpty()) {
                getString(R.string.vpn_servers_count, profiles.size)
            } else {
                val alive = pingResults.values.count { it >= 0 }
                getString(R.string.vpn_ping_available, alive, profiles.size)
            }
            listContainer.removeAllViews()
            profiles.forEachIndexed { index, profile ->
                listContainer.addView(
                    buildPickerRow(
                        profile, index, index == checked,
                        dp = dp,
                        onSelect = {
                            checked = index
                            persistProfiles(input, profiles, index)
                            serverSelected.text = serverLabel(profiles[index], index)
                            dialog.dismiss()
                        },
                        onTestSingle = { pingServers(listOf(index), profiles, ::renderRows)
                        }
                    )
                )
            }
        }

        testButton.setOnClickListener {
            Toast.makeText(this, R.string.vpn_ping_testing, Toast.LENGTH_SHORT).show()
            pingServers(profiles.indices.toList(), profiles) { renderRows() }
        }
        refreshButton.isVisibleOrGone(input.startsWith("http://", true) || input.startsWith("https://", true))
        refreshButton.setOnClickListener {
            refreshButton.isEnabled = false
            testButton.isEnabled = false
            Toast.makeText(this, R.string.vpn_fetching, Toast.LENGTH_SHORT).show()
            Thread {
                val fetched = SubscriptionFetcher.fetch(input)
                runOnUiThread {
                    refreshButton.isEnabled = true
                    testButton.isEnabled = true
                    if (fetched.isEmpty()) {
                        Toast.makeText(this, R.string.vpn_subscription_failed, Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    val oldSelected = profiles.getOrNull(checked)
                    profiles = fetched
                    checked = fetched.indexOfFirst {
                        oldSelected != null && it.name == oldSelected.name &&
                            it.address == oldSelected.address && it.port == oldSelected.port
                    }.takeIf { it >= 0 } ?: 0
                    pingResults.clear()
                    persistProfiles(input, profiles, checked)
                    serverSelected.text = serverLabel(profiles[checked], checked)
                    Toast.makeText(
                        this,
                        getString(R.string.vpn_subscription_updated, profiles.size),
                        Toast.LENGTH_SHORT
                    ).show()
                    renderRows()
                }
            }.start()
        }

        renderRows()
        dialog.show()
    }

    private fun serverLabel(profile: XrayProfile, index: Int): String {
        val base = getString(R.string.vpn_server_selected, profile.name.ifBlank { "#${index + 1}" })
        val ping = pingResults[index]
        return if (ping == null) {
            base
        } else if (ping < 0) {
            base + " • " + getString(R.string.vpn_ping_unreachable)
        } else {
            base + " • " + getString(R.string.vpn_ping_ms, ping)
        }
    }

    private fun buildPickerRow(
        profile: XrayProfile,
        index: Int,
        isSelected: Boolean,
        dp: (Int) -> Int,
        onSelect: () -> Unit,
        onTestSingle: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(dp(12), dp(10), dp(12), dp(10))
        row.isClickable = true
        row.background = selectableBackground()
        if (isSelected) {
            row.setBackgroundColor(ContextCompat.getColor(this, R.color.row_selected))
        }
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        val name = TextView(this)
        name.text = profile.name.ifBlank { "${profile.protocol.uppercase()} ${profile.address}" }
        name.textSize = 15f
        name.setTypeface(name.typeface, Typeface.BOLD)
        row.addView(name)

        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        val subtitle = TextView(this)
        subtitle.text = "${profile.protocol.uppercase()} • ${profile.address}:${profile.port}"
        subtitle.textSize = 13f
        subtitle.setTextColor(Color.parseColor("#5F6368"))
        subtitle.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val ping = pingResults[index]
        val pingBadge = TextView(this)
        pingBadge.textSize = 13f
        when {
            ping == null -> {
                pingBadge.text = ""
            }
            ping < 0 -> {
                pingBadge.text = getString(R.string.vpn_ping_unreachable)
                pingBadge.setTextColor(ContextCompat.getColor(this, R.color.status_error))
            }
            ping <= PING_GOOD_MS -> {
                pingBadge.text = getString(R.string.vpn_ping_ms, ping)
                pingBadge.setTextColor(ContextCompat.getColor(this, R.color.status_connected))
            }
            else -> {
                pingBadge.text = getString(R.string.vpn_ping_ms, ping)
                pingBadge.setTextColor(Color.parseColor("#E08A00"))
            }
        }
        line.addView(subtitle)
        line.addView(pingBadge)
        row.addView(line)

        row.setOnClickListener { onSelect() }
        row.setOnLongClickListener {
            Toast.makeText(this, R.string.vpn_ping_testing_one, Toast.LENGTH_SHORT).show()
            onTestSingle()
            true
        }
        return row
    }

    private fun pingServers(indices: List<Int>, profiles: List<XrayProfile>, onUpdate: () -> Unit) {
        indices.forEach { index ->
            val profile = profiles.getOrNull(index) ?: return@forEach
            pingExecutor.execute {
                val latency = tcpPing(profile.address, profile.port)
                synchronized(pingResults) {
                    pingResults[index] = latency
                }
                runOnUiThread { onUpdate() }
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

    private fun selectableBackground(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return ContextCompat.getDrawable(this, value.resourceId)
    }

    private fun Button.isVisibleOrGone(visible: Boolean) {
        visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun persistProfiles(input: String, profiles: List<XrayProfile>, selected: Int) {
        val stored = VpnConfigStore.load(this)
        VpnConfigStore.save(
            this,
            stored.copy(
                xrayLink = input,
                profilesJson = ProfileStorage.toJson(profiles),
                selectedProfile = selected
            )
        )
    }

    private fun startVpnService() {
        saveConfig()
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
            return
        }
        startService(
            Intent(this, VpnTunnelService::class.java).setAction(VpnTunnelService.ACTION_START)
        )
    }

    private fun renderState(state: String, message: String?) {
        currentState = state
        val textRes = when (state) {
            VpnTunnelService.STATE_CONNECTING -> R.string.vpn_status_connecting
            VpnTunnelService.STATE_CONNECTED -> R.string.vpn_status_connected
            else -> R.string.vpn_status_disconnected
        }
        statusView.setText(textRes)
        if (!message.isNullOrBlank()) {
            statusView.text = getString(textRes) + "\n" + message
        }
        if (state == VpnTunnelService.STATE_DISCONNECTED) {
            renderSelectedServer()
        }
    }

    companion object {
        private const val PING_TIMEOUT_MS = 3000
        private const val PING_GOOD_MS = 200
        private const val RECONNECT_DELAY_MS = 1000L
    }
}
