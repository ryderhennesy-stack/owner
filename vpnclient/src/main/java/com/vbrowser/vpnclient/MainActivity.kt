package com.vbrowser.vpnclient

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
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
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
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.ShareLinkParser
import com.vbrowser.vpnclient.vpn.SubscriptionFetcher
import com.vbrowser.vpnclient.vpn.VpnConfig
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnTunnelService
import com.vbrowser.vpnclient.vpn.XrayProfile
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var statusMessage: TextView
    private lateinit var connectButton: Button
    private lateinit var serversContainer: LinearLayout
    private lateinit var serversEmpty: TextView

    private var currentState: String = VpnTunnelService.STATE_DISCONNECTED
    private val testExecutor: ExecutorService = Executors.newFixedThreadPool(8)

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) startVpnService()
            else toast(getString(R.string.toast_vpn_permission_denied))
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            requestVpnPermission()
        }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val state = intent?.getStringExtra(VpnTunnelService.EXTRA_STATE) ?: return
            val message = intent.getStringExtra(VpnTunnelService.EXTRA_MESSAGE)
            currentState = state
            renderState(message)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val scroll = findViewById<View>(R.id.scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        statusText = findViewById(R.id.status_text)
        statusMessage = findViewById(R.id.status_message)
        connectButton = findViewById(R.id.button_connect)
        serversContainer = findViewById(R.id.servers_container)
        serversEmpty = findViewById(R.id.servers_empty)

        connectButton.setOnClickListener {
            if (currentState == VpnTunnelService.STATE_CONNECTED ||
                currentState == VpnTunnelService.STATE_CONNECTING
            ) {
                stopVpn()
            } else {
                connect()
            }
        }

        findViewById<Button>(R.id.button_add).setOnClickListener { showAddDialog() }
        findViewById<Button>(R.id.button_refresh).setOnClickListener { refreshSubscription() }
        findViewById<Button>(R.id.button_test).setOnClickListener { testServers() }
        findViewById<Button>(R.id.button_stop_service).setOnClickListener { stopVpn() }

        renderState(null)
        renderServers()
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

    private fun connect() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) {
            toast(getString(R.string.toast_no_servers))
            showAddDialog()
            return
        }
        val config = VpnConfigStore.load(this)
        val selectedIndex = config.selectedProfile.coerceIn(0, profiles.size - 1)
        VpnConfigStore.save(
            this,
            config.copy(
                mode = VpnConfig.MODE_XRAY,
                xrayLink = config.xrayLink,
                profilesJson = ProfileStorage.toJson(profiles),
                selectedProfile = selectedIndex
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NO********IONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NO********IONS)
            return
        }
        requestVpnPermission()
    }

    private fun requestVpnPermission() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent == null) {
            startVpnService()
        } else {
            vpnPermissionLauncher.launch(prepareIntent)
        }
    }

    private fun startVpnService() {
        val intent = Intent(this, VpnTunnelService::class.java)
            .setAction(VpnTunnelService.ACTION_START)
        ContextCompat.startForegroundService(this, intent)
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
        AlertDialog.Builder(this)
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

    private fun importServers(input: String) {
        val isSubscription = input.startsWith("http://", true) || input.startsWith("https://", true)
        if (isSubscription) {
            toast(getString(R.string.toast_fetching))
            Thread {
                val fetched = SubscriptionFetcher.fetch(input)
                runOnUiThread {
                    if (fetched.isEmpty()) {
                        toast(getString(R.string.toast_subscription_failed))
                    } else {
                        saveProfiles(fetched, input)
                        toast(getString(R.string.toast_loaded_servers, fetched.size))
                    }
                }
            }.start()
        } else {
            val parsed = ShareLinkParser.parse(input)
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
            val fetched = SubscriptionFetcher.fetch(link)
            runOnUiThread {
                if (fetched.isEmpty()) {
                    toast(getString(R.string.toast_subscription_failed))
                } else {
                    saveProfiles(fetched, link)
                    toast(getString(R.string.toast_loaded_servers, fetched.size))
                }
            }
        }.start()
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

    private fun testServers() {
        val profiles = loadProfiles()
        if (profiles.isEmpty()) {
            toast(getString(R.string.toast_no_servers))
            return
        }
        toast(getString(R.string.toast_testing))
        profiles.forEachIndexed { index, profile ->
            testExecutor.execute {
                val latency = tcpPing(profile.address, profile.port)
                runOnUiThread {
                    updateServerRowLatency(index, latency)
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

    private fun updateServerRowLatency(index: Int, latency: Int) {
        val row = serversContainer.findViewWithTag<LinearLayout>("server_row_$index") ?: return
        val subtitle = row.findViewWithTag<TextView>("server_subtitle_$index") ?: return
        val base = subtitle.tag.toString().removePrefix("base_$index|")
        subtitle.text = base + when {
            latency < 0 -> " • " + getString(R.string.ping_unreachable)
            else -> " • $latency мс"
        }
    }

    private fun renderServers() {
        val profiles = loadProfiles()
        val selected = VpnConfigStore.load(this).selectedProfile
        serversContainer.removeAllViews()
        if (profiles.isEmpty()) {
            serversEmpty.visibility = View.VISIBLE
            return
        }
        serversEmpty.visibility = View.GONE
        profiles.forEachIndexed { index, profile ->
            serversContainer.addView(buildServerRow(index, profile, index == selected))
        }
    }

    private fun buildServerRow(index: Int, profile: XrayProfile, isSelected: Boolean): LinearLayout {
        val row = LinearLayout(this)
        row.tag = "server_row_$index"
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundResource(R.drawable.bg_card)
        if (isSelected) {
            row.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.row_selected)
            )
        }
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = dp(6)
        row.layoutParams = params

        val textColumn = LinearLayout(this)
        textColumn.orientation = LinearLayout.VERTICAL
        textColumn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        val name = TextView(this)
        name.text = profile.name.ifBlank { "${profile.protocol.uppercase()} ${profile.address}" }
        name.textSize = 15f
        name.setTypeface(name.typeface, Typeface.BOLD)
        textColumn.addView(name)

        val subtitle = TextView(this)
        val baseText = "${profile.protocol.uppercase()} • ${profile.address}:${profile.port}"
        subtitle.tag = "base_$index|$baseText"
        subtitle.text = baseText
        subtitle.textSize = 13f
        subtitle.setTextColor(Color.parseColor("#5F6368"))
        textColumn.addView(subtitle)

        val check = TextView(this)
        check.text = if (isSelected) "✓" else ""
        check.textSize = 20f
        check.setTextColor(ContextCompat.getColor(this, R.color.primary))
        check.setPadding(dp(8), 0, 0, 0)

        row.addView(textColumn)
        row.addView(check)

        row.setOnClickListener {
            val config = VpnConfigStore.load(this)
            VpnConfigStore.save(this, config.copy(selectedProfile = index))
            renderServers()
        }
        row.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.delete_dialog_title))
                .setMessage(getString(R.string.delete_dialog_message, name.text))
                .setPositiveButton(getString(R.string.action_delete)) { _, _ ->
                    deleteServer(index)
                }
                .setNegativeButton(getString(R.string.action_cancel), null)
                .show()
            true
        }
        return row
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
        val stateText = when (currentState) {
            VpnTunnelService.STATE_CONNECTED -> getString(R.string.status_connected)
            VpnTunnelService.STATE_CONNECTING -> getString(R.string.status_connecting)
            else -> getString(R.string.status_disconnected)
        }
        statusText.text = stateText
        val color = when (currentState) {
            VpnTunnelService.STATE_CONNECTED -> R.color.status_connected
            VpnTunnelService.STATE_CONNECTING -> R.color.primary
            else -> R.color.status_error
        }
        statusText.setTextColor(ContextCompat.getColor(this, color))
        statusMessage.text = message ?: ""
        connectButton.text = when (currentState) {
            VpnTunnelService.STATE_CONNECTED -> getString(R.string.action_disconnect)
            VpnTunnelService.STATE_CONNECTING -> getString(R.string.action_cancel_connecting)
            else -> getString(R.string.action_connect)
        }
        renderServers()
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PING_TIMEOUT_MS = 3000
    }
}
