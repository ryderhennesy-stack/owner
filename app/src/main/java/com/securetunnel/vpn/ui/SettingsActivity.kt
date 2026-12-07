package com.securetunnel.vpn.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.textfield.TextInputEditText
import com.securetunnel.vpn.R
import com.securetunnel.vpn.data.ProfileStore

class SettingsActivity : AppCompatActivity() {

    private lateinit var tvSplitCount: TextView
    private var excluded: MutableSet<String> = mutableSetOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        applyInsets()

        excluded = ProfileStore.getExcludedApps().toMutableSet()

        val rbSystem = findViewById<RadioButton>(R.id.rbSystem)
        val rbRussian = findViewById<RadioButton>(R.id.rbRussian)
        val rbEnglish = findViewById<RadioButton>(R.id.rbEnglish)
        val etMtu = findViewById<TextInputEditText>(R.id.etMtu)
        val swRuDirect = findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swRuDirect)
        val swAutoConnect = findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swAutoConnect)
        tvSplitCount = findViewById(R.id.tvSplitTunnelCount)

        val locales = AppCompatDelegate.getApplicationLocales()
        when {
            locales.isEmpty -> rbSystem.isChecked = true
            locales[0]?.language == "ru" -> rbRussian.isChecked = true
            else -> rbEnglish.isChecked = true
        }
        etMtu.setText(ProfileStore.getMtu().toString())
        swRuDirect.isChecked = ProfileStore.isRuDirect()
        swAutoConnect.isChecked = ProfileStore.isAutoConnect()
        renderSplitCount()

        rbSystem.setOnCheckedChangeListener { _, checked ->
            if (checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
        }
        rbRussian.setOnCheckedChangeListener { _, checked ->
            if (checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ru"))
        }
        rbEnglish.setOnCheckedChangeListener { _, checked ->
            if (checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
        }
        swRuDirect.setOnCheckedChangeListener { _, checked -> ProfileStore.setRuDirect(checked) }
        swAutoConnect.setOnCheckedChangeListener { _, checked -> ProfileStore.setAutoConnect(checked) }

        findViewById<View>(R.id.rowSplitTunnel).setOnClickListener { showAppPicker() }

        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener {
            val mtu = etMtu.text?.toString()?.toIntOrNull()
            if (mtu != null) {
                ProfileStore.setMtu(mtu)
                Toast.makeText(this, R.string.ok, Toast.LENGTH_SHORT).show()
                finish()
            } else {
                Toast.makeText(this, R.string.err_invalid_port, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyInsets() {
        val root = findViewById<View>(R.id.root)
        val scroll = findViewById<View>(R.id.scroll)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.navigationBars()
            )
            root.setPadding(bars.left, bars.top, bars.right, 0)
            scroll.setPadding(0, 0, 0, bars.bottom)
            insets
        }
    }

    private fun renderSplitCount() {
        tvSplitCount.text = if (excluded.isEmpty()) {
            getString(R.string.settings_split_tunnel_summary)
        } else {
            getString(R.string.split_tunnel_count, excluded.size)
        }
    }

    private class AppEntry(
        val label: String,
        val pkg: String,
        val icon: android.graphics.drawable.Drawable?,
        var checked: Boolean
    )

    private fun showAppPicker() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .asSequence()
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != packageName }
            .map {
                AppEntry(
                    label = pm.getApplicationLabel(it).toString(),
                    pkg = it.packageName,
                    icon = pm.getApplicationIcon(it),
                    checked = excluded.contains(it.packageName)
                )
            }
            .sortedBy { it.label.lowercase() }
            .toMutableList()

        val view = LayoutInflater.from(this).inflate(R.layout.dialog_app_picker, null)
        val recycler = view.findViewById<RecyclerView>(R.id.recyclerApps)
        val filter = view.findViewById<TextInputEditText>(R.id.etAppFilter)
        val selectedSnapshot = excluded.toMutableSet()
        val adapter = AppAdapter(apps, selectedSnapshot)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        filter.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                adapter.filter(s?.toString().orEmpty())
            }
        })

        val dialog = AlertDialog.Builder(this, R.style.Theme_SecureTunnel_Dialog)
            .setTitle(R.string.pick_apps_excluded)
            .setView(view)
            .setPositiveButton(R.string.apply, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            ProfileStore.setExcludedApps(selectedSnapshot)
            excluded = selectedSnapshot.toMutableSet()
            renderSplitCount()
            dialog.dismiss()
        }
    }

    private class AppAdapter(
        private val all: List<AppEntry>,
        private val selected: MutableSet<String>
    ) : RecyclerView.Adapter<AppAdapter.Holder>() {

        private var visible: List<AppEntry> = all.toList()

        fun filter(query: String) {
            val q = query.trim().lowercase()
            visible = if (q.isEmpty()) all else all.filter {
                it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q)
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            return Holder(v)
        }

        override fun getItemCount(): Int = visible.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = visible[position]
            holder.tvLabel.text = app.label
            holder.ivIcon.setImageDrawable(app.icon)
            holder.cb.setOnCheckedChangeListener(null)
            holder.cb.isChecked = selected.contains(app.pkg)
            val toggle = {
                app.checked = !app.checked
                if (app.checked) selected.add(app.pkg) else selected.remove(app.pkg)
                holder.cb.isChecked = app.checked
                Unit
            }
            holder.itemView.setOnClickListener { toggle() }
            holder.cb.setOnClickListener { toggle() }
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
            val tvLabel: TextView = view.findViewById(R.id.tvAppLabel)
            val cb: MaterialCheckBox = view.findViewById(R.id.cbApp)
        }
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean =
        when (item.itemId) {
            android.R.id.home -> { finish(); true }
            else -> super.onOptionsItemSelected(item)
        }
}
