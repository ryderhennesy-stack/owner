package com.vbrowser.vpnclient.vpn

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Счётчик заблокированной рекламы/трекеров. Ядро пишет access-лог со строкой
 * "accepted ... [block]" для каждого соединения, ушедшего в blackhole —
 * XrayCoreManager парсит такие строки и вызывает increment().
 */
object AdBlockCounter {
    private const val PREFS = "xvpn_adblock"
    private const val KEY_TODAY = "today"
    private const val KEY_DATE = "date"
    private const val KEY_TOTAL = "total"

    private fun fmt(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    @Synchronized
    fun increment(context: Context, n: Int = 1) {
        if (n <= 0) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = fmt().format(Date())
        val stored = if (prefs.getString(KEY_DATE, null) == today) prefs.getInt(KEY_TODAY, 0) else 0
        prefs.edit()
            .putString(KEY_DATE, today)
            .putInt(KEY_TODAY, stored + n)
            .putInt(KEY_TOTAL, prefs.getInt(KEY_TOTAL, 0) + n)
            .apply()
    }

    fun today(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = fmt().format(Date())
        return if (prefs.getString(KEY_DATE, null) == today) prefs.getInt(KEY_TODAY, 0) else 0
    }

    fun total(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TOTAL, 0)

    @Synchronized
    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
