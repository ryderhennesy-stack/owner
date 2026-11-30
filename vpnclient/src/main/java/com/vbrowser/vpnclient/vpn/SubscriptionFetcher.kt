package com.vbrowser.vpnclient.vpn

import java.net.HttpURLConnection
import java.net.URL

object SubscriptionFetcher {

    fun fetch(url: String): List<XrayProfile> {
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val body = connection.inputStream.use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }
            val content = if (body.contains("://")) {
                body
            } else {
                try {
                    String(ShareLinkParser.decodeBase64(body), Charsets.UTF_8)
                } catch (_: IllegalArgumentException) {
                    body
                }
            }
            ShareLinkParser.parse(content)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private const val CONNECT_TIMEOUT_MS = 10000
    private const val READ_TIMEOUT_MS = 15000
    private const val USER_AGENT = "VBrowser/1.1 (Android)"
}
