package com.vbrowser.vpnclient.vpn

import android.content.Context

object VpnSettings {
    private const val PREFS_NAME = "xvpn_settings"
    private const val KEY_MTU = "tun_mtu"
    private const val KEY_SOCKS_PORT = "socks_port"
    private const val KEY_HTTP_PORT = "http_port"

    const val DEFAULT_MTU = 1500
    const val DEFAULT_SOCKS_PORT = 10808
    const val DEFAULT_HTTP_PORT = 10809

    fun mtu(context: Context): Int =
        prefs(context).getInt(KEY_MTU, DEFAULT_MTU).coerceIn(1200, 9000)

    fun socksPort(context: Context): Int =
        prefs(context).getInt(KEY_SOCKS_PORT, DEFAULT_SOCKS_PORT).coerceIn(1024, 65535)

    fun httpPort(context: Context): Int =
        prefs(context).getInt(KEY_HTTP_PORT, DEFAULT_HTTP_PORT).coerceIn(1024, 65535)

    fun setMtu(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_MTU, value.coerceIn(1200, 9000)).apply()
    }

    fun setSocksPort(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_SOCKS_PORT, value.coerceIn(1024, 65535)).apply()
    }

    fun setHttpPort(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_HTTP_PORT, value.coerceIn(1024, 65535)).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
