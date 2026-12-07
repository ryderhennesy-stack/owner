package app.siberia.vpn.data

import android.content.Context
import app.siberia.engine.model.ServerProfile
import app.siberia.engine.parser.ShareLinkParser
import app.siberia.engine.parser.SubscriptionInfoParser
import app.siberia.engine.parser.SubscriptionUserInfo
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
    val uploadBytes: Long = 0,
    val downloadBytes: Long = 0,
    val totalBytes: Long = 0,
    val expireTimestampSeconds: Long? = null,
    val lastUpdatedMillis: Long = 0,
) {
    val usedBytes: Long get() = uploadBytes + downloadBytes

    val totalKnown: Boolean get() = totalBytes > 0

    val usedRatio: Double get() = if (totalKnown) usedBytes.toDouble() / totalBytes else 0.0

    val expired: Boolean
        get() = expireTimestampSeconds?.let { it * 1000 <= System.currentTimeMillis() } == true
}

data class FetchedSubscription(
    val body: String,
    val info: SubscriptionUserInfo?,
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
    fun addFromText(context: Context, text: String, sourceUrl: String? = null): List<ServerProfile> {
        val parsed = ShareLinkParser.parse(text)
        if (parsed.isEmpty()) return emptyList()
        val withSource = if (sourceUrl != null) parsed.map { it.copy(sourceUrl = sourceUrl) } else parsed
        val existingKeys = load(context)
            .map { "${it.server}:${it.serverPort}:${it.uuid ?: it.password ?: it.privateKey ?: ""}" }
            .toMutableSet()
        val deduplicated = withSource.filter { profile ->
            val key = "${profile.server}:${profile.serverPort}:${profile.uuid ?: profile.password ?: profile.privateKey ?: ""}"
            existingKeys.add(key)
        }
        if (deduplicated.isEmpty()) return emptyList()
        save(context, load(context) + deduplicated)
        return deduplicated
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        save(context, load(context).filterNot { it.id == id })
    }

    @Synchronized
    fun removeBySource(context: Context, url: String) {
        save(context, load(context).filterNot { it.sourceUrl == url })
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

    @Synchronized
    fun addOrUpdateSubscription(context: Context, url: String, info: SubscriptionUserInfo?): Int {
        val subs = loadSubscriptions(context).toMutableList()
        val existingIndex = subs.indexOfFirst { it.url == url }
        val source = SubscriptionSource(
            url = url,
            name = url.substringAfter("://").substringBefore("/"),
            uploadBytes = info?.uploadBytes ?: 0,
            downloadBytes = info?.downloadBytes ?: 0,
            totalBytes = info?.totalBytes ?: 0,
            expireTimestampSeconds = info?.expireTimestampSeconds,
            lastUpdatedMillis = System.currentTimeMillis(),
        )
        if (existingIndex >= 0) {
            subs[existingIndex] = source
        } else {
            subs.add(source)
        }
        saveSubscriptions(context, subs)
        return existingIndex
    }

    fun fetchSubscription(url: String): FetchedSubscription {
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
            val info = SubscriptionInfoParser.parse(connection.getHeaderField("subscription-userinfo"))
            val trimmed = body.trim()
            val content = if (trimmed.startsWith("{") || trimmed.contains("://")) {
                body
            } else {
                String(
                    Base64.getMimeDecoder().decode(trimmed.replace("\n", "")),
                    Charsets.UTF_8,
                )
            }
            return FetchedSubscription(content, info)
        } finally {
            connection.disconnect()
        }
    }

    @Synchronized
    fun refreshSubscription(context: Context, url: String): Int {
        val fetched = fetchSubscription(url)
        removeBySource(context, url)
        val imported = addFromText(context, fetched.body, sourceUrl = url)
        addOrUpdateSubscription(context, url, fetched.info)
        return imported.size
    }
}
