package com.vbrowser.vpnclient.vpn

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Накопленная статистика трафика по дням: ключ "yyyy-MM-dd" -> "rx:tx" (байты). */
object TrafficStatsStore {
    private const val PREFS = "xvpn_stats"
    private const val MAX_DAYS = 60

    private fun fmt(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun todayKey(): String = fmt().format(Date())

    private fun parse(raw: String?): Pair<Long, Long> {
        if (raw.isNullOrBlank()) return 0L to 0L
        val parts = raw.split(":")
        return (parts.getOrNull(0)?.toLongOrNull() ?: 0L) to
            (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
    }

    @Synchronized
    fun add(context: Context, rx: Long, tx: Long) {
        if (rx <= 0 && tx <= 0) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = todayKey()
        val old = parse(prefs.getString(key, null))
        prefs.edit()
            .putString(key, "${old.first + rx}:${old.second + tx}")
            .apply()
    }

    fun today(context: Context): Pair<Long, Long> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(todayKey(), null))

    /** Суммарный трафик за последние [days] дней, включая сегодня. */
    fun sum(context: Context, days: Int): Pair<Long, Long> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val format = fmt()
        val cal = Calendar.getInstance()
        var rx = 0L
        var tx = 0L
        for (i in 0 until days) {
            val value = parse(prefs.getString(format.format(cal.time), null))
            rx += value.first
            tx += value.second
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return rx to tx
    }

    /** Удаляет записи старше MAX_DAYS дней. */
    @Synchronized
    fun prune(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cutoff = fmt().format(Date(System.currentTimeMillis() - MAX_DAYS * 86400000L))
        prefs.all.keys.filter { it < cutoff }.forEach { prefs.edit().remove(it).apply() }
    }
}
