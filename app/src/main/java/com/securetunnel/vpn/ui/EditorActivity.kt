package com.securetunnel.vpn.ui

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CheckBox
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.securetunnel.vpn.R
import com.securetunnel.vpn.data.ConfigType
import com.securetunnel.vpn.data.ProfileStore
import com.securetunnel.vpn.data.ServerProfile

class EditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "id"
        private val FLOWS = arrayOf("", "xtls-rprx-vision", "xtls-rprx-direct")
        private val NETWORKS = arrayOf("tcp", "ws", "grpc", "httpupgrade")
        private val SECURITIES = arrayOf("none", "tls", "reality")
        private val FINGERPRINTS = arrayOf("", "chrome", "firefox", "safari", "ios", "android", "edge", "random")
        private val HEADER_TYPES = arrayOf("", "http")
    }

    private var editing: ServerProfile? = null
    private var isNew = false

    private lateinit var tilMethod: TextInputLayout
    private lateinit var tilEncryption: TextInputLayout
    private lateinit var tilFlow: TextInputLayout
    private lateinit var tilPbk: TextInputLayout
    private lateinit var tilSid: TextInputLayout
    private lateinit var tilPath: TextInputLayout
    private lateinit var tilHost: TextInputLayout
    private lateinit var tilGrpc: TextInputLayout
    private lateinit var cbGrpcMode: CheckBox
    private lateinit var tilHeaderType: TextInputLayout
    private lateinit var etSecret: TextInputEditText
    private lateinit var spType: AutoCompleteTextView
    private lateinit var spNetwork: AutoCompleteTextView
    private lateinit var spSecurity: AutoCompleteTextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.navigationBars()
            )
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        tilMethod = findViewById(R.id.tilMethod)
        tilEncryption = findViewById(R.id.tilEncryption)
        tilFlow = findViewById(R.id.tilFlow)
        tilPbk = findViewById(R.id.tilPbk)
        tilSid = findViewById(R.id.tilSid)
        tilPath = findViewById(R.id.tilPath)
        tilHost = findViewById(R.id.tilHost)
        tilGrpc = findViewById(R.id.tilGrpc)
        cbGrpcMode = findViewById(R.id.cbGrpcMode)
        tilHeaderType = findViewById(R.id.tilHeaderType)
        etSecret = findViewById(R.id.etSecret)
        spType = findViewById(R.id.spType)
        spNetwork = findViewById(R.id.spNetwork)
        spSecurity = findViewById(R.id.spSecurity)

        setupSpinners()

        val id = intent.getStringExtra(EXTRA_ID)
        editing = ProfileStore.getServers().firstOrNull { it.id == id }
        isNew = editing == null
        if (isNew) {
            supportActionBar?.title = getString(R.string.title_add_server)
            editing = ServerProfile(id = ProfileStore.newId())
        } else {
            fill(editing!!)
        }

        spType.setOnItemClickListener { _, _, _, _ -> applyVisibility() }
        spNetwork.setOnItemClickListener { _, _, _, _ -> applyVisibility() }
        spSecurity.setOnItemClickListener { _, _, _, _ -> applyVisibility() }

        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener { save() }
        applyVisibility()
    }

    private fun setupSpinners() {
        val typeLabels = ConfigType.entries.map { it.name }.toTypedArray()
        spType.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, typeLabels))
        spNetwork.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, NETWORKS))
        spSecurity.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, SECURITIES))
        findViewById<AutoCompleteTextView>(R.id.spFingerprint).setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, FINGERPRINTS)
        )
        findViewById<AutoCompleteTextView>(R.id.spHeaderType).setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, HEADER_TYPES)
        )
        findViewById<AutoCompleteTextView>(R.id.spFlow).setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, FLOWS)
        )
    }

    private fun fill(p: ServerProfile) {
        findViewById<TextInputEditText>(R.id.etName).setText(p.name)
        spType.setText(p.configType.name, false)
        findViewById<TextInputEditText>(R.id.etAddress).setText(p.address)
        findViewById<TextInputEditText>(R.id.etPort).setText(p.port.toString())
        etSecret.setText(if (p.configType == ConfigType.SHADOWSOCKS) p.password else p.uuid)
        findViewById<TextInputEditText>(R.id.etMethod).setText(p.method)
        findViewById<TextInputEditText>(R.id.etEncryption).setText(p.encryption)
        findViewById<AutoCompleteTextView>(R.id.spFlow).setText(p.flow, false)
        spNetwork.setText(p.network, false)
        spSecurity.setText(p.security, false)
        findViewById<TextInputEditText>(R.id.etSni).setText(p.sni)
        findViewById<AutoCompleteTextView>(R.id.spFingerprint).setText(p.fingerprint, false)
        findViewById<TextInputEditText>(R.id.etAlpn).setText(p.alpn)
        findViewById<TextInputEditText>(R.id.etPbk).setText(p.publicKey)
        findViewById<TextInputEditText>(R.id.etSid).setText(p.shortId)
        findViewById<TextInputEditText>(R.id.etPath).setText(p.path)
        findViewById<TextInputEditText>(R.id.etHost).setText(p.host)
        findViewById<TextInputEditText>(R.id.etGrpcService).setText(p.grpcService)
        cbGrpcMode.isChecked = p.grpcMode
        findViewById<AutoCompleteTextView>(R.id.spHeaderType).setText(p.headerType, false)
        findViewById<CheckBox>(R.id.cbMux).isChecked = p.muxEnabled
    }

    private fun applyVisibility() {
        val type = typeOrNull() ?: return
        val network = spNetwork.text?.toString() ?: "tcp"
        val security = spSecurity.text?.toString() ?: "none"

        when (type) {
            ConfigType.SHADOWSOCKS -> {
                tilMethod.visibility = View.VISIBLE
                tilEncryption.visibility = View.GONE
                etSecret.hint = getString(R.string.field_password)
                tilFlow.visibility = View.GONE
                tilPbk.visibility = View.GONE
                tilSid.visibility = View.GONE
                spSecurity.setText("none", false)
                spSecurity.isEnabled = false
            }
            ConfigType.VMESS -> {
                tilMethod.visibility = View.GONE
                tilEncryption.visibility = View.VISIBLE
                etSecret.hint = getString(R.string.field_uuid)
                tilFlow.visibility = View.GONE
                tilPbk.visibility = if (security == "reality") View.VISIBLE else View.GONE
                tilSid.visibility = if (security == "reality") View.VISIBLE else View.GONE
                spSecurity.isEnabled = true
            }
            ConfigType.VLESS -> {
                tilMethod.visibility = View.GONE
                tilEncryption.visibility = View.GONE
                etSecret.hint = getString(R.string.field_uuid)
                tilFlow.visibility = View.VISIBLE
                tilPbk.visibility = if (security == "reality") View.VISIBLE else View.GONE
                tilSid.visibility = if (security == "reality") View.VISIBLE else View.GONE
                spSecurity.isEnabled = true
            }
            ConfigType.TROJAN -> {
                tilMethod.visibility = View.GONE
                tilEncryption.visibility = View.GONE
                etSecret.hint = getString(R.string.field_password)
                tilFlow.visibility = View.GONE
                tilPbk.visibility = if (security == "reality") View.VISIBLE else View.GONE
                tilSid.visibility = if (security == "reality") View.VISIBLE else View.GONE
                spSecurity.isEnabled = true
            }
        }
        tilPath.visibility = if (network == "ws" || network == "httpupgrade") View.VISIBLE else View.GONE
        tilHost.visibility = if (network == "ws" || network == "httpupgrade" || network == "tcp") View.VISIBLE else View.GONE
        tilGrpc.visibility = if (network == "grpc") View.VISIBLE else View.GONE
        cbGrpcMode.visibility = if (network == "grpc") View.VISIBLE else View.GONE
        tilHeaderType.visibility = if (network == "tcp") View.VISIBLE else View.GONE
    }

    private fun typeOrNull(): ConfigType? =
        ConfigType.from(spType.text?.toString()?.lowercase() ?: "vless")

    private fun save() {
        val p = editing ?: return
        val address = findViewById<TextInputEditText>(R.id.etAddress).text?.toString()?.trim().orEmpty()
        val port = findViewById<TextInputEditText>(R.id.etPort).text?.toString()?.trim()?.toIntOrNull()
        val secret = etSecret.text?.toString()?.trim().orEmpty()
        val type = typeOrNull() ?: ConfigType.VLESS

        if (address.isBlank() || port == null || port !in 1..65535 || secret.isBlank()) {
            Toast.makeText(this, R.string.err_field_required, Toast.LENGTH_SHORT).show()
            return
        }

        p.type = type.scheme
        p.name = findViewById<TextInputEditText>(R.id.etName).text?.toString()?.trim().orEmpty()
        p.address = address
        p.port = port
        when (type) {
            ConfigType.SHADOWSOCKS -> {
                p.password = secret
                p.uuid = ""
                p.method = findViewById<TextInputEditText>(R.id.etMethod).text?.toString()?.trim().orEmpty()
                    .ifBlank { "aes-128-gcm" }
            }
            ConfigType.VMESS -> {
                p.uuid = secret
                p.password = ""
                p.encryption = findViewById<TextInputEditText>(R.id.etEncryption).text?.toString()?.trim().orEmpty()
                    .ifBlank { "auto" }
            }
            else -> {
                p.uuid = if (type == ConfigType.VLESS) secret else ""
                p.password = if (type == ConfigType.TROJAN) secret else ""
            }
        }
        p.flow = findViewById<AutoCompleteTextView>(R.id.spFlow).text?.toString().orEmpty()
        p.network = spNetwork.text?.toString() ?: "tcp"
        p.security = spSecurity.text?.toString() ?: "none"
        p.sni = findViewById<TextInputEditText>(R.id.etSni).text?.toString()?.trim().orEmpty()
        p.fingerprint = findViewById<AutoCompleteTextView>(R.id.spFingerprint).text?.toString().orEmpty()
        p.alpn = findViewById<TextInputEditText>(R.id.etAlpn).text?.toString()?.trim().orEmpty()
        p.publicKey = findViewById<TextInputEditText>(R.id.etPbk).text?.toString()?.trim().orEmpty()
        p.shortId = findViewById<TextInputEditText>(R.id.etSid).text?.toString()?.trim().orEmpty()
        p.path = findViewById<TextInputEditText>(R.id.etPath).text?.toString()?.trim().orEmpty()
        p.host = findViewById<TextInputEditText>(R.id.etHost).text?.toString()?.trim().orEmpty()
        p.grpcService = findViewById<TextInputEditText>(R.id.etGrpcService).text?.toString()?.trim().orEmpty()
        p.grpcMode = cbGrpcMode.isChecked
        p.headerType = findViewById<AutoCompleteTextView>(R.id.spHeaderType).text?.toString().orEmpty()
        p.muxEnabled = findViewById<CheckBox>(R.id.cbMux).isChecked

        if (isNew) {
            if (!ProfileStore.add(p)) {
                Toast.makeText(this, R.string.err_duplicate, Toast.LENGTH_SHORT).show()
                return
            }
        } else {
            ProfileStore.update(p)
        }
        finish()
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean =
        when (item.itemId) {
            android.R.id.home -> { finish(); true }
            else -> super.onOptionsItemSelected(item)
        }
}
