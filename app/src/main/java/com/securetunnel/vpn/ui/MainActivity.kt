package com.securetunnel.vpn.ui

import android.content.Intent
import android.net.VpnService
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.securetunnel.vpn.R
import com.securetunnel.vpn.core.VpnStateBus
import com.securetunnel.vpn.core.VpnStatus
import com.securetunnel.vpn.core.VpnTunnelService
import com.securetunnel.vpn.core.VpnUiState
import com.securetunnel.vpn.core.XrayManager
import com.securetunnel.vpn.data.ProfileStore
import com.securetunnel.vpn.data.ServerProfile
import com.securetunnel.vpn.data.ShareLinkParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var btnConnect: MaterialButton
    private lateinit var tvStatus: TextView
    private lateinit var tvTimer: TextView
    private lateinit var tvUp: TextView
    private lateinit var tvDown: TextView
    private lateinit var tvLatency: TextView
    private lateinit var tvServerName: TextView
    private lateinit var tvServerInfo: TextView
    private lateinit var statusDot: ImageView
    private var latencyTesting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))

        applyInsets()

        btnConnect = findViewById(R.id.btnConnect)
        tvStatus = findViewById(R.id.tvStatus)
        tvTimer = findViewById(R.id.tvTimer)
        tvUp = findViewById(R.id.tvUp)
        tvDown = findViewById(R.id.tvDown)
        tvLatency = findViewById(R.id.tvLatency)
        tvServerName = findViewById(R.id.tvServerName)
        tvServerInfo = findViewById(R.id.tvServerInfo)
        statusDot = findViewById(R.id.statusDot)
        findViewById<TextView>(R.id.tvVersion).text =
            getString(R.string.version, packageManager.getPackageInfo(packageName, 0).versionName ?: "?") +
                "  ·  " + getString(R.string.core_version, XrayManager.version())

        btnConnect.setOnClickListener {
            when (VpnStateBus.state.value.status) {
                VpnStatus.CONNECTED, VpnStatus.CONNECTING -> VpnTunnelService.stop(this)
                else -> startVpn()
            }
        }
        findViewById<View>(R.id.cardServer).setOnClickListener {
            startActivity(Intent(this, ServersActivity::class.java))
        }

        lifecycleScope.launch {
            VpnStateBus.state.collect { render(it) }
        }
        lifecycleScope.launch {
            while (isActive) {
                delay(1000)
                updateTimer(VpnStateBus.state.value)
            }
        }

        handleViewIntent(intent)
    }

    private fun applyInsets() {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.navigationBars()
            )
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        val link = intent?.dataString ?: return
        val profile = ShareLinkParser.parseLink(link) ?: return
        if (ProfileStore.add(profile)) {
            ProfileStore.setSelected(profile.id)
            Snackbar.make(btnConnect, getString(R.string.config_imported), Snackbar.LENGTH_SHORT).show()
            renderServer()
        }
    }

    private fun startVpn() {
        if (ProfileStore.getSelected() == null) {
            Snackbar.make(btnConnect, getString(R.string.err_no_servers), Snackbar.LENGTH_LONG).show()
            return
        }
        val intent = VpnService.prepare(this)
        if (intent == null) {
            VpnTunnelService.start(this)
        } else {
            startActivityForResult(intent, REQ_VPN)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                VpnTunnelService.start(this)
            } else {
                Snackbar.make(btnConnect, getString(R.string.err_vpn_denied), Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun render(state: VpnUiState) {
        val status = state.status
        tvStatus.text = when (status) {
            VpnStatus.DISCONNECTED -> getString(R.string.status_disconnected)
            VpnStatus.CONNECTING -> getString(R.string.status_connecting)
            VpnStatus.CONNECTED -> getString(R.string.status_connected)
            VpnStatus.STOPPING -> getString(R.string.status_stopping)
        }
        btnConnect.text = if (status == VpnStatus.CONNECTED || status == VpnStatus.CONNECTING) {
            getString(R.string.btn_disconnect)
        } else {
            getString(R.string.btn_connect)
        }
        val btnColor = when (status) {
            VpnStatus.CONNECTED -> getColor(R.color.primary_dark)
            VpnStatus.DISCONNECTED -> getColor(R.color.primary)
            else -> getColor(R.color.surface_variant)
        }
        btnConnect.backgroundTintList = ColorStateList.valueOf(btnColor)
        val dotColor = when (status) {
            VpnStatus.CONNECTED -> getColor(R.color.green)
            VpnStatus.DISCONNECTED -> getColor(R.color.on_surface_variant)
            else -> getColor(R.color.amber)
        }
        statusDot.setImageDrawable(null)
        val d = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.dot_neutral)!!.mutate()
        DrawableCompat.setTint(d, dotColor)
        statusDot.setImageDrawable(d)
        tvUp.text = FormatUtils.bytes(state.uplink)
        tvDown.text = FormatUtils.bytes(state.downlink)
        updateTimer(state)
        state.lastError?.let {
            Snackbar.make(btnConnect, it, Snackbar.LENGTH_LONG).show()
            VpnStateBus.update { s -> s.copy(lastError = null) }
        }
        if (status == VpnStatus.CONNECTED && !latencyTesting) {
            testLatency()
        }
    }

    private fun updateTimer(state: VpnUiState) {
        if (state.status == VpnStatus.CONNECTED && state.connectedSince > 0) {
            val sec = (android.os.SystemClock.elapsedRealtime() - state.connectedSince) / 1000
            tvTimer.text = String.format(java.util.Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
            tvTimer.visibility = View.VISIBLE
        } else {
            tvTimer.visibility = View.INVISIBLE
        }
    }

    private fun renderServer() {
        val server: ServerProfile? = ProfileStore.getSelected()
        tvServerName.text = server?.displayName ?: getString(R.string.no_server_selected)
        tvServerInfo.text = server?.let {
            "${it.type.uppercase()} · ${it.address}:${it.port} · ${it.network}/${it.security}"
        } ?: ""
    }

    private fun testLatency() {
        if (latencyTesting) return
        latencyTesting = true
        tvLatency.text = getString(R.string.latency_testing)
        lifecycleScope.launch(Dispatchers.IO) {
            val delay = XrayManager.measureCurrentDelay("https://www.gstatic.com/generate_204")
            launch(Dispatchers.Main) {
                latencyTesting = false
                tvLatency.text = if (delay != null) {
                    getString(R.string.latency_ms, delay.toInt())
                } else {
                    getString(R.string.latency_fail)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        renderServer()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_servers -> { startActivity(Intent(this, ServersActivity::class.java)); true }
        R.id.action_settings -> { startActivity(Intent(this, SettingsActivity::class.java)); true }
        else -> super.onOptionsItemSelected(item)
    }

    private companion object {
        const val REQ_VPN = 2001
    }
}
