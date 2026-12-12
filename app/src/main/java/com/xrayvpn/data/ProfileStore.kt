package com.xrayvpn.data

import android.content.Context
import com.xrayvpn.model.Profile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class StoreFile(
    val profiles: List<Profile> = emptyList(),
    val selectedId: String? = null,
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
    fun selectedProfile(context: Context): Profile? {
        val store = load(context)
        return store.profiles.firstOrNull { it.id == store.selectedId } ?: store.profiles.firstOrNull()
    }
}
