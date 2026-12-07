package app.siberia.vpn.data

import android.content.Context
import app.siberia.engine.config.EngineOptions
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class AppSettings(
    val selectedProfileId: String? = null,
    val autoConnect: Boolean = false,
    val mtu: Int = 9000,
    val strictRoute: Boolean = true,
    val ipv6: Boolean = false,
    val routeRuDirect: Boolean = true,
    val blockAds: Boolean = false,
    val blockQuic: Boolean = false,
    val clashApiPort: Int = 19090,
    val mixedPort: Int = 9091,
    val autoSelectBest: Boolean = true,
) {
    fun toEngineOptions(): EngineOptions = EngineOptions(
        mtu = mtu,
        strictRoute = strictRoute,
        ipv6 = ipv6,
        routeRuDirect = routeRuDirect,
        blockAds = blockAds,
        blockQuic = blockQuic,
        clashApiPort = clashApiPort,
        mixedPort = mixedPort,
    )
}

object SettingsStore {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private const val FILE = "siberia_settings.json"

    @Volatile
    private var cache: AppSettings? = null

    @Synchronized
    fun load(context: Context): AppSettings {
        cache?.let { return it }
        val file = context.getFileStreamPath(FILE)
        val loaded = if (file.exists()) {
            runCatching { json.decodeFromString(AppSettings.serializer(), file.readText()) }
                .getOrDefault(AppSettings())
        } else {
            AppSettings()
        }
        cache = loaded
        return loaded
    }

    @Synchronized
    fun save(context: Context, settings: AppSettings) {
        context.openFileOutput(FILE, Context.MODE_PRIVATE).use {
            it.write(json.encodeToString(AppSettings.serializer(), settings).toByteArray())
        }
        cache = settings
    }
}
