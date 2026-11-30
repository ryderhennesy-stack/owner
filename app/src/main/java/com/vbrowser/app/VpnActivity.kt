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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.vbrowser.app.vpn.VpnConfig
import com.vbrowser.app.vpn.VpnConfigStore
import com.vbrowser.app.vpn.VpnTunnelService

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
        VpnConfigStore.save(
            this,
            VpnConfig(
                mode = selectedMode(),
                serverHost = hostField.text.toString().trim(),
                serverPort = portField.text.toString().trim().toIntOrNull()?.coerceIn(1, 65535) ?: 1080,
                username = usernameField.text.toString().trim(),
                password = passwordField.text.toString(),
                xrayLink = xrayLinkField.text.toString().trim()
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
