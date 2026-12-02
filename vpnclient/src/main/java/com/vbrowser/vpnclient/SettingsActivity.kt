package com.vbrowser.vpnclient

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnSettings

class SettingsActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val scroll = ScrollView(this)
        scroll.clipToPadding = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(18), dp(14), dp(18), dp(30))
        scroll.addView(list)

        buildHeader()
        buildConnectionSection()
        buildServersSection()
        buildAboutSection()
    }

    private fun buildHeader() {
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.layoutParams = linearParams().apply { bottomMargin = dp(20) }

        val back = FrameLayout(this)
        back.setBackgroundResource(R.drawable.bg_glass_pill)
        back.isClickable = true
        back.isFocusable = true
        back.layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
        val backIcon = ImageView(this)
        backIcon.setImageResource(R.drawable.ic_back)
        backIcon.layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
        back.addView(backIcon)
        back.setOnClickListener { finish() }
        header.addView(back)

        val title = TextView(this)
        title.text = getString(R.string.settings_title)
        title.textSize = 22f
        title.setTypeface(title.typeface, Typeface.BOLD)
        title.setTextColor(Color.WHITE)
        val titleParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        titleParams.marginStart = dp(14)
        title.layoutParams = titleParams
        header.addView(title)

        list.addView(header)
    }

    private fun buildConnectionSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_connection)))

        val connectCard = glassCard()
        val autoRow = settingRow(getString(R.string.auto_connect), null)
        val switch = Switch(this)
        switch.isChecked = prefs().getBoolean(KEY_AUTO_CONNECT, false)
        switch.setOnCheckedChangeListener { _, checked ->
            prefs().edit().putBoolean(KEY_AUTO_CONNECT, checked).apply()
        }
        autoRow.addView(switch)
        connectCard.addView(autoRow)
        list.addView(connectCard)

        val portsCard = glassCard()
        val mtuRow = settingRow(getString(R.string.setting_mtu), VpnSettings.mtu(this).toString())
        mtuRow.setOnClickListener { showMtuDialog() }
        portsCard.addView(mtuRow)
        portsCard.addView(divider())
        val socksRow = settingRow(getString(R.string.setting_socks_port), VpnSettings.socksPort(this).toString())
        socksRow.setOnClickListener { showPortDialog(KEY_SOCKS_PORT_UI, VpnSettings.socksPort(this)) }
        portsCard.addView(socksRow)
        portsCard.addView(divider())
        val httpRow = settingRow(getString(R.string.setting_http_port), VpnSettings.httpPort(this).toString())
        httpRow.setOnClickListener { showPortDialog(KEY_HTTP_PORT_UI, VpnSettings.httpPort(this)) }
        portsCard.addView(httpRow)
        list.addView(portsCard)
    }

    private fun buildServersSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_servers)))
        val card = glassCard()
        val row = settingRow(getString(R.string.setting_clear_servers), null)
        (row.getChildAt(0) as TextView).setTextColor(ContextCompat.getColor(this, R.color.status_error))
        row.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.setting_clear_servers))
                .setMessage(getString(R.string.setting_clear_servers_confirm))
                .setPositiveButton(getString(R.string.action_delete)) { _, _ -> clearServers() }
                .setNegativeButton(getString(R.string.action_cancel), null)
                .show()
        }
        card.addView(row)
        list.addView(card)
    }

    private fun buildAboutSection() {
        list.addView(sectionLabel(getString(R.string.settings_section_about)))
        val card = glassCard()
        card.addView(settingRow(getString(R.string.about_version), versionName()))
        card.addView(divider())
        card.addView(settingRow(getString(R.string.about_core), getString(R.string.about_core_value)))
        card.addView(divider())
        card.addView(settingRow(getString(R.string.about_protocols), getString(R.string.about_protocols_value)))
        list.addView(card)
    }

    private fun clearServers() {
        val config = VpnConfigStore.load(this)
        VpnConfigStore.save(this, config.copy(profilesJson = "", selectedProfile = 0))
        Toast.makeText(this, R.string.toast_servers_cleared, Toast.LENGTH_SHORT).show()
    }

    private fun showMtuDialog() {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.setText(VpnSettings.mtu(this).toString())
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.setting_mtu))
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_ok)) { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value != null && value in 1200..9000) {
                    VpnSettings.setMtu(this, value)
                    recreateValueRows()
                } else {
                    Toast.makeText(this, R.string.toast_mtu_invalid, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showPortDialog(which: Int, current: Int) {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.setText(current.toString())
        val title = getString(
            if (which == KEY_SOCKS_PORT_UI) R.string.setting_socks_port else R.string.setting_http_port
        )
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_ok)) { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value != null && value in 1024..65535) {
                    if (which == KEY_SOCKS_PORT_UI) {
                        VpnSettings.setSocksPort(this, value)
                    } else {
                        VpnSettings.setHttpPort(this, value)
                    }
                    recreateValueRows()
                } else {
                    Toast.makeText(this, R.string.toast_port_invalid, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun recreateValueRows() {
        while (list.childCount > 1) {
            list.removeViewAt(1)
        }
        buildConnectionSection()
        buildServersSection()
        buildAboutSection()
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private fun sectionLabel(text: String): TextView {
        val label = TextView(this)
        label.text = text.uppercase()
        label.textSize = 12f
        label.setTypeface(label.typeface, Typeface.BOLD)
        label.alpha = 0.6f
        label.setTextColor(Color.WHITE)
        val params = linearParams()
        params.topMargin = dp(10)
        params.bottomMargin = dp(8)
        params.marginStart = dp(4)
        label.layoutParams = params
        return label
    }

    private fun glassCard(): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundResource(R.drawable.bg_glass_card)
        card.layoutParams = linearParams().apply { bottomMargin = dp(12) }
        return card
    }

    private fun settingRow(title: String, value: String?): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(14), dp(16), dp(14))
        row.isClickable = true
        row.isFocusable = true
        row.foreground = ripple()

        val titleView = TextView(this)
        titleView.text = title
        titleView.textSize = 15f
        titleView.setTextColor(Color.WHITE)
        titleView.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(titleView)

        if (value != null) {
            val valueView = TextView(this)
            valueView.text = value
            valueView.textSize = 14f
            valueView.setTypeface(valueView.typeface, Typeface.BOLD)
            valueView.alpha = 0.75f
            valueView.setTextColor(Color.WHITE)
            val valueParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            valueParams.marginStart = dp(10)
            valueView.layoutParams = valueParams
            row.addView(valueView)
        }
        return row
    }

    private fun divider(): View {
        val divider = View(this)
        divider.setBackgroundColor(0x1FFFFFFF)
        divider.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        )
        return divider
    }

    private fun ripple(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return ContextCompat.getDrawable(this, value.resourceId)
    }

    private fun linearParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_NAME = "xvpn_settings"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_SOCKS_PORT_UI = 0
        private const val KEY_HTTP_PORT_UI = 1
    }
}
