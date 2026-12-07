package com.vbrowser.vpnclient.vpn

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Журнал подключений: последние события туннеля с временем. */
object ConnectionLog {
    private const val PREFS = "xvpn_log"
    private const val KEY_LINES = "lines"
    private const val MAX_LINES = 200

    fun log(context: Context, message: String) {
        val ts = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getString(KEY_LINES, "").orEmpty()
        val lines = if (old.isEmpty()) mutableListOf() else old.split("\n").toMutableList()
        lines.add("[$ts] $message")
        while (lines.size > MAX_LINES) lines.removeAt(0)
        prefs.edit().putString(KEY_LINES, lines.joinToString("\n")).apply()
    }

    fun recent(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LINES, "").orEmpty()

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_LINES).apply()
    }
}
