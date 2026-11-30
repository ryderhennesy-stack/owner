package com.vbrowser.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class StoredLink(val url: String, val title: String)

object BrowserStore {

    private const val PREFS_NAME = "browser_data"
    private const val KEY_BOOKMARKS = "bookmarks"
    private const val KEY_HISTORY = "history"
    private const val MAX_HISTORY_ENTRIES = 200

    fun bookmarks(context: Context): List<StoredLink> =
        readLinks(context, KEY_BOOKMARKS)

    fun history(context: Context): List<StoredLink> =
        readLinks(context, KEY_HISTORY)

    fun isBookmarked(context: Context, url: String): Boolean =
        bookmarks(context).any { it.url == url }

    fun addBookmark(context: Context, url: String, title: String) {
        val current = bookmarks(context).filter { it.url != url }.toMutableList()
        current.add(0, StoredLink(url, title))
        writeLinks(context, KEY_BOOKMARKS, current)
    }

    fun removeBookmark(context: Context, url: String) {
        val current = bookmarks(context).filter { it.url != url }
        writeLinks(context, KEY_BOOKMARKS, current)
    }

    fun addHistory(context: Context, url: String, title: String) {
        val current = history(context).toMutableList()
        current.removeAll { it.url == url }
        current.add(0, StoredLink(url, title))
        while (current.size > MAX_HISTORY_ENTRIES) {
            current.removeAt(current.size - 1)
        }
        writeLinks(context, KEY_HISTORY, current)
    }

    fun clearHistory(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_HISTORY).apply()
    }

    private fun readLinks(context: Context, key: String): List<StoredLink> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length())
                .mapNotNull { index ->
                    val entry = array.optJSONObject(index) ?: return@mapNotNull null
                    val url = entry.optString("u")
                    if (url.isEmpty()) return@mapNotNull null
                    StoredLink(url, entry.optString("t"))
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeLinks(context: Context, key: String, links: List<StoredLink>) {
        val array = JSONArray()
        for (link in links) {
            val entry = JSONObject()
            entry.put("u", link.url)
            entry.put("t", link.title)
            array.put(entry)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(key, array.toString()).apply()
    }
}
