package com.vbrowser.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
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

    private fun showServerPicker(input: String, loaded: List<XrayProfile>, fallback: List<XrayProfile>) {
        val profiles = loaded.ifEmpty { fallback }
        val names = profiles.map { it.name }.toTypedArray()
        val stored = VpnConfigStore.load(this)
        val checked = stored.selectedProfile.coerceIn(0, profiles.size - 1)
        AlertDialog.Builder(this)
            .setTitle(R.string.vpn_servers_title)
            .setSingleChoiceItems(names, checked) { dialog, which ->
                persistProfiles(input, profiles, which)
                serverSelected.text = getString(R.string.vpn_server_selected, profiles[which].name)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
        val textRes = when (state) {
            VpnTunnelService.STATE_CONNECTING -> R.string.vpn_status_connecting
            VpnTunnelService.STATE_CONNECTED -> R.string.vpn_status_connected
            else -> R.string.vpn_status_disconnected
        }
        statusView.setText(textRes)
        if (!message.isNullOrBlank()) {
            statusView.text = getString(textRes) + "\n" + message
        }
    }
}
