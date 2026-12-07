package com.securetunnel.vpn.ui

import android.os.Bundle
import android.widget.RadioButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.securetunnel.vpn.R
import com.securetunnel.vpn.data.ProfileStore

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val rbSystem = findViewById<RadioButton>(R.id.rbSystem)
        val rbRussian = findViewById<RadioButton>(R.id.rbRussian)
        val rbEnglish = findViewById<RadioButton>(R.id.rbEnglish)
        val etMtu = findViewById<TextInputEditText>(R.id.etMtu)

        val locales = AppCompatDelegate.getApplicationLocales()
        when {
            locales.isEmpty -> rbSystem.isChecked = true
            locales[0]?.language == "ru" -> rbRussian.isChecked = true
            else -> rbEnglish.isChecked = true
        }
        etMtu.setText(ProfileStore.getMtu().toString())

        rbSystem.setOnCheckedChangeListener { _, checked ->
            if (checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
        }
        rbRussian.setOnCheckedChangeListener { _, checked ->
            if (checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ru"))
        }
        rbEnglish.setOnCheckedChangeListener { _, checked ->
            if (checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
        }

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

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean =
        when (item.itemId) {
            android.R.id.home -> { finish(); true }
            else -> super.onOptionsItemSelected(item)
        }
}
