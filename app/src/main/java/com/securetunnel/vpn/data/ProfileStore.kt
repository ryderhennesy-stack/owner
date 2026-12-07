package com.securetunnel.vpn.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object ProfileStore {
    private const val PREFS = "securetunnel"
    private const val KEY_SERVERS = "servers"
    private const val KEY_SELECTED = "selected_id"
    private const val KEY_MTU = "mtu"
    private const val KEY_EXCLUDED_APPS = "excluded_apps"
    private const val KEY_RU_DIRECT = "ru_direct"
    private const val KEY_AUTOCONNECT = "autoconnect"
    private const val DEFAULT_MTU = 1500

    private val gson = Gson()
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun getServers(): MutableList<ServerProfile> {
        val raw = prefs.getString(KEY_SERVERS, null) ?: return mutableListOf()
        return runCatching {
            gson.fromJson<MutableList<ServerProfile>>(raw, object : TypeToken<MutableList<ServerProfile>>() {}.type)
        }.getOrDefault(mutableListOf())
    }

    private fun save(servers: List<ServerProfile>) {
        prefs.edit().putString(KEY_SERVERS, gson.toJson(servers)).apply()
    }

    fun getSelectedId(): String = prefs.getString(KEY_SELECTED, "").orEmpty()

    fun getSelected(): ServerProfile? = getServers().firstOrNull { it.id == getSelectedId() }

    fun setSelected(id: String) {
        prefs.edit().putString(KEY_SELECTED, id).apply()
    }

    fun add(profile: ServerProfile): Boolean {
        val servers = getServers()
        if (servers.any { it.address == profile.address && it.port == profile.port && it.secret == profile.secret && it.type == profile.type }) {
            return false
        }
        profile.id = newId()
        servers.add(profile)
        save(servers)
        if (servers.size == 1) setSelected(profile.id)
        return true
    }

    fun update(profile: ServerProfile) {
        val servers = getServers()
        val idx = servers.indexOfFirst { it.id == profile.id }
        if (idx >= 0) {
            servers[idx] = profile
            save(servers)
        }
    }

    fun remove(id: String) {
        val servers = getServers()
        servers.removeAll { it.id == id }
        save(servers)
        if (getSelectedId() == id) {
            setSelected(servers.firstOrNull()?.id.orEmpty())
        }
    }

    fun getMtu(): Int = prefs.getInt(KEY_MTU, DEFAULT_MTU)

    fun setMtu(value: Int) {
        prefs.edit().putInt(KEY_MTU, value.coerceIn(1200, 8500)).apply()
    }

    fun getExcludedApps(): Set<String> = prefs.getStringSet(KEY_EXCLUDED_APPS, emptySet()).orEmpty().toSet()

    fun setExcludedApps(apps: Set<String>) {
        prefs.edit().putStringSet(KEY_EXCLUDED_APPS, apps).apply()
    }

    fun isRuDirect(): Boolean = prefs.getBoolean(KEY_RU_DIRECT, false)

    fun setRuDirect(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RU_DIRECT, enabled).apply()
    }

    fun isAutoConnect(): Boolean = prefs.getBoolean(KEY_AUTOCONNECT, false)

    fun setAutoConnect(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOCONNECT, enabled).apply()
    }

    fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
}
