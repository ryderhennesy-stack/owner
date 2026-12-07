package com.securetunnel.vpn.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.securetunnel.vpn.R
import com.securetunnel.vpn.data.ConfigType
import com.securetunnel.vpn.data.ProfileStore
import com.securetunnel.vpn.data.ServerProfile
import com.securetunnel.vpn.data.ShareLinkParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import android.util.Base64
import java.nio.charset.StandardCharsets

class ServersActivity : AppCompatActivity() {

    private lateinit var adapter: ServerAdapter
    private lateinit var tvEmpty: View

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        val text = result.contents
        if (text.isNullOrBlank()) return@registerForActivityResult
        importText(text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_servers)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val recycler = findViewById<RecyclerView>(R.id.recycler)
        tvEmpty = findViewById(R.id.tvEmpty)
        adapter = ServerAdapter { position -> onItemClicked(position) }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.navigationBars()
            )
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        findViewById<FloatingActionButton>(R.id.fabAdd).setOnClickListener { showAddDialog() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val servers = ProfileStore.getServers()
        val selected = ProfileStore.getSelectedId()
        adapter.submit(servers, selected)
        tvEmpty.visibility = if (servers.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun onItemClicked(position: Int) {
        val server = adapter.items[position]
        ProfileStore.setSelected(server.id)
        finish()
    }

    private fun showAddDialog() {
        val options = arrayOf(
            getString(R.string.add_qr),
            getString(R.string.add_clipboard),
            getString(R.string.add_subscription),
            getString(R.string.add_manual)
        )
        AlertDialog.Builder(this, R.style.Theme_SecureTunnel_Dialog)
            .setTitle(R.string.title_add_server)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> scanQr()
                    1 -> importFromClipboard()
                    2 -> showSubscriptionDialog()
                    3 -> startActivity(Intent(this, EditorActivity::class.java))
                }
            }
            .show()
    }

    private fun scanQr() {
        val options = ScanOptions()
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        options.setPrompt(getString(R.string.add_qr))
        options.setBeepEnabled(false)
        options.setOrientationLocked(true)
        qrLauncher.launch(options)
    }

    private fun importFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            Snackbar.make(findViewById(R.id.recycler), R.string.err_empty_clipboard, Snackbar.LENGTH_SHORT).show()
            return
        }
        importText(text)
    }

    private fun importText(text: String) {
        val profiles = ShareLinkParser.parseMany(text)
        if (profiles.isEmpty()) {
            Snackbar.make(findViewById(R.id.recycler), R.string.err_invalid_link, Snackbar.LENGTH_SHORT).show()
            return
        }
        var added = 0
        for (p in profiles) {
            if (ProfileStore.add(p)) added++
        }
        Snackbar.make(
            findViewById(R.id.recycler),
            getString(R.string.imported_count, added),
            Snackbar.LENGTH_SHORT
        ).show()
        refresh()
    }

    private fun showSubscriptionDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_subscription, null)
        val input = view.findViewById<TextInputEditText>(R.id.etSubscription)
        AlertDialog.Builder(this, R.style.Theme_SecureTunnel_Dialog)
            .setTitle(R.string.add_subscription)
            .setMessage(R.string.import_subscription_hint)
            .setView(view)
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
            .getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                val url = input.text?.toString()?.trim().orEmpty()
                if (url.isBlank()) return@setOnClickListener
                (it as android.widget.Button).isEnabled = false
                lifecycleScope.launch(Dispatchers.IO) {
                    val body = runCatching { fetchSubscription(url) }
                        .onFailure { e ->
                            withContext(Dispatchers.Main) {
                                Snackbar.make(
                                    findViewById(R.id.recycler),
                                    getString(R.string.err_network, e.message ?: "?"),
                                    Snackbar.LENGTH_LONG
                                ).show()
                            }
                        }
                        .getOrNull()
                    withContext(Dispatchers.Main) {
                        (it as android.widget.Button).isEnabled = true
                        if (body != null) importText(body)
                    }
                }
            }
    }

    private fun fetchSubscription(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.setRequestProperty("User-Agent", "SecureTunnel/1.0")
        conn.inputStream.use { stream ->
            return stream.readBytes().toString(StandardCharsets.UTF_8).trim()
        }
    }

    private fun onItemMenuClicked(position: Int, anchor: View) {
        val server = adapter.items[position]
        val options = arrayOf(
            getString(R.string.menu_select),
            getString(R.string.menu_edit),
            getString(R.string.menu_test),
            getString(R.string.menu_share),
            getString(R.string.menu_copy),
            getString(R.string.menu_delete)
        )
        AlertDialog.Builder(this, R.style.Theme_SecureTunnel_Dialog)
            .setTitle(server.displayName)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> onItemClicked(position)
                    1 -> startActivity(
                        Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_ID, server.id)
                    )
                    2 -> testServer(server, position)
                    3 -> shareServer(server)
                    4 -> copyLink(server)
                    5 -> confirmDelete(server)
                }
            }
            .show()
    }

    private fun testServer(server: ServerProfile, position: Int) {
        adapter.setLatency(position, getString(R.string.latency_testing))
        lifecycleScope.launch(Dispatchers.IO) {
            val config = runCatching {
                com.securetunnel.vpn.core.XrayConfigBuilder.build(server, ProfileStore.getMtu(), null, mtuOnly = true)
            }.getOrDefault("")
            val delay = XrayConfigDelay(config)
            withContext(Dispatchers.Main) {
                adapter.setLatency(
                    position,
                    if (delay != null) getString(R.string.latency_ms, delay.toInt()) else getString(R.string.latency_fail)
                )
            }
        }
    }

    private fun XrayConfigDelay(config: String): Long? =
        com.securetunnel.vpn.core.XrayManager.measureConfigDelay(config, "https://www.gstatic.com/generate_204")

    private fun shareServer(server: ServerProfile) {
        val link = ShareLinkParser.toShareLink(server)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, link)
        }
        startActivity(Intent.createChooser(intent, server.displayName))
    }

    private fun copyLink(server: ServerProfile) {
        val link = ShareLinkParser.toShareLink(server)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("config", link))
        Snackbar.make(findViewById(R.id.recycler), R.string.link_copied, Snackbar.LENGTH_SHORT).show()
    }

    private fun confirmDelete(server: ServerProfile) {
        AlertDialog.Builder(this, R.style.Theme_SecureTunnel_Dialog)
            .setTitle(R.string.menu_delete)
            .setMessage(getString(R.string.delete_confirm, server.displayName))
            .setPositiveButton(R.string.delete) { _, _ ->
                ProfileStore.remove(server.id)
                refresh()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_servers, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { finish(); true }
        R.id.action_add -> { showAddDialog(); true }
        R.id.action_test_all -> { testAll(); true }
        R.id.action_sort -> { adapter.sortByLatency(); true }
        else -> super.onOptionsItemSelected(item)
    }

    private fun testAll() {
        val servers = adapter.items.toList()
        if (servers.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            val jobs = servers.map { server ->
                async {
                    val idx = adapter.items.indexOfFirst { it.id == server.id }
                    if (idx < 0) return@async
                    val config = runCatching {
                        com.securetunnel.vpn.core.XrayConfigBuilder.build(
                            server, ProfileStore.getMtu(), null, mtuOnly = true
                        )
                    }.getOrDefault("")
                    val delay = runCatching {
                        com.securetunnel.vpn.core.XrayManager.measureConfigDelay(
                            config, "https://www.gstatic.com/generate_204"
                        )
                    }.getOrNull()
                    withContext(Dispatchers.Main) {
                        val pos = adapter.items.indexOfFirst { it.id == server.id }
                        if (pos >= 0) {
                            adapter.setLatency(
                                pos,
                                if (delay != null) getString(R.string.latency_ms, delay.toInt())
                                else getString(R.string.latency_fail),
                                delay
                            )
                        }
                    }
                }
            }
            jobs.forEach { job -> runCatching { job.await() } }
        }
    }

    private inner class ServerAdapter(val onClick: (Int) -> Unit) :
        RecyclerView.Adapter<ServerAdapter.Holder>() {

        var items: List<ServerProfile> = emptyList()
        private var selectedId: String = ""
        private val latencies = mutableMapOf<String, String>()
        private val latencyMs = mutableMapOf<String, Long>()

        fun submit(list: List<ServerProfile>, selected: String) {
            items = list
            selectedId = selected
            latencies.keys.retainAll(list.map { it.id }.toSet())
            notifyDataSetChanged()
        }

        fun setLatency(position: Int, text: String, ms: Long? = null) {
            val id = items.getOrNull(position)?.id ?: return
            latencies[id] = text
            if (ms != null) latencyMs[id] = ms else latencyMs.remove(id)
            notifyItemChanged(position)
        }

        fun sortByLatency() {
            items = items.sortedBy { latencyMs[it.id] ?: Long.MAX_VALUE }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_server, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val server = items[position]
            holder.tvName.text = server.displayName
            holder.tvInfo.text = "${server.type.uppercase()} · ${server.address}:${server.port} · ${server.network}/${server.security}"
            holder.tvLatency.text = latencies[server.id].orEmpty()
            val isSelected = server.id == selectedId
            holder.selectedBar.visibility = if (isSelected) View.VISIBLE else View.GONE
            holder.ivDot.setImageDrawable(
                ContextCompat.getDrawable(
                    holder.itemView.context,
                    if (isSelected) R.drawable.dot_selected else R.drawable.dot_neutral
                )
            )
            holder.itemView.setOnClickListener { onClick(holder.bindingAdapterPosition) }
            holder.btnMenu.setOnClickListener {
                onItemMenuClicked(holder.bindingAdapterPosition, holder.btnMenu)
            }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvName)
            val tvInfo: TextView = view.findViewById(R.id.tvInfo)
            val tvLatency: TextView = view.findViewById(R.id.tvLatency)
            val ivDot: ImageView = view.findViewById(R.id.ivDot)
            val btnMenu: ImageButton = view.findViewById(R.id.btnMenu)
            val selectedBar: View = view.findViewById(R.id.selectedBar)
        }
    }
}
