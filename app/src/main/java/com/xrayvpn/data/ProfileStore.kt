package com.xrayvpn.data

import android.content.Context
import com.xrayvpn.model.Profile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Subscription(
    val id: String,
    val name: String,
    val url: String,
)

@Serializable
data class AppSettings(
    val blockAds: Boolean = false,
    val bypassLan: Boolean = false,
    val ipv6: Boolean = false,
    val killSwitch: Boolean = false,
    val autoConnectWifi: Boolean = false,
    val splitMode: String = SPLIT_OFF,
    val splitApps: List<String> = emptyList(),
    val customDns: String = "",
) {
    companion object {
        const val SPLIT_OFF = "OFF"
        const val SPLIT_ONLY = "ONLY"
        const val SPLIT_EXCEPT = "EXCEPT"
    }
}

@Serializable
data class StoreFile(
    val profiles: List<Profile> = emptyList(),
    val selectedId: String? = null,
    val subscriptions: List<Subscription> = emptyList(),
    val settings: AppSettings = AppSettings(),
)

object ProfileStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun file(context: Context): File = File(context.filesDir, "store.json")

    @Synchronized
    fun load(context: Context): StoreFile {
        val f = file(context)
        if (!f.exists()) return StoreFile()
        return try {
            json.decodeFromString<StoreFile>(f.readText())
        } catch (_: Exception) {
            StoreFile()
        }
    }

    @Synchronized
    fun loadSettings(context: Context): AppSettings =
        try {
            load(context).settings
        } catch (_: Exception) {
            AppSettings()
        }

    @Synchronized
    fun save(context: Context, store: StoreFile) {
        val tmp = File(context.filesDir, "store.json.tmp")
        tmp.writeText(json.encodeToString(store))
        if (!tmp.renameTo(file(context))) {
            file(context).writeText(json.encodeToString(store))
            tmp.delete()
        }
    }

    @Synchronized
    fun add(context: Context, profile: Profile): Boolean {
        val store = load(context)
        val duplicate = store.profiles.any {
            it.address == profile.address && it.port == profile.port &&
                it.type == profile.type && it.uuid == profile.uuid && it.password == profile.password
        }
        if (duplicate) return false
        save(context, store.copy(profiles = store.profiles + profile))
        return true
    }

    @Synchronized
    fun upsertSubscription(
        context: Context,
        subscription: Subscription,
        profiles: List<Profile>,
    ) {
        val store = load(context)
        val subscriptions = store.subscriptions.filter { it.id != subscription.id } + subscription
        val kept = store.profiles.filter { it.subscriptionId != subscription.id }
        save(context, store.copy(subscriptions = subscriptions, profiles = kept + profiles))
    }

    @Synchronized
    fun removeSubscription(context: Context, id: String) {
        val store = load(context)
        save(
            context,
            store.copy(
                subscriptions = store.subscriptions.filter { it.id != id },
                profiles = store.profiles.filter { it.subscriptionId != id },
                selectedId = store.selectedId?.takeIf { selected ->
                    store.profiles.none { it.id == selected && it.subscriptionId == id }
                },
            ),
        )
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        val store = load(context)
        save(
            context,
            store.copy(
                profiles = store.profiles.filter { it.id != id },
                selectedId = store.selectedId?.takeIf { it != id },
            ),
        )
    }

    @Synchronized
    fun select(context: Context, id: String?) {
        val store = load(context)
        save(context, store.copy(selectedId = id))
    }

    @Synchronized
    fun updateSettings(context: Context, update: (AppSettings) -> AppSettings) {
        val store = load(context)
        save(context, store.copy(settings = update(store.settings)))
    }

    @Synchronized
    fun selectedProfile(context: Context): Profile? {
        val store = load(context)
        return store.profiles.firstOrNull { it.id == store.selectedId } ?: store.profiles.firstOrNull()
    }
}
