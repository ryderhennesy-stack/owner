package com.vbrowser.vpnclient.vpn

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Проверка обновлений: смотрит релизы репозитория и находит последний
 * с тегом xvpn-v*. Возвращает обновление, если оно новее текущей версии.
 */
object UpdateChecker {

    private const val API_URL = "https://api.github.com/repos/ryderhennesy-stack/owner/releases?per_page=20"
    private const val TAG_PREFIX = "xvpn-v"

    data class UpdateInfo(
        val versionName: String,
        val tagName: String,
        val apkUrl: String,
        val notes: String
    )

    /** null — обновлений нет или проверка не удалась. С повтором при сбое. */
    fun check(currentVersionName: String): UpdateInfo? {
        var lastError: Exception? = null
        repeat(2) { attempt ->
            try {
                val connection = URL(API_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", USER_AGENT)
                val code = connection.responseCode
                if (code != 200) throw java.io.IOException("HTTP $code")
                val body = connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                val releases = JSONArray(body)
                for (i in 0 until releases.length()) {
                    val release = releases.getJSONObject(i)
                    if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue
                    val tag = release.optString("tag_name")
                    val latest = versionFromTag(tag) ?: continue
                    if (compareVersions(latest, currentVersionName) <= 0) continue
                    val assets = release.optJSONArray("assets") ?: continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.getJSONObject(j)
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            val url = asset.optString("browser_download_url")
                            if (url.isNotEmpty()) {
                                return UpdateInfo(
                                    versionName = latest,
                                    tagName = tag,
                                    apkUrl = url,
                                    notes = release.optString("body").take(400)
                                )
                            }
                        }
                    }
                }
                return null
            } catch (e: Exception) {
                lastError = e
                if (attempt == 0) {
                    try { Thread.sleep(1500) } catch (_: InterruptedException) { }
                }
            }
        }
        return null
    }

    fun versionFromTag(tag: String): String? {
        val trimmed = tag.trim()
        if (!trimmed.startsWith(TAG_PREFIX)) return null
        val version = trimmed.removePrefix(TAG_PREFIX)
        return if (version.matches(VERSION_REGEX)) version else null
    }

    /** Сравнение "3.5.0" > "3.4.10". */
    fun compareVersions(a: String, b: String): Int {
        val partsA = a.split('.').map { it.toIntOrNull() ?: 0 }
        val partsB = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(partsA.size, partsB.size)) {
            val x = partsA.getOrElse(i) { 0 }
            val y = partsB.getOrElse(i) { 0 }
            if (x != y) return x - y
        }
        return 0
    }

    private val VERSION_REGEX = Regex("\\d+\\.\\d+\\.\\d+")
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 8000
    private const val USER_AGENT = "AstraVPN-Client"
}
