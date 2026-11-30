package com.vbrowser.app

import android.content.Context

data class BrowserSettings(
    val theme: String = THEME_SYSTEM,
    val searchEngine: String = ENGINE_DUCKDUCKGO,
    val textZoom: Int = 100,
    val javaScript: Boolean = true,
    val desktopByDefault: Boolean = false,
    val homeTiles: Boolean = true,
    val sitePermissions: Boolean = true,
    val dataSaver: Boolean = false
) {
    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val ENGINE_DUCKDUCKGO = "duckduckgo"
        const val ENGINE_GOOGLE = "google"
        const val ENGINE_BING = "bing"
        const val ENGINE_YANDEX = "yandex"
    }
}

object SettingsStore {

    const val HOME_BASE_URL = "https://home.vbrowser/"

    fun load(context: Context): BrowserSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BrowserSettings(
            theme = prefs.getString(KEY_THEME, BrowserSettings.THEME_SYSTEM) ?: BrowserSettings.THEME_SYSTEM,
            searchEngine = prefs.getString(KEY_ENGINE, BrowserSettings.ENGINE_DUCKDUCKGO)
                ?: BrowserSettings.ENGINE_DUCKDUCKGO,
            textZoom = prefs.getInt(KEY_TEXT_ZOOM, 100),
            javaScript = prefs.getBoolean(KEY_JAVASCRIPT, true),
            desktopByDefault = prefs.getBoolean(KEY_DESKTOP, false),
            homeTiles = prefs.getBoolean(KEY_HOME_TILES, true),
            sitePermissions = prefs.getBoolean(KEY_SITE_PERMISSIONS, true),
            dataSaver = prefs.getBoolean(KEY_DATA_SAVER, false)
        )
    }

    fun save(context: Context, settings: BrowserSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_THEME, settings.theme)
            .putString(KEY_ENGINE, settings.searchEngine)
            .putInt(KEY_TEXT_ZOOM, settings.textZoom)
            .putBoolean(KEY_JAVASCRIPT, settings.javaScript)
            .putBoolean(KEY_DESKTOP, settings.desktopByDefault)
            .putBoolean(KEY_HOME_TILES, settings.homeTiles)
            .putBoolean(KEY_SITE_PERMISSIONS, settings.sitePermissions)
            .putBoolean(KEY_DATA_SAVER, settings.dataSaver)
            .apply()
    }

    fun searchUrl(engine: String, query: String): String {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        return when (engine) {
            BrowserSettings.ENGINE_GOOGLE -> "https://www.google.com/search?q=$encoded"
            BrowserSettings.ENGINE_BING -> "https://www.bing.com/search?q=$encoded"
            BrowserSettings.ENGINE_YANDEX -> "https://yandex.ru/search/?text=$encoded"
            else -> "https://duckduckgo.com/?q=$encoded"
        }
    }

    fun searchPrefix(engine: String): String = when (engine) {
        BrowserSettings.ENGINE_GOOGLE -> "https://www.google.com/search?q="
        BrowserSettings.ENGINE_BING -> "https://www.bing.com/search?q="
        BrowserSettings.ENGINE_YANDEX -> "https://yandex.ru/search/?text="
        else -> "https://duckduckgo.com/?q="
    }

    fun engineHome(engine: String): String = when (engine) {
        BrowserSettings.ENGINE_GOOGLE -> "https://www.google.com"
        BrowserSettings.ENGINE_BING -> "https://www.bing.com"
        BrowserSettings.ENGINE_YANDEX -> "https://yandex.ru"
        else -> "https://duckduckgo.com"
    }

    private const val PREFS_NAME = "browser_settings"
    private const val KEY_THEME = "theme"
    private const val KEY_ENGINE = "search_engine"
    private const val KEY_TEXT_ZOOM = "text_zoom"
    private const val KEY_JAVASCRIPT = "javascript"
    private const val KEY_DESKTOP = "desktop_default"
    private const val KEY_HOME_TILES = "home_tiles"
    private const val KEY_SITE_PERMISSIONS = "site_permissions"
    private const val KEY_DATA_SAVER = "data_saver"
}
