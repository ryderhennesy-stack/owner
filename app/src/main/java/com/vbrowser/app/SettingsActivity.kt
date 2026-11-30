package com.vbrowser.app

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Switch
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class SettingsActivity : AppCompatActivity() {

    private lateinit var themeSpinner: Spinner
    private lateinit var engineSpinner: Spinner
    private lateinit var zoomSpinner: Spinner
    private lateinit var javascriptSwitch: Switch
    private lateinit var desktopSwitch: Switch
    private lateinit var tilesSwitch: Switch

    private val themeValues = arrayOf(
        BrowserSettings.THEME_SYSTEM,
        BrowserSettings.THEME_LIGHT,
        BrowserSettings.THEME_DARK
    )
    private val engineValues = arrayOf(
        BrowserSettings.ENGINE_DUCKDUCKGO,
        BrowserSettings.ENGINE_GOOGLE,
        BrowserSettings.ENGINE_BING,
        BrowserSettings.ENGINE_YANDEX
    )
    private val zoomValues = intArrayOf(100, 125, 150, 175)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = findViewById<View>(R.id.settings_scroll)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        title = getString(R.string.settings_title)

        themeSpinner = findViewById(R.id.settings_theme)
        engineSpinner = findViewById(R.id.settings_engine)
        zoomSpinner = findViewById(R.id.settings_zoom)
        javascriptSwitch = findViewById(R.id.settings_javascript)
        desktopSwitch = findViewById(R.id.settings_desktop)
        tilesSwitch = findViewById(R.id.settings_tiles)

        themeSpinner.adapter = arrayAdapter(R.array.theme_names)
        engineSpinner.adapter = arrayAdapter(R.array.engine_names)
        zoomSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            zoomValues.map { "$it%" }
        )

        val settings = SettingsStore.load(this)
        themeSpinner.setSelection(themeValues.indexOf(settings.theme).coerceAtLeast(0))
        engineSpinner.setSelection(engineValues.indexOf(settings.searchEngine).coerceAtLeast(0))
        zoomSpinner.setSelection(zoomValues.indexOf(settings.textZoom).coerceAtLeast(0))
        javascriptSwitch.isChecked = settings.javaScript
        desktopSwitch.isChecked = settings.desktopByDefault
        tilesSwitch.isChecked = settings.homeTiles

        themeSpinner.onItemSelectedListener = spinnerListener { save() }
        engineSpinner.onItemSelectedListener = spinnerListener { save() }
        zoomSpinner.onItemSelectedListener = spinnerListener { save() }
        javascriptSwitch.setOnCheckedChangeListener { _, _ -> save() }
        desktopSwitch.setOnCheckedChangeListener { _, _ -> save() }
        tilesSwitch.setOnCheckedChangeListener { _, _ -> save() }
    }

    private fun arrayAdapter(resId: Int): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, resources.getStringArray(resId))

    private fun spinnerListener(action: () -> Unit): AdapterView.OnItemSelectedListener =
        object : AdapterView.OnItemSelectedListener {
            private var first = true
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (first) {
                    first = false
                    return
                }
                action()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

    private fun save() {
        val current = SettingsStore.load(this)
        SettingsStore.save(
            this,
            current.copy(
                theme = themeValues.getOrNull(themeSpinner.selectedItemPosition) ?: current.theme,
                searchEngine = engineValues.getOrNull(engineSpinner.selectedItemPosition)
                    ?: current.searchEngine,
                textZoom = zoomValues.getOrNull(zoomSpinner.selectedItemPosition) ?: current.textZoom,
                javaScript = javascriptSwitch.isChecked,
                desktopByDefault = desktopSwitch.isChecked,
                homeTiles = tilesSwitch.isChecked
            )
        )
        val theme = themeValues.getOrNull(themeSpinner.selectedItemPosition)
            ?: BrowserSettings.THEME_SYSTEM
        AppTheme.apply(theme)
    }
}
