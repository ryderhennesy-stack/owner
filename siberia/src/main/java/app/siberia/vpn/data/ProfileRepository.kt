package app.siberia.vpn.data

import android.content.Context
import app.siberia.engine.model.ServerProfile
import app.siberia.engine.parser.ShareLinkParser
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

@Serializable
data class SubscriptionSource(
    val url: String,
    val name: String,
)

object ProfileRepository {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private const val PROFILES_FILE = "siberia_profiles.json"
    private const val SUBS_FILE = "siberia_subscriptions.json"

    @Volatile
    private var cache: List<ServerProfile>? = null

    @Volatile
    private var subsCache: List<SubscriptionSource>? = null

    @Synchronized
    fun load(context: Context): List<ServerProfile> {
        cache?.let { return it }
        val file = context.getFileStreamPath(PROFILES_FILE)
        val loaded = if (file.exists()) {
            runCatching {
                json.decodeFromString(
                    ListSerializer(ServerProfile.serializer()),
                    file.readText(),
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        cache = loaded
        return loaded
    }

    @Synchronized
    fun save(context: Context, profiles: List<ServerProfile>) {
        context.openFileOutput(PROFILES_FILE, Context.MODE_PRIVATE).use {
            it.write(json.encodeToString(ListSerializer(ServerProfile.serializer()), profiles).toByteArray())
        }
        cache = profiles
    }

    @Synchronized
    fun addFromText(context: Context, text: String): List<ServerProfile> {
        val parsed = ShareLinkParser.parse(text)
        if (parsed.isEmpty()) return emptyList()
        val updated = load(context) + parsed
        save(context, updated)
        return parsed
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        save(context, load(context).filterNot { it.id == id })
    }

    @Synchronized
    fun update(context: Context, profile: ServerProfile) {
        save(context, load(context).map { if (it.id == profile.id) profile else it })
    }

    @Synchronized
    fun loadSubscriptions(context: Context): List<SubscriptionSource> {
        subsCache?.let { return it }
        val file = context.getFileStreamPath(SUBS_FILE)
        val loaded = if (file.exists()) {
            runCatching {
                json.decodeFromString(
                    ListSerializer(SubscriptionSource.serializer()),
                    file.readText(),
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        subsCache = loaded
        return loaded
    }

    @Synchronized
    fun saveSubscriptions(context: Context, sources: List<SubscriptionSource>) {
        context.openFileOutput(SUBS_FILE, Context.MODE_PRIVATE).use {
            it.write(json.encodeToString(ListSerializer(SubscriptionSource.serializer()), sources).toByteArray())
        }
        subsCache = sources
    }

    fun fetchSubscription(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "SiberiaVPN/1.0")
        try {
            if (connection.responseCode !in 200..299) {
                error("HTTP ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().readText()
            val trimmed = body.trim()
            return if (trimmed.startsWith("{") || trimmed.contains("://")) {
                body
            } else {
                String(
                    Base64.getMimeDecoder().decode(trimmed.replace("\n", "")),
                    Charsets.UTF_8,
                )
            }
        } finally {
            connection.disconnect()
        }
    }
}
