package com.vbrowser.app.vpn

import android.content.Context

data class VpnConfig(
    val serverHost: String,
    val serverPort: Int,
    val username: String,
    val password: String
)

object VpnConfigStore {
    private const val PREFS_NAME = "vpn_config"

    fun load(context: Context): VpnConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return VpnConfig(
            serverHost = prefs.getString(KEY_HOST, "").orEmpty(),
            serverPort = prefs.getInt(KEY_PORT, 1080),
            username = prefs.getString(KEY_USERNAME, "").orEmpty(),
            password = prefs.getString(KEY_PASSWORD, "").orEmpty()
        )
    }

    fun save(context: Context, config: VpnConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_HOST, config.serverHost)
            .putInt(KEY_PORT, config.serverPort)
            .putString(KEY_USERNAME, config.username)
            .putString(KEY_PASSWORD, config.password)
            .apply()
    }

    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD = "password"
}
