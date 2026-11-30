package com.vbrowser.vpnclient.vpn

import android.content.Context

data class VpnConfig(
    val mode: String = MODE_XRAY,
    val serverHost: String = "",
    val serverPort: Int = 1080,
    val username: String = "",
    val password: String = "",
    val xrayLink: String = "",
    val profilesJson: String = "",
    val selectedProfile: Int = 0
) {
    companion object {
        const val MODE_SOCKS5 = "socks5"
        const val MODE_XRAY = "xray"
    }
}

object VpnConfigStore {
    private const val PREFS_NAME = "vpn_config"

    fun load(context: Context): VpnConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return VpnConfig(
            mode = prefs.getString(KEY_MODE, VpnConfig.MODE_XRAY) ?: VpnConfig.MODE_XRAY,
            serverHost = prefs.getString(KEY_HOST, "").orEmpty(),
            serverPort = prefs.getInt(KEY_PORT, 1080),
            username = prefs.getString(KEY_USERNAME, "").orEmpty(),
            password = prefs.getString(KEY_PASSWORD, "").orEmpty(),
            xrayLink = prefs.getString(KEY_XRAY_LINK, "").orEmpty(),
            profilesJson = prefs.getString(KEY_PROFILES, "").orEmpty(),
            selectedProfile = prefs.getInt(KEY_SELECTED_PROFILE, 0)
        )
    }

    fun save(context: Context, config: VpnConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_MODE, config.mode)
            .putString(KEY_HOST, config.serverHost)
            .putInt(KEY_PORT, config.serverPort)
            .putString(KEY_USERNAME, config.username)
            .putString(KEY_PASSWORD, config.password)
            .putString(KEY_XRAY_LINK, config.xrayLink)
            .putString(KEY_PROFILES, config.profilesJson)
            .putInt(KEY_SELECTED_PROFILE, config.selectedProfile)
            .apply()
    }

    private const val KEY_MODE = "mode"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD = "password"
    private const val KEY_XRAY_LINK = "xray_link"
    private const val KEY_PROFILES = "profiles_json"
    private const val KEY_SELECTED_PROFILE = "selected_profile"
}
