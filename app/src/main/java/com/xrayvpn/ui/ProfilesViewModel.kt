package com.xrayvpn.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xrayvpn.R
import com.xrayvpn.core.CoreManager
import com.xrayvpn.core.XrayConfigBuilder
import com.xrayvpn.data.AppSettings
import com.xrayvpn.data.ProfileStore
import com.xrayvpn.data.StoreFile
import com.xrayvpn.data.Subscription
import com.xrayvpn.handler.ShareLink
import com.xrayvpn.handler.SubscriptionParser
import com.xrayvpn.model.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class AppInfo(val name: String, val pkg: String)

class ProfilesViewModel(application: Application) : AndroidViewModel(application) {
    private val _store = MutableStateFlow(StoreFile())
    val store: StateFlow<StoreFile> = _store.asStateFlow()

    private val _installedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val installedApps: StateFlow<List<AppInfo>> = _installedApps.asStateFlow()

    private val _delays = MutableStateFlow<Map<String, Long>>(emptyMap())
    val delays: StateFlow<Map<String, Long>> = _delays.asStateFlow()

    private val _speeds = MutableStateFlow<Map<String, Long>>(emptyMap())
    val speeds: StateFlow<Map<String, Long>> = _speeds.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _logs = MutableStateFlow("")
    val logs: StateFlow<String> = _logs.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            _store.value = withContext(Dispatchers.IO) { ProfileStore.load(getApplication()) }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun addFromLink(link: String): Boolean {
        val profile = ShareLink.parse(link) ?: return false
        val added = ProfileStore.add(getApplication(), profile)
        if (added) {
            ProfileStore.select(getApplication(), profile.id)
            reload()
        }
        return added
    }

