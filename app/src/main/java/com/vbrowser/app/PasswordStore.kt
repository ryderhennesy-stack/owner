package com.vbrowser.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PasswordEntry(
    val site: String,
    val login: String,
    val password: String
)

object PasswordStore {

    fun entries(context: Context): List<PasswordEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                PasswordEntry(
                    site = obj.optString("s"),
                    login = obj.optString("l"),
                    password = obj.optString("p")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(context: Context, entry: PasswordEntry) {
        val current = entries(context).filter { it.site != entry.site || it.login != entry.login }
        save(context, current + entry)
    }

    fun remove(context: Context, entry: PasswordEntry) {
        save(context, entries(context).filter { it != entry })
    }

    private fun save(context: Context, list: List<PasswordEntry>) {
        val array = JSONArray()
        list.forEach { entry ->
            array.put(
                JSONObject()
                    .put("s", entry.site)
                    .put("l", entry.login)
                    .put("p", entry.password)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ENTRIES, array.toString())
            .apply()
    }

    private const val PREFS_NAME = "vbrowser_passwords"
    private const val KEY_ENTRIES = "entries"
}