    fun addSubscription(url: String, name: String) {
        val raw = url.trim().replace(Regex("\\s"), "")
        val trimmedUrl = if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            "https://$raw"
        } else {
            raw
        }
        if (trimmedUrl.length < 12) {
            _message.value = getApplication<Application>().getString(R.string.invalid_link)
            return
        }
        viewModelScope.launch {
            _busy.value = true
            try {
                val body = withContext(Dispatchers.IO) { fetchUrl(trimmedUrl) }
                val links = SubscriptionParser.parse(body)
                if (links.isEmpty()) {
                    _message.value = getApplication<Application>().getString(R.string.sub_empty)
                    return@launch
                }
                val subscription = Subscription(
                    id = UUID.randomUUID().toString(),
                    name = name.trim().ifBlank { hostOf(trimmedUrl) },
                    url = trimmedUrl,
                )
                val profiles = links.mapNotNull { ShareLink.parse(it) }
                    .map {
                        it.copy(
                            subscriptionId = subscription.id,
                            remark = it.remark.ifBlank { subscription.name },
                        )
                    }
                withContext(Dispatchers.IO) {
                    ProfileStore.upsertSubscription(getApplication(), subscription, profiles)
                }
                ProfileStore.select(getApplication(), profiles.firstOrNull()?.id)
                reload()
                _message.value = getApplication<Application>()
                    .getString(R.string.sub_added, profiles.size)
            } catch (e: Exception) {
                _message.value = getApplication<Application>()
                    .getString(R.string.sub_failed, e.message ?: "error")
            } finally {
                _busy.value = false
            }
        }
    }

    fun refreshSubscription(id: String) {
        val sub = _store.value.subscriptions.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            _busy.value = true
            try {
                val body = withContext(Dispatchers.IO) { fetchUrl(sub.url) }
                val links = SubscriptionParser.parse(body)
                val profiles = links.mapNotNull { ShareLink.parse(it) }
                    .map { it.copy(subscriptionId = sub.id, remark = it.remark.ifBlank { sub.name }) }
                if (profiles.isEmpty()) {
                    _message.value = getApplication<Application>().getString(R.string.sub_empty)
                } else {
                    withContext(Dispatchers.IO) {
                        ProfileStore.upsertSubscription(getApplication(), sub, profiles)
                    }
                    reload()
                    _message.value = getApplication<Application>()
                        .getString(R.string.sub_added, profiles.size)
                }
            } catch (e: Exception) {
                _message.value = getApplication<Application>()
                    .getString(R.string.sub_failed, e.message ?: "error")
            } finally {
                _busy.value = false
            }
        }
    }

    fun removeSubscription(id: String) {
        ProfileStore.removeSubscription(getApplication(), id)
        reload()
    }

    fun ping(profile: Profile) {
        viewModelScope.launch {
            _delays.value = _delays.value + (profile.id to PENDING)
            val delay = withContext(Dispatchers.IO) {
                val config = XrayConfigBuilder.build(profile, tunEnabled = false)
                CoreManager.measureOutboundDelay(config, TEST_URL)
            }
            _delays.value = _delays.value + (profile.id to delay)
        }
    }

    fun pingAll() {
        val profiles = _store.value.profiles
        if (profiles.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val results = profiles.map { profile ->
                    async(Dispatchers.IO) {
                        val config = XrayConfigBuilder.build(profile, tunEnabled = false)
                        profile.id to CoreManager.measureOutboundDelay(config, TEST_URL)
                    }
                }.awaitAll()
                _delays.value = _delays.value + results
            } finally {
                _busy.value = false
            }
        }
    }

    fun speedTest(profile: Profile) {
        viewModelScope.launch {
            _speeds.value = _speeds.value + (profile.id to PENDING)
            val speed = withContext(Dispatchers.IO) {
                val port = SPEED_BASE_PORT
                val config = XrayConfigBuilder.build(profile, tunEnabled = false, socksPort = port)
                CoreManager.measureSpeed(config, port, SPEED_URL)
            }
            _speeds.value = _speeds.value + (profile.id to speed)
        }
    }

    fun speedAll() {
        val profiles = _store.value.profiles
        if (profiles.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            try {
                profiles.forEach { _speeds.value = _speeds.value + (it.id to PENDING) }
                val results = profiles.mapIndexed { index, profile ->
                    async(Dispatchers.IO) {
                        val port = SPEED_BASE_PORT + 1 + index
                        val config = XrayConfigBuilder.build(
                            profile,
                            tunEnabled = false,
                            socksPort = port,
                        )
                        profile.id to CoreManager.measureSpeed(config, port, SPEED_URL)
                    }
                }.awaitAll()
                _speeds.value = _speeds.value + results
            } finally {
                _busy.value = false
            }
        }
    }

    fun shareLink(profile: Profile): String? = ShareLink.toLink(profile)

    fun remove(id: String) {
        ProfileStore.remove(getApplication(), id)
        reload()
    }

    fun select(id: String) {
        ProfileStore.select(getApplication(), id)
        reload()
    }

    fun updateSettings(update: (AppSettings) -> AppSettings) {
        ProfileStore.updateSettings(getApplication(), update)
        reload()
    }

    fun loadInstalledApps() {
        if (_installedApps.value.isNotEmpty()) return
        viewModelScope.launch {
            _installedApps.value = withContext(Dispatchers.IO) {
                val pm = getApplication<Application>().packageManager
                try {
                    pm.getInstalledApplications(0)
                        .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                        .mapNotNull { info ->
                            try {
                                AppInfo(
                                    name = pm.getApplicationLabel(info).toString(),
                                    pkg = info.packageName,
                                )
                            } catch (_: Exception) {
                                null
                            }
                        }
                        .sortedBy { it.name.lowercase() }
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }

    fun loadLogs() {
        viewModelScope.launch {
            _logs.value = withContext(Dispatchers.IO) { readLogs() }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                logDir().listFiles()?.forEach { it.delete() }
            }
            loadLogs()
        }
    }

    private fun logDir(): File = File(getApplication<Application>().filesDir, "logs")

    private fun readLogs(): String {
        val coreError = CoreManager.lastError
        val errorLog = tailFile(File(logDir(), "error.log"), 150)
        val accessLog = tailFile(File(logDir(), "access.log"), 40)
        val text = buildString {
            if (coreError.isNotBlank()) appendLine("core: $coreError")
            if (errorLog.isNotBlank()) {
                appendLine("--- error.log ---")
                appendLine(errorLog)
            }
            if (accessLog.isNotBlank()) {
                appendLine("--- access.log ---")
                append(accessLog)
            }
        }.trim()
        return text.ifEmpty {
            getApplication<Application>().getString(R.string.log_empty)
        }
    }

    private fun tailFile(file: File, maxLines: Int): String = try {
        if (!file.exists()) "" else file.readLines().takeLast(maxLines).joinToString("\n")
    } catch (_: Exception) {
        ""
    }

    fun selectedProfile(): Profile? = ProfileStore.selectedProfile(getApplication())

    private fun fetchUrl(url: String): String {
        var current = url
        repeat(4) {
            val conn = URL(current).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", "v2rayNG/1.9.16")
                conn.setRequestProperty("Accept-Encoding", "gzip")
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IOException("HTTP $code without Location")
                    current = URL(URL(current), location.trim()).toString()
                    return@repeat
                }
                if (code !in 200..299) throw IOException("HTTP $code")
                val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                    java.util.zip.GZIPInputStream(conn.inputStream)
                } else {
                    conn.inputStream
                }
                return stream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    private fun hostOf(url: String): String = try {
        URL(url).host
    } catch (_: Exception) {
        url
    }

    companion object {
        private const val TEST_URL = "https://www.gstatic.com/generate_204"
        private const val SPEED_URL = "https://speed.cloudflare.com/__down?bytes=20000000"
        private const val SPEED_BASE_PORT = 10900
        const val PENDING = -2L
    }
}
